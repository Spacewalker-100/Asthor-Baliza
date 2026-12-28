package com.asthor.coreservice.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Business error with its HTTP status and {@code code}. {@link GlobalExceptionHandler} already renders any
 * {@link ErrorResponseException}, so new errors need no extra handler.
 */
public abstract class ApiException extends ErrorResponseException {

    protected ApiException(HttpStatus status, String code, String detail) {
        super(status, problem(status, code, detail), null);
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, detail);
        body.setProperty("code", code);
        return body;
    }
}
