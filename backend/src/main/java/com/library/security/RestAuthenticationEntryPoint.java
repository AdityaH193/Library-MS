package com.library.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Produces the 401 when an unauthenticated caller hits a protected endpoint.
 *
 * <p>Exists so authentication failures use the SAME {@link ApiError} shape as
 * every other error in the application. Spring Security sits in the servlet
 * filter chain, BEFORE the dispatcher servlet, so
 * {@code @RestControllerAdvice} never sees these failures - without this class
 * the client would get Spring's default HTML error page for 401 and the JSON
 * contract would break exactly where a client can least afford it.
 *
 * <p>It also suppresses the default {@code WWW-Authenticate: Basic} header,
 * which would otherwise make a browser pop up a native login dialog.
 */
@Component
public class RestAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public RestAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {

        ApiError body = new ApiError(
                HttpStatus.UNAUTHORIZED.value(),
                "UNAUTHENTICATED",
                "Authentication required. Provide a valid Bearer token.",
                request.getRequestURI()
        );

        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
