package com.anupam.vtprod.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.threads.virtual.enabled=false")
class PlatformThreadRequestTest {

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("unchecked")
    void requestsAreHandledOnPlatformThreadsWhenDisabled() {
        Map<String, Object> body = rest.getForObject("/api/thread", Map.class);

        assertThat(body).containsEntry("virtual", false);
    }
}
