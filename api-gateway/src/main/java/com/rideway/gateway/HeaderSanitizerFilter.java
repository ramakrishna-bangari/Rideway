package com.rideway.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class HeaderSanitizerFilter extends OncePerRequestFilter {

    private static final Set<String> STRIPPED_HEADERS = Set.of(
            "x-user-id",
            "x-driver-id",
            "x-internal-service-token"
    );

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {

        HttpServletRequest sanitized = new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                if (name != null && STRIPPED_HEADERS.contains(name.toLowerCase())) {
                    return null;
                }
                return super.getHeader(name);
            }

            @Override
            public Enumeration<String> getHeaders(String name) {
                if (name != null && STRIPPED_HEADERS.contains(name.toLowerCase())) {
                    return Collections.emptyEnumeration();
                }
                return super.getHeaders(name);
            }

            @Override
            public Enumeration<String> getHeaderNames() {
                List<String> names = Collections.list(super.getHeaderNames()).stream()
                        .filter(h -> !STRIPPED_HEADERS.contains(h.toLowerCase()))
                        .toList();
                return Collections.enumeration(names);
            }
        };

        filterChain.doFilter(sanitized, response);
    }
}
