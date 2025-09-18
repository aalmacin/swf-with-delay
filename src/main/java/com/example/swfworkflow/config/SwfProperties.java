package com.example.swfworkflow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "aws.swf")
public class SwfProperties {

    private String domain;
    private String taskList;
    private Workflow workflow = new Workflow();
    private Activities activities = new Activities();

    public static class Workflow {
        private String name;
        private String version;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }
    }

    public static class Activities {
        private Activity apiRequest = new Activity();
        private Activity statusCheck = new Activity();
        private Activity emailNotification = new Activity();

        public Activity getApiRequest() {
            return apiRequest;
        }

        public void setApiRequest(Activity apiRequest) {
            this.apiRequest = apiRequest;
        }

        public Activity getStatusCheck() {
            return statusCheck;
        }

        public void setStatusCheck(Activity statusCheck) {
            this.statusCheck = statusCheck;
        }

        public Activity getEmailNotification() {
            return emailNotification;
        }

        public void setEmailNotification(Activity emailNotification) {
            this.emailNotification = emailNotification;
        }
    }

    public static class Activity {
        private String name;
        private String version;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }
    }

    public String getDomain() {
        return domain;
    }

    public void setDomain(String domain) {
        this.domain = domain;
    }

    public String getTaskList() {
        return taskList;
    }

    public void setTaskList(String taskList) {
        this.taskList = taskList;
    }

    public Workflow getWorkflow() {
        return workflow;
    }

    public void setWorkflow(Workflow workflow) {
        this.workflow = workflow;
    }

    public Activities getActivities() {
        return activities;
    }

    public void setActivities(Activities activities) {
        this.activities = activities;
    }
}
