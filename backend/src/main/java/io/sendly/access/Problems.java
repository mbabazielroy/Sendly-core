package io.sendly.access;

import jakarta.servlet.http.*;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.io.IOException;

@RestControllerAdvice
class Problems extends ResponseEntityExceptionHandler {
    static class Failure extends RuntimeException {
        final int status;

        Failure(int status, String code) {
            super(code);
            this.status = status;
        }
    }

    record Error(String code, Object requestId) {}

    @ExceptionHandler(Exception.class)
    ResponseEntity<Error> unexpected(Exception e, HttpServletRequest req) {
        org.slf4j.LoggerFactory.getLogger(Problems.class)
                .error(
                        "Request {} failed with {}",
                        req.getAttribute("requestId"),
                        e.getClass().getSimpleName());
        return ResponseEntity.internalServerError()
                .body(new Error("INTERNAL_ERROR", req.getAttribute("requestId")));
    }

    @ExceptionHandler(Failure.class)
    ResponseEntity<Error> failure(Failure e, HttpServletRequest req) {
        return ResponseEntity.status(e.status)
                .body(new Error(e.getMessage(), req.getAttribute("requestId")));
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(
            Object body,
            org.springframework.http.HttpHeaders headers,
            org.springframework.http.HttpStatusCode status,
            org.springframework.web.context.request.WebRequest request) {
        return new ResponseEntity<>(
                new Error("INVALID_REQUEST", request.getAttribute("requestId", 0)),
                headers,
                status);
    }

    static void reject(HttpServletRequest req, HttpServletResponse res, int status, String code)
            throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter()
                .write(
                        "{\"code\":\""
                                + code
                                + "\",\"requestId\":\""
                                + req.getAttribute("requestId")
                                + "\"}");
    }
}
