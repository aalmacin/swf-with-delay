package com.example.swfworkflow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@TestPropertySource(properties = {
    "aws.swf.domain=test-domain",
    "aws.swf.task-list=test-tasklist",
    "external.api.base-url=http://localhost:8080/mock",
    "aws.ses.from-email=test@example.com"
})
class SwfWorkflowApplicationTests {

    @Test
    void contextLoads() {
        // This test verifies that the Spring context can be loaded successfully
        // with the test configuration
    }
}
