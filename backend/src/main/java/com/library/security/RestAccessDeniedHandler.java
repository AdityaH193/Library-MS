package com.library.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.library.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Produces the 403 when an authenticated user lacks the required role.
 *
 * <p>The 401/403 distinction is deliberate and worth getting right:
 * <ul>
 *   <li><b>401</b> - "I do not know who you are." Log in and retry.</li>
 *   <li><b>403</b> - "I know exactly who you are, and you may not do this."
 *       Retrying with the same token will never succeed.</li>
 * </ul>
 * A client that conflates them ends up bouncing members to a login screen when
 * the real problem is that a MEMBER tried a LIBRARIAN action.
 */
@Component
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public RestAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {

        ApiError body = new ApiError(
                HttpStatus.FORBIDDEN.value(),
                "ACCESS_DENIED",
                "You do not have permission to perform this action.",
                request.getRequestURI()
        );

        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
