package com.example.swfworkflow.activity;

import com.example.swfworkflow.config.ApplicationProperties;
import com.example.swfworkflow.model.ExternalApiResponse;
import com.example.swfworkflow.model.WorkflowRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientException;
import software.amazon.awssdk.services.swf.SwfClient;
import software.amazon.awssdk.services.swf.model.*;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

@Component
public class ApiRequestActivity {

    private static final Logger logger = LoggerFactory.getLogger(ApiRequestActivity.class);

    @Autowired
    private SwfClient swfClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ApplicationProperties applicationProperties;

    @Value("${aws.swf.domain}")
    private String domain;

    @Value("${aws.swf.task-list}")
    private String taskList;

    @Value("${aws.swf.activities.api-request.name}")
    private String activityName;

    @Value("${aws.swf.activities.api-request.version}")
    private String activityVersion;

    private final WebClient webClient;

    public ApiRequestActivity() {
        this.webClient = WebClient.builder()
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(1024 * 1024)) // 1MB
                .build();
    }

    public void registerActivity() {
        try {
            RegisterActivityTypeRequest request = RegisterActivityTypeRequest.builder()
                    .domain(domain)
                    .name(activityName)
                    .version(activityVersion)
                    .description("Makes external API requests")
                    .defaultTaskStartToCloseTimeout("300") // 5 minutes
                    .defaultTaskScheduleToStartTimeout("60") // 1 minute
                    .defaultTaskScheduleToCloseTimeout("600") // 10 minutes
                    .defaultTaskHeartbeatTimeout("60") // 1 minute
                    .defaultTaskList(TaskList.builder().name(taskList).build())
                    .build();

            swfClient.registerActivityType(request);
            logger.info("Activity type registered successfully: {}/{}", activityName, activityVersion);
        } catch (TypeAlreadyExistsException e) {
            logger.info("Activity type already exists: {}/{}", activityName, activityVersion);
        } catch (Exception e) {
            logger.error("Failed to register activity type", e);
            throw new RuntimeException("Failed to register activity type", e);
        }
    }

    public void startWorker() {
        CompletableFuture.runAsync(() -> {
            logger.info("Starting API request activity worker");
            while (true) {
                try {
                    pollAndProcessTasks();
                } catch (Exception e) {
                    logger.error("Error in activity worker loop", e);
                    try {
                        Thread.sleep(5000); // Wait 5 seconds before retrying
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        });
    }

    private void pollAndProcessTasks() {
        PollForActivityTaskRequest pollRequest = PollForActivityTaskRequest.builder()
                .domain(domain)
                .taskList(TaskList.builder().name(taskList).build())
                .build();

        PollForActivityTaskResponse pollResponse = swfClient.pollForActivityTask(pollRequest);

        if (pollResponse.taskToken() != null && !pollResponse.taskToken().isEmpty()) {
            processActivityTask(pollResponse);
        }
    }

    private void processActivityTask(PollForActivityTaskResponse task) {
        String taskToken = task.taskToken();
        String input = task.input();

        try {
            logger.info("Processing API request activity with input: {}", input);
            
            WorkflowRequest workflowRequest = objectMapper.readValue(input, WorkflowRequest.class);
            ExternalApiResponse response = makeExternalApiRequest(workflowRequest);
            
            String result = objectMapper.writeValueAsString(response);
            
            RespondActivityTaskCompletedRequest completedRequest = RespondActivityTaskCompletedRequest.builder()
                    .taskToken(taskToken)
                    .result(result)
                    .build();
            
            swfClient.respondActivityTaskCompleted(completedRequest);
            logger.info("API request activity completed successfully for request: {}", workflowRequest.getRequestId());
            
        } catch (Exception e) {
            logger.error("API request activity failed", e);
            
            RespondActivityTaskFailedRequest failedRequest = RespondActivityTaskFailedRequest.builder()
                    .taskToken(taskToken)
                    .reason("API request failed")
                    .details(e.getMessage())
                    .build();
            
            swfClient.respondActivityTaskFailed(failedRequest);
        }
    }

    private ExternalApiResponse makeExternalApiRequest(WorkflowRequest workflowRequest) {
        try {
            String apiUrl = workflowRequest.getExternalApiUrl() != null 
                    ? workflowRequest.getExternalApiUrl() 
                    : applicationProperties.getBaseUrl() + "/api/request";

            logger.info("Making external API request to: {}", apiUrl);

            ExternalApiResponse response = webClient
                    .post()
                    .uri(apiUrl)
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(workflowRequest.getRequestPayload())
                    .retrieve()
                    .bodyToMono(ExternalApiResponse.class)
                    .timeout(Duration.ofSeconds(applicationProperties.getTimeout()))
                    .block();

            if (response == null) {
                logger.warn("Received null response from external API");
                response = new ExternalApiResponse(
                        workflowRequest.getRequestId(),
                        "PENDING",
                        "Request submitted successfully",
                        null
                );
            }

            // Ensure the request ID is set
            if (response.getRequestId() == null) {
                response.setRequestId(workflowRequest.getRequestId());
            }

            logger.info("External API response: {}", response);
            return response;

        } catch (WebClientException e) {
            logger.error("Failed to make external API request", e);
            return new ExternalApiResponse(
                    workflowRequest.getRequestId(),
                    "FAILED",
                    "Failed to make external API request: " + e.getMessage(),
                    null
            );
        } catch (Exception e) {
            logger.error("Unexpected error during API request", e);
            return new ExternalApiResponse(
                    workflowRequest.getRequestId(),
                    "FAILED",
                    "Unexpected error: " + e.getMessage(),
                    null
            );
        }
    }
}
