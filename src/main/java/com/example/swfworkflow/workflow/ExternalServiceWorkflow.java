package com.example.swfworkflow.workflow;

import com.example.swfworkflow.model.ExternalApiResponse;
import com.example.swfworkflow.model.WorkflowRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.swf.SwfClient;
import software.amazon.awssdk.services.swf.model.*;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Component
public class ExternalServiceWorkflow {

    private static final Logger logger = LoggerFactory.getLogger(ExternalServiceWorkflow.class);

    @Autowired
    private SwfClient swfClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${aws.swf.domain}")
    private String domain;

    @Value("${aws.swf.task-list}")
    private String taskList;

    @Value("${aws.swf.workflow.name}")
    private String workflowName;

    @Value("${aws.swf.workflow.version}")
    private String workflowVersion;

    @Value("${aws.swf.activities.api-request.name}")
    private String apiRequestActivityName;

    @Value("${aws.swf.activities.api-request.version}")
    private String apiRequestActivityVersion;

    @Value("${aws.swf.activities.status-check.name}")
    private String statusCheckActivityName;

    @Value("${aws.swf.activities.status-check.version}")
    private String statusCheckActivityVersion;

    @Value("${aws.swf.activities.email-notification.name}")
    private String emailActivityName;

    @Value("${aws.swf.activities.email-notification.version}")
    private String emailActivityVersion;

    @Value("${workflow.status-check.interval-minutes}")
    private int statusCheckIntervalMinutes;

    @Value("${workflow.status-check.max-retries}")
    private int maxRetries;

    public void registerWorkflow() {
        try {
            RegisterWorkflowTypeRequest request = RegisterWorkflowTypeRequest.builder()
                    .domain(domain)
                    .name(workflowName)
                    .version(workflowVersion)
                    .description("External Service Workflow with API request, status check, and email notification")
                    .defaultTaskStartToCloseTimeout("300") // 5 minutes
                    .defaultExecutionStartToCloseTimeout("86400") // 24 hours
                    .defaultTaskList(TaskList.builder().name(taskList).build())
                    .defaultChildPolicy(ChildPolicy.TERMINATE)
                    .build();

            swfClient.registerWorkflowType(request);
            logger.info("Workflow type registered successfully: {}/{}", workflowName, workflowVersion);
        } catch (TypeAlreadyExistsException e) {
            logger.info("Workflow type already exists: {}/{}", workflowName, workflowVersion);
        } catch (Exception e) {
            logger.error("Failed to register workflow type", e);
            throw new RuntimeException("Failed to register workflow type", e);
        }
    }

    public String startWorkflow(WorkflowRequest request) {
        try {
            String input = objectMapper.writeValueAsString(request);
            String workflowId = "external-service-workflow-" + request.getRequestId();

            StartWorkflowExecutionRequest startRequest = StartWorkflowExecutionRequest.builder()
                    .domain(domain)
                    .workflowId(workflowId)
                    .workflowType(WorkflowType.builder()
                            .name(workflowName)
                            .version(workflowVersion)
                            .build())
                    .taskList(TaskList.builder().name(taskList).build())
                    .input(input)
                    .executionStartToCloseTimeout("86400") // 24 hours
                    .taskStartToCloseTimeout("300") // 5 minutes
                    .childPolicy(ChildPolicy.TERMINATE)
                    .build();

            StartWorkflowExecutionResponse response = swfClient.startWorkflowExecution(startRequest);
            logger.info("Started workflow execution: {} with runId: {}", workflowId, response.runId());
            return response.runId();
        } catch (JsonProcessingException e) {
            logger.error("Failed to serialize workflow input", e);
            throw new RuntimeException("Failed to serialize workflow input", e);
        } catch (Exception e) {
            logger.error("Failed to start workflow execution", e);
            throw new RuntimeException("Failed to start workflow execution", e);
        }
    }

