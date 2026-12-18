package com.example.reviewsensebackend.security;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;

@Component
public class PublicEndpointRequestMatcher implements RequestMatcher {

    @Override
    public boolean matches(HttpServletRequest request) {
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            return true;
        }

        String contextPath = request.getContextPath();
        String requestPath = request.getRequestURI().substring(contextPath.length());

        if ("GET".equals(request.getMethod()) && "/actuator/health".equals(requestPath)) {
            return true;
        }

        return "POST".equals(request.getMethod()) && switch (requestPath) {
            case "/api/v1/auth/register",
                    "/api/v1/auth/login",
                    "/api/v1/auth/refresh",
                    "/api/v1/auth/logout" -> true;
            default -> false;
        };
    }
}
