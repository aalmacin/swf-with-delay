package com.example.swfworkflow.activity;

import com.example.swfworkflow.config.ApplicationProperties;
import com.example.swfworkflow.model.ExternalApiResponse;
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
public class StatusCheckActivity {

    private static final Logger logger = LoggerFactory.getLogger(StatusCheckActivity.class);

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

    @Value("${aws.swf.activities.status-check.name}")
    private String activityName;

    @Value("${aws.swf.activities.status-check.version}")
    private String activityVersion;

    private final WebClient webClient;

    public StatusCheckActivity() {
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
                    .description("Checks status of external API requests")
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
            logger.info("Starting status check activity worker");
            while (true) {
                try {
                    pollAndProcessTasks();
                } catch (Exception e) {
                    logger.error("Error in status check activity worker loop", e);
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
            logger.info("Processing status check activity with input: {}", input);
            
            // Input should be the result from the previous API request activity
            ExternalApiResponse previousResponse = objectMapper.readValue(input, ExternalApiResponse.class);
            ExternalApiResponse statusResponse = checkExternalApiStatus(previousResponse);
            
            String result = objectMapper.writeValueAsString(statusResponse);
            
            RespondActivityTaskCompletedRequest completedRequest = RespondActivityTaskCompletedRequest.builder()
                    .taskToken(taskToken)
                    .result(result)
                    .build();
            
            swfClient.respondActivityTaskCompleted(completedRequest);
            logger.info("Status check activity completed successfully for request: {}", 
                    previousResponse.getRequestId());
            
        } catch (Exception e) {
            logger.error("Status check activity failed", e);
            
            RespondActivityTaskFailedRequest failedRequest = RespondActivityTaskFailedRequest.builder()
                    .taskToken(taskToken)
                    .reason("Status check failed")
                    .details(e.getMessage())
                    .build();
            
            swfClient.respondActivityTaskFailed(failedRequest);
        }
    }

    private ExternalApiResponse checkExternalApiStatus(ExternalApiResponse previousResponse) {
        try {
            String requestId = previousResponse.getRequestId();
            String statusUrl = buildStatusUrl(requestId);

            logger.info("Checking status at: {} for request: {}", statusUrl, requestId);

            ExternalApiResponse response = webClient
                    .get()
                    .uri(statusUrl)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .bodyToMono(ExternalApiResponse.class)
                    .timeout(Duration.ofSeconds(applicationProperties.getTimeout()))
                    .block();

            if (response == null) {
                logger.warn("Received null response from status check API for request: {}", requestId);
                return createDefaultPendingResponse(requestId);
            }

            // Ensure the request ID is set
            if (response.getRequestId() == null) {
                response.setRequestId(requestId);
            }

            logger.info("Status check response for request {}: {}", requestId, response.getStatus());
            return response;

        } catch (WebClientException e) {
            logger.error("Failed to check external API status", e);
            return new ExternalApiResponse(
                    previousResponse.getRequestId(),
                    "PENDING",
                    "Failed to check status, will retry: " + e.getMessage(),
                    null
            );
        } catch (Exception e) {
            logger.error("Unexpected error during status check", e);
            return new ExternalApiResponse(
                    previousResponse.getRequestId(),
                    "FAILED",
                    "Unexpected error during status check: " + e.getMessage(),
                    null
            );
        }
    }

    private String buildStatusUrl(String requestId) {
        String baseUrl = applicationProperties.getBaseUrl();
        if (baseUrl.endsWith("/")) {
            return baseUrl + "api/status/" + requestId;
        } else {
            return baseUrl + "/api/status/" + requestId;
        }
    }

    private ExternalApiResponse createDefaultPendingResponse(String requestId) {
        return new ExternalApiResponse(
                requestId,
                "PENDING",
                "Request is still being processed",
                null
        );
    }
}