    public void runDecider() {
        while (true) {
            try {
                PollForDecisionTaskRequest pollRequest = PollForDecisionTaskRequest.builder()
                        .domain(domain)
                        .taskList(TaskList.builder().name(taskList).build())
                        .build();

                PollForDecisionTaskResponse pollResponse = swfClient.pollForDecisionTask(pollRequest);

                if (pollResponse.taskToken() != null && !pollResponse.taskToken().isEmpty()) {
                    processDecisionTask(pollResponse);
                }
            } catch (Exception e) {
                logger.error("Error in decider loop", e);
                try {
                    Thread.sleep(5000); // Wait 5 seconds before retrying
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private void processDecisionTask(PollForDecisionTaskResponse task) {
        try {
            List<Decision> decisions = makeDecisions(task.events());

            RespondDecisionTaskCompletedRequest request = RespondDecisionTaskCompletedRequest.builder()
                    .taskToken(task.taskToken())
                    .decisions(decisions)
                    .build();

            swfClient.respondDecisionTaskCompleted(request);
            logger.debug("Decision task completed successfully");
        } catch (Exception e) {
            logger.error("Failed to process decision task", e);
            RespondDecisionTaskFailedRequest failedRequest = RespondDecisionTaskFailedRequest.builder()
                    .taskToken(task.taskToken())
                    .reason("Decision processing failed")
                    .details(e.getMessage())
                    .build();
            swfClient.respondDecisionTaskFailed(failedRequest);
        }
    }

    private List<Decision> makeDecisions(List<HistoryEvent> events) {
        WorkflowState state = analyzeWorkflowState(events);
        
        switch (state.getPhase()) {
            case START:
                return List.of(scheduleApiRequestActivity(state.getWorkflowInput()));
                
            case API_REQUEST_COMPLETED:
                return List.of(scheduleStatusCheckActivity(state.getApiRequestResult()));
                
            case STATUS_CHECK_COMPLETED:
                if (state.isExternalRequestCompleted()) {
                    return List.of(scheduleEmailActivity(state.getStatusCheckResult()));
                } else if (state.getStatusCheckRetries() < maxRetries) {
                    return List.of(scheduleStatusCheckActivityWithDelay(state.getStatusCheckResult()));
                } else {
                    return List.of(failWorkflow("Max retries exceeded for status check"));
                }
                
            case EMAIL_COMPLETED:
                return List.of(completeWorkflow(state.getEmailResult()));
                
            default:
                return List.of();
        }
    }

    private Decision scheduleApiRequestActivity(String input) {
        return Decision.builder()
                .decisionType(DecisionType.SCHEDULE_ACTIVITY_TASK)
                .scheduleActivityTaskDecisionAttributes(
                        ScheduleActivityTaskDecisionAttributes.builder()
                                .activityType(ActivityType.builder()
                                        .name(apiRequestActivityName)
                                        .version(apiRequestActivityVersion)
                                        .build())
                                .activityId("api-request-" + System.currentTimeMillis())
                                .input(input)
                                .taskList(TaskList.builder().name(taskList).build())
                                .scheduleToCloseTimeout("600") // 10 minutes
                                .scheduleToStartTimeout("60")  // 1 minute
                                .startToCloseTimeout("300")    // 5 minutes
                                .heartbeatTimeout("60")        // 1 minute
                                .build())
                .build();
    }

    private Decision scheduleStatusCheckActivity(String input) {
        return Decision.builder()
                .decisionType(DecisionType.SCHEDULE_ACTIVITY_TASK)
                .scheduleActivityTaskDecisionAttributes(
                        ScheduleActivityTaskDecisionAttributes.builder()
                                .activityType(ActivityType.builder()
                                        .name(statusCheckActivityName)
                                        .version(statusCheckActivityVersion)
                                        .build())
                                .activityId("status-check-" + System.currentTimeMillis())
                                .input(input)
                                .taskList(TaskList.builder().name(taskList).build())
                                .scheduleToCloseTimeout("600")
                                .scheduleToStartTimeout("60")
                                .startToCloseTimeout("300")
                                .heartbeatTimeout("60")
                                .build())
                .build();
    }

    private Decision scheduleStatusCheckActivityWithDelay(String input) {
        return Decision.builder()
                .decisionType(DecisionType.START_TIMER)
                .startTimerDecisionAttributes(
                        StartTimerDecisionAttributes.builder()
                                .timerId("status-check-timer-" + System.currentTimeMillis())
                                .startToFireTimeout(String.valueOf(statusCheckIntervalMinutes * 60)) // Convert to seconds
                                .build())
                .build();
    }

    private Decision scheduleEmailActivity(String input) {
        return Decision.builder()
                .decisionType(DecisionType.SCHEDULE_ACTIVITY_TASK)
                .scheduleActivityTaskDecisionAttributes(
                        ScheduleActivityTaskDecisionAttributes.builder()
                                .activityType(ActivityType.builder()
                                        .name(emailActivityName)
                                        .version(emailActivityVersion)
                                        .build())
                                .activityId("email-" + System.currentTimeMillis())
                                .input(input)
                                .taskList(TaskList.builder().name(taskList).build())
                                .scheduleToCloseTimeout("600")
                                .scheduleToStartTimeout("60")
                                .startToCloseTimeout("300")
                                .heartbeatTimeout("60")
                                .build())
                .build();
    }

    private Decision completeWorkflow(String result) {
        return Decision.builder()
                .decisionType(DecisionType.COMPLETE_WORKFLOW_EXECUTION)
                .completeWorkflowExecutionDecisionAttributes(
                        CompleteWorkflowExecutionDecisionAttributes.builder()
                                .result(result)
                                .build())
                .build();
    }

    private Decision failWorkflow(String reason) {
        return Decision.builder()
                .decisionType(DecisionType.FAIL_WORKFLOW_EXECUTION)
                .failWorkflowExecutionDecisionAttributes(
                        FailWorkflowExecutionDecisionAttributes.builder()
                                .reason(reason)
                                .details("Workflow failed due to: " + reason)
                                .build())
                .build();
    }

    private WorkflowState analyzeWorkflowState(List<HistoryEvent> events) {
        WorkflowState state = new WorkflowState();
        
        for (HistoryEvent event : events) {
            switch (event.eventType()) {
                case WORKFLOW_EXECUTION_STARTED:
                    state.setWorkflowInput(event.workflowExecutionStartedEventAttributes().input());
                    state.setPhase(WorkflowPhase.START);
                    break;
                    
                case ACTIVITY_TASK_COMPLETED:
                    handleActivityCompleted(state, event);
                    break;
                    
                case ACTIVITY_TASK_FAILED:
                    handleActivityFailed(state, event);
                    break;
                    
                case TIMER_FIRED:
                    // Schedule status check after timer
                    state.setPhase(WorkflowPhase.STATUS_CHECK_RETRY);
                    break;
            }
        }
        
        return state;
    }

    private void handleActivityCompleted(WorkflowState state, HistoryEvent event) {
        String activityName = getActivityName(event);
        String result = event.activityTaskCompletedEventAttributes().result();
        
        if (apiRequestActivityName.equals(activityName)) {
            state.setApiRequestResult(result);
            state.setPhase(WorkflowPhase.API_REQUEST_COMPLETED);
        } else if (statusCheckActivityName.equals(activityName)) {
            state.setStatusCheckResult(result);
            state.incrementStatusCheckRetries();
            
            try {
                ExternalApiResponse response = objectMapper.readValue(result, ExternalApiResponse.class);
                if (response.isCompleted()) {
                    state.setExternalRequestCompleted(true);
                    state.setPhase(WorkflowPhase.STATUS_CHECK_COMPLETED);
                } else {
                    state.setPhase(WorkflowPhase.STATUS_CHECK_COMPLETED);
                }
            } catch (JsonProcessingException e) {
                logger.error("Failed to parse status check result", e);
                state.setPhase(WorkflowPhase.STATUS_CHECK_COMPLETED);
            }
        } else if (emailActivityName.equals(activityName)) {
            state.setEmailResult(result);
            state.setPhase(WorkflowPhase.EMAIL_COMPLETED);
        }
    }

    private void handleActivityFailed(WorkflowState state, HistoryEvent event) {
        String reason = event.activityTaskFailedEventAttributes().reason();
        logger.error("Activity failed: {}", reason);
        state.setPhase(WorkflowPhase.FAILED);
    }

    private String getActivityName(HistoryEvent event) {
        // This is a simplified approach - in a real implementation, you'd need to track
        // activity types through the event history more carefully
        return event.activityTaskCompletedEventAttributes().toString();
    }

    // Inner classes for workflow state management
    public static class WorkflowState {
        private WorkflowPhase phase = WorkflowPhase.START;
        private String workflowInput;
        private String apiRequestResult;
        private String statusCheckResult;
        private String emailResult;
        private int statusCheckRetries = 0;
        private boolean externalRequestCompleted = false;

        // Getters and setters
        public WorkflowPhase getPhase() { return phase; }
        public void setPhase(WorkflowPhase phase) { this.phase = phase; }
        
        public String getWorkflowInput() { return workflowInput; }
        public void setWorkflowInput(String workflowInput) { this.workflowInput = workflowInput; }
        
        public String getApiRequestResult() { return apiRequestResult; }
        public void setApiRequestResult(String apiRequestResult) { this.apiRequestResult = apiRequestResult; }
        
        public String getStatusCheckResult() { return statusCheckResult; }
        public void setStatusCheckResult(String statusCheckResult) { this.statusCheckResult = statusCheckResult; }
        
        public String getEmailResult() { return emailResult; }
        public void setEmailResult(String emailResult) { this.emailResult = emailResult; }
        
        public int getStatusCheckRetries() { return statusCheckRetries; }
        public void incrementStatusCheckRetries() { this.statusCheckRetries++; }
        
        public boolean isExternalRequestCompleted() { return externalRequestCompleted; }
        public void setExternalRequestCompleted(boolean externalRequestCompleted) { 
            this.externalRequestCompleted = externalRequestCompleted; 
        }
    }

    public enum WorkflowPhase {
        START,
        API_REQUEST_COMPLETED,
        STATUS_CHECK_COMPLETED,
        STATUS_CHECK_RETRY,
        EMAIL_COMPLETED,
        FAILED
    }
}
