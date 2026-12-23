package com.workledger.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Splits error behavior between the REST API and the Thymeleaf UI:
 * API callers receive JSON ProblemDetail responses; browser users are
 * redirected to the login page or the access-denied page.
 */
@Component
public class ApiSecurityHandlers {

    private final ObjectMapper objectMapper = new ObjectMapper();

    public AuthenticationEntryPoint authenticationEntryPoint() {
        return (request, response, authException) -> {
            if (isApiRequest(request)) {
                writeProblem(response, HttpStatus.UNAUTHORIZED, "Authentication is required");
            } else {
                response.sendRedirect(request.getContextPath() + "/login");
            }
        };
    }

    public AccessDeniedHandler accessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            if (isApiRequest(request)) {
                writeProblem(response, HttpStatus.FORBIDDEN,
                        "You do not have permission to perform this action");
            } else {
                response.setStatus(HttpStatus.FORBIDDEN.value());
                request.getRequestDispatcher("/access-denied").forward(request, response);
            }
        };
    }

    private boolean isApiRequest(HttpServletRequest request) {
        return request.getRequestURI().startsWith(request.getContextPath() + "/api/");
    }

    private void writeProblem(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        objectMapper.writeValue(response.getWriter(), problem);
    }
}
