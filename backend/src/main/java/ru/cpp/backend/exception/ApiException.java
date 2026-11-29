package ru.cpp.backend.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Ожидаемая бизнес-ошибка. Теперь может нести ещё и ошибки по конкретным полям формы
 * (как $errors->get('field') в Laravel).
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, String> fieldErrors;   // может быть null

    public ApiException(HttpStatus status, String message) {
        this(status, message, null);   // вызов другого конструктора этого же класса
    }

    public ApiException(HttpStatus status, String message, Map<String, String> fieldErrors) {
        super(message);
        this.status = status;
        this.fieldErrors = fieldErrors;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}