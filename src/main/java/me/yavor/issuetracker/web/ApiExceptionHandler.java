package me.yavor.issuetracker.web;

import me.yavor.issuetracker.data.dtos.error.ErrorResponse;
import me.yavor.issuetracker.data.enums.ErrorCode;
import me.yavor.issuetracker.utils.exceptions.ExceptionLogger;
import me.yavor.issuetracker.utils.exceptions.impl.business.BusinessException;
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
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns exceptions into the API's error body. Internal details never reach the client.
 *
 * <p>Requests refused before they reach a service are logged without their content: the exception
 * messages repeat what was sent, which can be a password.
 */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger logger = LogManager.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusiness(BusinessException exception) {
        ExceptionLogger.logException(exception);

        String message = exception.getMessage();

        return switch (exception) {
            case InvalidInputException invalid -> respond(HttpStatus.BAD_REQUEST,
                    new ErrorResponse(ErrorCode.VALIDATION, message, invalid.field()));
            case UnauthenticatedException ignored -> respond(HttpStatus.UNAUTHORIZED,
                    new ErrorResponse(ErrorCode.UNAUTHENTICATED, message));
            case ResourceNotFoundException ignored -> respond(HttpStatus.NOT_FOUND,
                    new ErrorResponse(ErrorCode.NOT_FOUND, message));
            case TooManyRequestsException ignored -> respond(HttpStatus.TOO_MANY_REQUESTS,
                    new ErrorResponse(ErrorCode.VALIDATION, message));
            default -> respond(HttpStatus.BAD_REQUEST, new ErrorResponse(ErrorCode.VALIDATION, message));
        };
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleInvalidBody(MethodArgumentNotValidException exception) {
        FieldError error = exception.getBindingResult().getFieldError();
        logger.info("Request refused: invalid field {}", error == null ? "unknown" : error.getField());

        return respond(HttpStatus.BAD_REQUEST, error == null
                ? new ErrorResponse(ErrorCode.VALIDATION, "The request is not valid.")
                : new ErrorResponse(ErrorCode.VALIDATION, error.getDefaultMessage(), error.getField()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException exception) {
        logger.info("Request refused: unreadable body");

        return respond(HttpStatus.BAD_REQUEST, new ErrorResponse(ErrorCode.VALIDATION, "The request is not valid."));
    }

    /** A unique constraint refused the write: someone else was faster. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleConflict(DataIntegrityViolationException exception) {
        ExceptionLogger.logException(exception);

        return respond(HttpStatus.CONFLICT,
                new ErrorResponse(ErrorCode.CONFLICT, "This was changed in the meantime. Please try again."));
    }

    /** Another request kept the same object busy. */
    @ExceptionHandler(LockTimeoutException.class)
    public ResponseEntity<ErrorResponse> handleBusy(LockTimeoutException exception) {
        ExceptionLogger.logException(exception);

        return respond(HttpStatus.CONFLICT,
                new ErrorResponse(ErrorCode.CONFLICT, "This is taking longer than usual. Please try again."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleOther(Exception exception) {
        // Spring's own web exceptions (unknown path, wrong method, ...) carry their status.
        if (exception instanceof org.springframework.web.ErrorResponse framework) {
            HttpStatusCode status = framework.getStatusCode();

            if (status.is5xxServerError()) {
                ExceptionLogger.logException(exception);
            } else {
                logger.info("Request refused with status {} ({})",
                        status.value(), exception.getClass().getSimpleName());
            }

            ErrorCode code = status.value() == HttpStatus.NOT_FOUND.value() ? ErrorCode.NOT_FOUND : ErrorCode.VALIDATION;

            return ResponseEntity.status(status).body(new ErrorResponse(code, "The request could not be handled."));
        }

        ExceptionLogger.logException(exception);

        return respond(HttpStatus.INTERNAL_SERVER_ERROR,
                new ErrorResponse(ErrorCode.UNKNOWN, "Something went wrong. Please try again."));
    }

    private static ResponseEntity<ErrorResponse> respond(HttpStatus status, ErrorResponse body) {
        return ResponseEntity.status(status).body(body);
    }
}
