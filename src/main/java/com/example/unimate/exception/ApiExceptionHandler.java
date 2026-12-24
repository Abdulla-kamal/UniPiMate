package com.example.unimate.exception;

import java.util.List;
import com.mongodb.MongoException;
import org.neo4j.driver.exceptions.Neo4jException;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Convert application and database failures into consistent HTTP error responses.
@RestControllerAdvice
public class ApiExceptionHandler {
    // Preserve the status and reason selected by the service.
    @ExceptionHandler(ResponseStatusException.class)
    ProblemDetail businessError(ResponseStatusException error) {
        return error.getBody();
    }

    // Report a temporary graph failure without exposing driver details.
    @ExceptionHandler(Neo4jException.class)
    ProblemDetail graphError() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Graph temporarily unavailable.");
    }

    // Look through wrapped exceptions to separate write conflicts from database outages.
    @ExceptionHandler({TransactionException.class, DataAccessException.class, MongoException.class})
    ProblemDetail databaseError(RuntimeException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            // MongoDB codes 112 and 11000 mean a write conflict and a duplicate key.
            if (cause instanceof MongoException mongo && (mongo.getCode() == 112
                    || mongo.getCode() == 11000 || mongo.hasErrorLabel("TransientTransactionError"))) {
                return conflict();
            }
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Database operation unavailable.");
    }

    // Return each invalid field name once without echoing the submitted values.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidFields(MethodArgumentNotValidException failure) {
        ProblemDetail problem = invalidInput();
        List<String> fields = failure.getFieldErrors().stream()
                .map(error -> error.getField()).distinct().sorted().toList();
        problem.setProperty("fields", fields);
        return problem;
    }

    // Map unreadable input and validation failures to HTTP 400.
    @ExceptionHandler({HttpMessageNotReadableException.class, ConstraintViolationException.class})
    ProblemDetail invalidInput() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request data.");
    }

    // A duplicate key or an outdated document version conflicts with the stored state.
    @ExceptionHandler({DuplicateKeyException.class, OptimisticLockingFailureException.class})
    ProblemDetail conflict() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The operation conflicts with existing data.");
    }
}
