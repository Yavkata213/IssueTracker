package me.yavor.issuetracker.data.services.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import me.yavor.issuetracker.data.dtos.error.ApiErrorResponse;
import me.yavor.issuetracker.data.enums.ErrorCode;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/** Refusals made by the security filter use the same JSON shape as every other API error. */
@Component
@RequiredArgsConstructor
public class SecurityErrorHandler implements AuthenticationEntryPoint, AccessDeniedHandler {
    private static final Logger logger = LogManager.getLogger(SecurityErrorHandler.class);

    private final JsonMapper jsonMapper;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        logger.info("Request refused: not signed in ({})", exception.getClass().getSimpleName());
        write(response, HttpStatus.UNAUTHORIZED, new ApiErrorResponse(ErrorCode.UNAUTHENTICATED, "Please sign in."));
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
            throws IOException {
        logger.info("Request refused: no permission");
        write(response, HttpStatus.FORBIDDEN,
                new ApiErrorResponse(ErrorCode.FORBIDDEN, "You do not have permission to do this."));
    }

    private void write(HttpServletResponse response, HttpStatus status, ApiErrorResponse body) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(jsonMapper.writeValueAsString(body));
    }
}
