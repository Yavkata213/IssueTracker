package me.yavor.issuetracker.web;

import me.yavor.issuetracker.data.dtos.error.ApiErrorResponse;
import me.yavor.issuetracker.data.enums.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ApiExceptionHandlerTest {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    private ResponseEntity<ApiErrorResponse> refusedWith(String sqlState) {
        return handler.handleConflict(new DataIntegrityViolationException("refused",
                new RuntimeException("wrapped", new SQLException("database said no", sqlState))));
    }

    @Test
    void aValueTheDatabaseRulesOutIsABadRequest() {
        // 23514 check, 23502 not null, 22001 too long
        for (String state : new String[]{"23514", "23502", "22001"}) {
            ResponseEntity<ApiErrorResponse> response = refusedWith(state);

            assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode(), state);
            assertNotNull(response.getBody());
            assertEquals(ErrorCode.VALIDATION, response.getBody().code());
            // Nothing of the database error reaches the client.
            assertEquals("The request is not valid.", response.getBody().message());
        }
    }

    @Test
    void aLostUniquenessRaceIsAConflict() {
        for (String state : new String[]{"23505", "23503"}) {
            ResponseEntity<ApiErrorResponse> response = refusedWith(state);

            assertEquals(HttpStatus.CONFLICT, response.getStatusCode(), state);
            assertEquals(ErrorCode.CONFLICT, response.getBody().code());
        }

        assertEquals(HttpStatus.CONFLICT,
                handler.handleConflict(new DataIntegrityViolationException("no sql cause")).getStatusCode());
    }
}
