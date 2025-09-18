package com.example.swfworkflow;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication
@EnableAsync
public class SwfWorkflowApplication {

    public static void main(String[] args) {
        SpringApplication.run(SwfWorkflowApplication.class, args);
    }
}
