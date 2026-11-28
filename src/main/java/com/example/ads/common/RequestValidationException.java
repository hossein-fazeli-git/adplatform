package com.example.ads.common;

import java.util.List;

public class RequestValidationException extends RuntimeException {
    private final transient List<ApiFieldError> fieldErrors;

    public RequestValidationException(String message, List<ApiFieldError> fieldErrors) {
        super(message);
        this.fieldErrors = fieldErrors;
    }

    public RequestValidationException(String field, String message) {
        this(message, List.of(new ApiFieldError(field, message)));
    }

    public List<ApiFieldError> getFieldErrors() {
        return fieldErrors;
    }
}
