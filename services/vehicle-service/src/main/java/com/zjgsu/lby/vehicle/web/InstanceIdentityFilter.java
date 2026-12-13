package com.zjgsu.lby.vehicle.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class InstanceIdentityFilter extends OncePerRequestFilter {
    public static final String INSTANCE_HEADER = "X-Service-Instance";
    private static final Logger log = LoggerFactory.getLogger(InstanceIdentityFilter.class);
    private final String instanceId = resolveInstanceId();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        response.setHeader(INSTANCE_HEADER, instanceId);
        long startedAt = System.currentTimeMillis();
        try {
            filterChain.doFilter(request, response);
        } finally {
            log.info("VEHICLE_REQUEST_HANDLED instance={} method={} path={} status={} durationMs={}",
                instanceId, request.getMethod(), request.getRequestURI(), response.getStatus(),
                System.currentTimeMillis() - startedAt);
        }
    }

    private static String resolveInstanceId() {
        String configured = System.getenv("SERVICE_INSTANCE_ID");
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        String hostname = System.getenv("HOSTNAME");
        return hostname == null || hostname.isBlank() ? "vehicle-instance-unknown" : hostname;
    }
}
