package ru.mcs.genus.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ru.mcs.genus.access.AccessException;
import ru.mcs.genus.pivot.model.PivotException;

import java.util.Map;

@RestControllerAdvice(basePackageClasses = ApiExceptionHandler.class, annotations = org.springframework.web.bind.annotation.RestController.class)
public class ApiExceptionHandler {

    @ExceptionHandler(AccessException.class)
    public ResponseEntity<Map<String, String>> access(AccessException e) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(PivotException.class)
    public ResponseEntity<Map<String, String>> pivot(PivotException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
}
