package com.example.ads.support;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;

/**
 * Minimal HTTP client for black-box API tests. It uses java.net.http because it supports PATCH and
 * needs no extra dependency.
 */
public class ApiClient {

    public record Resp(int status, String raw, JsonNode body, java.net.http.HttpHeaders headers) {
        public String header(String name) {
            return headers.firstValue(name).orElse(null);
        }
    }

    private final String baseUrl;
    private final HttpClient http = HttpClient.newHttpClient();
    // Keeps decimals exact so tests can assert scale, e.g. 1000.0000.
    private final ObjectMapper mapper = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    public ApiClient(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    public Resp get(String path) {
        return send("GET", path, null);
    }

    public Resp post(String path, Object body) {
        return send("POST", path, toJson(body));
    }

    public Resp put(String path, Object body) {
        return send("PUT", path, toJson(body));
    }

    public Resp patch(String path, Object body) {
        return send("PATCH", path, toJson(body));
    }

    public Resp delete(String path) {
        return send("DELETE", path, null);
    }

    public Resp postRaw(String path, String rawJson) {
        return send("POST", path, rawJson);
    }

    private String toJson(Object body) {
        try {
            return mapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private Resp send(String method, String path, String json) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .header("Accept", "application/json");
            if (json != null) {
                b.header("Content-Type", "application/json");
                b.method(method, BodyPublishers.ofString(json));
            } else {
                b.method(method, BodyPublishers.noBody());
            }
            HttpResponse<String> r = http.send(b.build(), BodyHandlers.ofString());
            JsonNode node = r.body() == null || r.body().isBlank() ? null : mapper.readTree(r.body());
            return new Resp(r.statusCode(), r.body(), node, r.headers());
        } catch (Exception e) {
            throw new IllegalStateException("HTTP call failed: " + method + " " + path, e);
        }
    }
}
