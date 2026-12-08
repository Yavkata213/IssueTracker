package me.yavor.issuetracker.web;

import jakarta.servlet.http.HttpServletRequest;
import me.yavor.issuetracker.data.dtos.error.ApiErrorResponse;
import me.yavor.issuetracker.data.enums.ErrorCode;
import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import me.yavor.issuetracker.utils.exceptions.impl.business.BusinessException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ForbiddenException;
import me.yavor.issuetracker.utils.exceptions.impl.business.InvalidInputException;
import me.yavor.issuetracker.utils.exceptions.impl.business.ResourceNotFoundException;
import me.yavor.issuetracker.utils.exceptions.impl.business.TooManyRequestsException;
import me.yavor.issuetracker.utils.exceptions.impl.business.UnauthenticatedException;
import me.yavor.issuetracker.utils.exceptions.impl.technical.LockTimeoutException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.sql.SQLException;

/**
 * Turns exceptions into the API's error body. Internal details never reach the client.
 *
 * <p>Requests refused before they reach a service are logged without their content: the exception
 * messages repeat what was sent, which can be a password.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger logger = LogManager.getLogger(ApiExceptionHandler.class);
    private static final String ATTACHMENTS_PATH = "/attachments";
    private static final String SQL_STATE_CHECK_VIOLATION = "23514";
    private static final String SQL_STATE_NOT_NULL_VIOLATION = "23502";
    private static final String SQL_STATE_VALUE_TOO_LONG = "22001";

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiErrorResponse> handleBusiness(BusinessException exception) {
        ExceptionLogger.logException(exception);

        String message = exception.getMessage();

        return switch (exception) {
            case InvalidInputException invalid -> respond(HttpStatus.BAD_REQUEST,
                    new ApiErrorResponse(ErrorCode.VALIDATION, message, invalid.field()));
            case ForbiddenException ignored -> respond(HttpStatus.FORBIDDEN,
                    new ApiErrorResponse(ErrorCode.FORBIDDEN, message));
            case UnauthenticatedException ignored -> respond(HttpStatus.UNAUTHORIZED,
                    new ApiErrorResponse(ErrorCode.UNAUTHENTICATED, message));
            case ResourceNotFoundException ignored -> respond(HttpStatus.NOT_FOUND,
                    new ApiErrorResponse(ErrorCode.NOT_FOUND, message));
            case TooManyRequestsException ignored -> respond(HttpStatus.TOO_MANY_REQUESTS,
                    new ApiErrorResponse(ErrorCode.VALIDATION, message));
            default -> respond(HttpStatus.BAD_REQUEST, new ApiErrorResponse(ErrorCode.VALIDATION, message));
        };
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidBody(MethodArgumentNotValidException exception) {
        FieldError error = exception.getBindingResult().getFieldError();
        String field = error == null
                ? "unknown"
                : error.getField();
        logger.info("Request refused: invalid field {}", field);

        return respond(HttpStatus.BAD_REQUEST, error == null
                ? new ApiErrorResponse(ErrorCode.VALIDATION, "The request is not valid.")
                : new ApiErrorResponse(ErrorCode.VALIDATION, error.getDefaultMessage(), error.getField()));
    }

    /** A query or path value of the wrong type ("before=abc"). The value is not echoed back. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleWrongType(MethodArgumentTypeMismatchException exception) {
        logger.info("Request refused: invalid parameter {}", exception.getName());

        return respond(HttpStatus.BAD_REQUEST, new ApiErrorResponse(ErrorCode.VALIDATION,
                "The request is not valid.", exception.getName()));
    }

    /**
     * An upload over the limit of the server settings (the services refuse smaller ones with a clearer message).
     * Only the attachments endpoint takes files up to that limit; any other upload is the workspace logo.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException exception,
                                                                 HttpServletRequest request) {
        logger.info("Request refused: upload too large");

        if (request.getRequestURI().endsWith(ATTACHMENTS_PATH)) {
            return respond(HttpStatus.BAD_REQUEST,
                    new ApiErrorResponse(ErrorCode.VALIDATION, "The file is larger than 10 MB.", "file"));
        }

        return respond(HttpStatus.BAD_REQUEST,
                new ApiErrorResponse(ErrorCode.VALIDATION, "The logo must be at most 2 MB.", "logo"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException exception) {
        logger.info("Request refused: unreadable body");

        return respond(HttpStatus.BAD_REQUEST, new ApiErrorResponse(ErrorCode.VALIDATION, "The request is not valid."));
    }

    /**
     * The database refused a write. A value that breaks a CHECK, NOT NULL or length rule is a bad request
     * (the services check these first, so reaching this is a gap worth fixing: it is logged). Anything else,
     * a unique constraint above all, means someone else was faster.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(DataIntegrityViolationException exception) {
        ExceptionLogger.logException(exception);

        return switch (sqlState(exception)) {
            case SQL_STATE_CHECK_VIOLATION, SQL_STATE_NOT_NULL_VIOLATION, SQL_STATE_VALUE_TOO_LONG ->
                    respond(HttpStatus.BAD_REQUEST, new ApiErrorResponse(ErrorCode.VALIDATION, "The request is not valid."));
            default -> respond(HttpStatus.CONFLICT,
                    new ApiErrorResponse(ErrorCode.CONFLICT, "This was changed in the meantime. Please try again."));
        };
    }

    /** The SQLSTATE of the database error behind an exception, or an empty text when there is none. */
    private static String sqlState(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }

        return "";
    }

    /** Another request kept the same object busy. */
    @ExceptionHandler(LockTimeoutException.class)
    public ResponseEntity<ApiErrorResponse> handleBusy(LockTimeoutException exception) {
        ExceptionLogger.logException(exception);

        return respond(HttpStatus.CONFLICT,
                new ApiErrorResponse(ErrorCode.CONFLICT, "This is taking longer than usual. Please try again."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleOther(Exception exception) {
        // Spring's own web exceptions (unknown path, wrong method, ...) carry their status.
        if (exception instanceof ErrorResponse framework) {
            HttpStatusCode status = framework.getStatusCode();

            if (status.is5xxServerError()) {
                ExceptionLogger.logException(exception);
            } else {
                logger.info("Request refused with status {} ({})",
                        status.value(), exception.getClass().getSimpleName());
            }

            ErrorCode code = status.value() == HttpStatus.NOT_FOUND.value()
                    ? ErrorCode.NOT_FOUND
                    : ErrorCode.VALIDATION;

            return ResponseEntity.status(status).body(new ApiErrorResponse(code, "The request could not be handled."));
        }

        ExceptionLogger.logException(exception);

        return respond(HttpStatus.INTERNAL_SERVER_ERROR,
                new ApiErrorResponse(ErrorCode.UNKNOWN, "Something went wrong. Please try again."));
    }

    private static ResponseEntity<ApiErrorResponse> respond(HttpStatus status, ApiErrorResponse body) {
        return ResponseEntity.status(status).body(body);
    }
}
