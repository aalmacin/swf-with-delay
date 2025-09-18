package com.example.swfworkflow.service;

import com.example.swfworkflow.activity.ApiRequestActivity;
import com.example.swfworkflow.activity.EmailNotificationActivity;
import com.example.swfworkflow.activity.StatusCheckActivity;
import com.example.swfworkflow.model.WorkflowRequest;
import com.example.swfworkflow.workflow.ExternalServiceWorkflow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Service
public class WorkflowService {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowService.class);

    @Autowired
    private ExternalServiceWorkflow externalServiceWorkflow;

    @Autowired
    private ApiRequestActivity apiRequestActivity;

    @Autowired
    private StatusCheckActivity statusCheckActivity;

    @Autowired
    private EmailNotificationActivity emailNotificationActivity;

    @EventListener(ApplicationReadyEvent.class)
    public void initializeWorkflowAndActivities() {
        logger.info("Initializing SWF workflow and activities");
        
        try {
            // Register workflow and activity types
            externalServiceWorkflow.registerWorkflow();
            apiRequestActivity.registerActivity();
            statusCheckActivity.registerActivity();
            emailNotificationActivity.registerActivity();
            
            // Start workflow decider and activity workers
            startWorkflowDecider();
            startActivityWorkers();
            
            logger.info("SWF workflow and activities initialized successfully");
        } catch (Exception e) {
            logger.error("Failed to initialize SWF workflow and activities", e);
            throw new RuntimeException("Failed to initialize SWF workflow and activities", e);
        }
    }

    public String startWorkflow(WorkflowRequest request) {
        try {
            // Generate request ID if not provided
            if (request.getRequestId() == null || request.getRequestId().isEmpty()) {
                request.setRequestId(UUID.randomUUID().toString());
            }
            
            logger.info("Starting workflow for request: {}", request.getRequestId());
            String runId = externalServiceWorkflow.startWorkflow(request);
            logger.info("Workflow started successfully. Request ID: {}, Run ID: {}", 
                    request.getRequestId(), runId);
            return runId;
        } catch (Exception e) {
            logger.error("Failed to start workflow for request: {}", request.getRequestId(), e);
            throw new RuntimeException("Failed to start workflow", e);
        }
    }

    private void startWorkflowDecider() {
        CompletableFuture.runAsync(() -> {
            logger.info("Starting workflow decider");
            try {
                externalServiceWorkflow.runDecider();
            } catch (Exception e) {
                logger.error("Workflow decider encountered an error", e);
            }
        });
    }

    private void startActivityWorkers() {
        logger.info("Starting activity workers");
        
        // Start API request activity worker
        apiRequestActivity.startWorker();
        
        // Start status check activity worker
        statusCheckActivity.startWorker();
        
        // Start email notification activity worker
        emailNotificationActivity.startWorker();
        
        logger.info("All activity workers started");
    }
}
