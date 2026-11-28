package com.example.ads.common;

import java.time.Instant;
import java.util.List;

/** Single error body shape used by every endpoint. */
public record ApiError(Instant timestamp, int status, String error, String message,
                       List<ApiFieldError> fieldErrors) {
}
