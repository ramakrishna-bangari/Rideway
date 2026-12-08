package com.rideway.config_server;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.config.server.EnableConfigServer;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigServerTest {

    @Test
    void configServerApplication_hasConfigServerAnnotation() {
        assertTrue(ConfigServerApplication.class.isAnnotationPresent(SpringBootApplication.class));
        assertTrue(ConfigServerApplication.class.isAnnotationPresent(EnableConfigServer.class));
    }
}
