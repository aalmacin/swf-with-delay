package com.example.swfworkflow.controller;

import com.example.swfworkflow.model.WorkflowRequest;
import com.example.swfworkflow.service.WorkflowService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/workflow")
public class WorkflowController {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowController.class);

    @Autowired
    private WorkflowService workflowService;

    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> startWorkflow(@Valid @RequestBody WorkflowRequest request) {
        try {
            logger.info("Received workflow start request: {}", request);
            
            String runId = workflowService.startWorkflow(request);
            
            Map<String, Object> response = new HashMap<>();
            response.put("success", true);
            response.put("requestId", request.getRequestId());
            response.put("runId", runId);
            response.put("message", "Workflow started successfully");
            
            logger.info("Workflow started successfully for request: {}", request.getRequestId());
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            logger.error("Failed to start workflow", e);
            
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("success", false);
            errorResponse.put("error", "Failed to start workflow");
            errorResponse.put("message", e.getMessage());
            
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
        }
    }

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        Map<String, String> health = new HashMap<>();
        health.put("status", "UP");
        health.put("service", "SWF Workflow Service");
        return ResponseEntity.ok(health);
    }
}
