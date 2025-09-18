package com.example.swfworkflow.activity;

import com.example.swfworkflow.model.ExternalApiResponse;
import com.example.swfworkflow.model.WorkflowRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.*;
import software.amazon.awssdk.services.swf.SwfClient;
import software.amazon.awssdk.services.swf.model.*;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.CompletableFuture;

@Component
public class EmailNotificationActivity {

    private static final Logger logger = LoggerFactory.getLogger(EmailNotificationActivity.class);

    @Autowired
    private SwfClient swfClient;

    @Autowired
    private SesClient sesClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${aws.swf.domain}")
    private String domain;

    @Value("${aws.swf.task-list}")
    private String taskList;

    @Value("${aws.swf.activities.email-notification.name}")
    private String activityName;

    @Value("${aws.swf.activities.email-notification.version}")
    private String activityVersion;

    @Value("${aws.ses.from-email}")
    private String fromEmail;

    public void registerActivity() {
        try {
            RegisterActivityTypeRequest request = RegisterActivityTypeRequest.builder()
                    .domain(domain)
                    .name(activityName)
                    .version(activityVersion)
                    .description("Sends email notifications using AWS SES")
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
            logger.info("Starting email notification activity worker");
            while (true) {
                try {
                    pollAndProcessTasks();
                } catch (Exception e) {
                    logger.error("Error in email notification activity worker loop", e);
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
            logger.info("Processing email notification activity with input: {}", input);
            
            // Parse the status check response to get the original workflow request and final status
            ExternalApiResponse statusResponse = objectMapper.readValue(input, ExternalApiResponse.class);
            
            // For email notification, we need the original workflow request details
            // In a real implementation, you might pass this through the workflow context
            // For now, we'll create a notification based on the status response
            EmailNotificationResult result = sendEmailNotification(statusResponse);
            
            String resultJson = objectMapper.writeValueAsString(result);
            
            RespondActivityTaskCompletedRequest completedRequest = RespondActivityTaskCompletedRequest.builder()
                    .taskToken(taskToken)
                    .result(resultJson)
                    .build();
            
            swfClient.respondActivityTaskCompleted(completedRequest);
            logger.info("Email notification activity completed successfully for request: {}", 
                    statusResponse.getRequestId());
            
        } catch (Exception e) {
            logger.error("Email notification activity failed", e);
            
            RespondActivityTaskFailedRequest failedRequest = RespondActivityTaskFailedRequest.builder()
                    .taskToken(taskToken)
                    .reason("Email notification failed")
                    .details(e.getMessage())
                    .build();
            
            swfClient.respondActivityTaskFailed(failedRequest);
        }
    }

    private EmailNotificationResult sendEmailNotification(ExternalApiResponse statusResponse) {
        try {
            String requestId = statusResponse.getRequestId();
            String status = statusResponse.getStatus();
            
            // In a real implementation, you would extract the recipient email from the workflow context
            // For now, we'll use a placeholder or configuration value
            String recipientEmail = extractRecipientEmail(statusResponse);
            
            String subject = buildEmailSubject(requestId, status);
            String htmlBody = buildEmailHtmlBody(statusResponse);
            String textBody = buildEmailTextBody(statusResponse);
            
            SendEmailRequest emailRequest = SendEmailRequest.builder()
                    .source(fromEmail)
                    .destination(Destination.builder()
                            .toAddresses(recipientEmail)
                            .build())
                    .message(Message.builder()
                            .subject(Content.builder()
                                    .charset("UTF-8")
                                    .data(subject)
                                    .build())
                            .body(Body.builder()
                                    .html(Content.builder()
                                            .charset("UTF-8")
                                            .data(htmlBody)
                                            .build())
                                    .text(Content.builder()
                                            .charset("UTF-8")
                                            .data(textBody)
                                            .build())
                                    .build())
                            .build())
                    .build();

            SendEmailResponse response = sesClient.sendEmail(emailRequest);
            
            logger.info("Email sent successfully. MessageId: {} for request: {}", 
                    response.messageId(), requestId);
            
            return new EmailNotificationResult(
                    requestId,
                    recipientEmail,
                    response.messageId(),
                    "SUCCESS",
                    "Email sent successfully"
            );
            
        } catch (SesException e) {
            logger.error("Failed to send email via SES", e);
            return new EmailNotificationResult(
                    statusResponse.getRequestId(),
                    "unknown",
                    null,
                    "FAILED",
                    "SES Error: " + e.getMessage()
            );
        } catch (Exception e) {
            logger.error("Unexpected error during email sending", e);
            return new EmailNotificationResult(
                    statusResponse.getRequestId(),
                    "unknown",
                    null,
                    "FAILED",
                    "Unexpected error: " + e.getMessage()
            );
        }
    }

    private String extractRecipientEmail(ExternalApiResponse statusResponse) {
        // In a real implementation, this would be passed through the workflow context
        // For demonstration purposes, we'll use a default or extract from the response data
        if (statusResponse.getData() instanceof java.util.Map) {
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> data = (java.util.Map<String, Object>) statusResponse.getData();
            String email = (String) data.get("notificationEmail");
            if (email != null) {
                return email;
            }
        }
        
        // Fallback to a configuration value or default
        return "recipient@example.com"; // This should be configurable
    }

    private String buildEmailSubject(String requestId, String status) {
        return String.format("Workflow Request %s - Status: %s", requestId, status);
    }

    private String buildEmailHtmlBody(ExternalApiResponse statusResponse) {
        String requestId = statusResponse.getRequestId();
        String status = statusResponse.getStatus();
        String message = statusResponse.getMessage();
        LocalDateTime now = LocalDateTime.now();
        
        return String.format("""
            <html>
            <body>
                <h2>Workflow Request Completed</h2>
                <table border="1" style="border-collapse: collapse; width: 100%%;">
                    <tr>
                        <td><strong>Request ID:</strong></td>
                        <td>%s</td>
                    </tr>
                    <tr>
                        <td><strong>Status:</strong></td>
                        <td><span style="color: %s;">%s</span></td>
                    </tr>
                    <tr>
                        <td><strong>Message:</strong></td>
                        <td>%s</td>
                    </tr>
                    <tr>
                        <td><strong>Completion Time:</strong></td>
                        <td>%s</td>
                    </tr>
                </table>
                
                <h3>Next Steps</h3>
                <p>%s</p>
                
                <hr>
                <p><small>This is an automated notification from the SWF Workflow Service.</small></p>
            </body>
            </html>
            """, 
            requestId,
            statusResponse.isCompleted() ? "green" : statusResponse.isFailed() ? "red" : "orange",
            status,
            message != null ? message : "No additional message",
            now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
            getNextStepsMessage(statusResponse)
        );
    }

    private String buildEmailTextBody(ExternalApiResponse statusResponse) {
        String requestId = statusResponse.getRequestId();
        String status = statusResponse.getStatus();
        String message = statusResponse.getMessage();
        LocalDateTime now = LocalDateTime.now();
        
        return String.format("""
            Workflow Request Completed
            
            Request ID: %s
            Status: %s
            Message: %s
            Completion Time: %s
            
            Next Steps:
            %s
            
            ---
            This is an automated notification from the SWF Workflow Service.
            """,
            requestId,
            status,
            message != null ? message : "No additional message",
            now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
            getNextStepsMessage(statusResponse)
        );
    }

    private String getNextStepsMessage(ExternalApiResponse statusResponse) {
        if (statusResponse.isCompleted()) {
            return "Your request has been completed successfully. You can now proceed with any follow-up actions as needed.";
        } else if (statusResponse.isFailed()) {
            return "Your request has failed. Please review the error message and contact support if you need assistance.";
        } else {
            return "Your request status is unclear. Please contact support for clarification.";
        }
    }

    // Inner class for email notification result
    public static class EmailNotificationResult {
        private String requestId;
        private String recipientEmail;
        private String messageId;
        private String status;
        private String message;

        public EmailNotificationResult() {}

        public EmailNotificationResult(String requestId, String recipientEmail, String messageId, String status, String message) {
            this.requestId = requestId;
            this.recipientEmail = recipientEmail;
            this.messageId = messageId;
            this.status = status;
            this.message = message;
        }

        // Getters and setters
        public String getRequestId() { return requestId; }
        public void setRequestId(String requestId) { this.requestId = requestId; }
        
        public String getRecipientEmail() { return recipientEmail; }
        public void setRecipientEmail(String recipientEmail) { this.recipientEmail = recipientEmail; }
        
        public String getMessageId() { return messageId; }
        public void setMessageId(String messageId) { this.messageId = messageId; }
        
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }

        @Override
        public String toString() {
            return "EmailNotificationResult{" +
                    "requestId='" + requestId + '\'' +
                    ", recipientEmail='" + recipientEmail + '\'' +
                    ", messageId='" + messageId + '\'' +
                    ", status='" + status + '\'' +
                    ", message='" + message + '\'' +
                    '}';
        }
    }
}
