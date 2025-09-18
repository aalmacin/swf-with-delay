package com.example.swfworkflow.model;

import com.fasterxml.jackson.annotation.JsonCreatedValue;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;
import java.util.Map;

public class WorkflowRequest {

    @JsonProperty("requestId")
    private String requestId;

    @JsonProperty("externalApiUrl")
    private String externalApiUrl;

    @JsonProperty("requestPayload")
    private Map<String, Object> requestPayload;

    @JsonProperty("notificationEmail")
    private String notificationEmail;

    @JsonProperty("createdAt")
    private LocalDateTime createdAt;

    public WorkflowRequest() {
        this.createdAt = LocalDateTime.now();
    }

    public WorkflowRequest(String requestId, String externalApiUrl, Map<String, Object> requestPayload, String notificationEmail) {
        this();
        this.requestId = requestId;
        this.externalApiUrl = externalApiUrl;
        this.requestPayload = requestPayload;
        this.notificationEmail = notificationEmail;
    }

    public String getRequestId() {
        return requestId;
    }

    public void setRequestId(String requestId) {
        this.requestId = requestId;
    }

    public String getExternalApiUrl() {
        return externalApiUrl;
    }

    public void setExternalApiUrl(String externalApiUrl) {
        this.externalApiUrl = externalApiUrl;
    }

    public Map<String, Object> getRequestPayload() {
        return requestPayload;
    }

    public void setRequestPayload(Map<String, Object> requestPayload) {
        this.requestPayload = requestPayload;
    }

    public String getNotificationEmail() {
        return notificationEmail;
    }

    public void setNotificationEmail(String notificationEmail) {
        this.notificationEmail = notificationEmail;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return "WorkflowRequest{" +
                "requestId='" + requestId + '\'' +
                ", externalApiUrl='" + externalApiUrl + '\'' +
                ", requestPayload=" + requestPayload +
                ", notificationEmail='" + notificationEmail + '\'' +
                ", createdAt=" + createdAt +
                '}';
    }
}
