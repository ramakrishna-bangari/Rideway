package com.ridweway.eureka;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;

import static org.junit.jupiter.api.Assertions.assertTrue;

class EurekaServerTest {

    @Test
    void eurekaServerApplication_hasEurekaServerAnnotation() {
        assertTrue(RidewayEurekaServerApplication.class.isAnnotationPresent(SpringBootApplication.class));
        assertTrue(RidewayEurekaServerApplication.class.isAnnotationPresent(EnableEurekaServer.class));
    }
}
