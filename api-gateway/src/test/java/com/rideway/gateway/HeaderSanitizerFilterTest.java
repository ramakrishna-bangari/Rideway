package com.rideway.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class HeaderSanitizerFilterTest {

    @Test
    void testSpoofedHeadersAreRemoved() throws Exception {
        HeaderSanitizerFilter filter = new HeaderSanitizerFilter();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer eyJhbGciOiJIUzI1NiJ9.token");
        request.addHeader("X-User-Id", "fake-user-123");
        request.addHeader("X-Driver-Id", "fake-driver-456");
        request.addHeader("X-Internal-Service-Token", "fake-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<HttpServletRequest> forwarded = new AtomicReference<>();
        FilterChain chain = (req, res) -> forwarded.set((HttpServletRequest) req);

        filter.doFilter(request, response, chain);

        HttpServletRequest sanitized = forwarded.get();
        assertEquals("Bearer eyJhbGciOiJIUzI1NiJ9.token", sanitized.getHeader("Authorization"));
        assertNull(sanitized.getHeader("X-User-Id"));
        assertNull(sanitized.getHeader("X-Driver-Id"));
        assertNull(sanitized.getHeader("X-Internal-Service-Token"));
        List<String> names = Collections.list(sanitized.getHeaderNames());
        assertFalse(names.contains("X-User-Id"));
    }
}
