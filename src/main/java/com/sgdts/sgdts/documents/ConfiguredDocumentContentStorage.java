package com.sgdts.sgdts.documents;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

/** Private Supabase Storage when configured, with a PostgreSQL fallback. */
@Component
@Slf4j
public class ConfiguredDocumentContentStorage implements DocumentContentStorage {
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final Pattern OBJECT_KEY =
            Pattern.compile("documents/[a-f0-9-]{36}/v[1-9][0-9]*/[a-f0-9-]{36}");
    private final String baseUrl;
    private final String bucket;
    private final RestClient http;

    public ConfiguredDocumentContentStorage(
            @Value("${sgdts.document-storage.supabase-url:}") String baseUrl,
            @Value("${sgdts.document-storage.supabase-service-key:}") String serviceKey,
            @Value("${sgdts.document-storage.bucket:sgdts-private-documents}") String bucket,
            @Value("${sgdts.document-storage.required:false}") boolean required) {
        this.baseUrl = baseUrl.trim().replaceAll("/+$", "");
        this.bucket = bucket.trim();
        String key = serviceKey.trim();
        if (required && this.baseUrl.isEmpty()) {
            throw new IllegalStateException("Supabase Storage must be configured for this environment");
        }
        if (this.baseUrl.isEmpty() != key.isEmpty() || !this.bucket.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalStateException("Configure a valid Supabase storage URL, service key and bucket together");
        }
        if (!this.baseUrl.isEmpty()) {
            URI origin = URI.create(this.baseUrl);
            if (!"https".equalsIgnoreCase(origin.getScheme()) || origin.getHost() == null
                    || origin.getUserInfo() != null || !origin.getPath().isEmpty()
                    || origin.getQuery() != null || origin.getFragment() != null) {
                throw new IllegalStateException("Supabase storage requires an HTTPS origin");
            }
        }
        var factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(factory)
                .defaultHeader("apikey", key).defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + key)
                .defaultStatusHandler(status -> !status.is2xxSuccessful(), (request, response) -> {
                    throw new IOException("Private storage request returned HTTP " + response.getStatusCode().value());
                }).build();
    }

    @Override
    public StoredObject store(UUID groupId, int version, String contentType, byte[] content) {
        if (baseUrl.isEmpty()) return new StoredObject(null, content);
        String key = "documents/" + groupId + "/v" + version + "/" + UUID.randomUUID();
        http.post().uri(objectUrl(key)).header(HttpHeaders.CONTENT_TYPE, contentType)
                .header("x-upsert", "false").body(content).retrieve().toBodilessEntity();
        return new StoredObject(key, null);
    }

    @Override
    public byte[] load(ApplicationDocument document) {
        String key = document.getStorageKey();
        if (key == null || key.isBlank()) {
            if (document.getContent() == null) throw new IllegalStateException("Document content is unavailable");
            return document.getContent();
        }
        return http.get().uri(objectUrl(key)).exchange((request, response) -> {
            if (!response.getStatusCode().is2xxSuccessful()) throw new IOException("Private storage download failed");
            byte[] bytes = response.getBody().readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES || bytes.length != document.getFileSize()) {
                throw new IOException("Private storage object size is invalid");
            }
            return bytes;
        });
    }

    @Override
    public void delete(String key) {
        if (key == null || key.isBlank() || baseUrl.isEmpty()) return;
        try {
            http.delete().uri(objectUrl(key)).retrieve().toBodilessEntity();
        } catch (RuntimeException failure) {
            log.warn("Private document storage cleanup failed type={}", failure.getClass().getSimpleName());
        }
    }

    private URI objectUrl(String key) {
        if (baseUrl.isEmpty() || !OBJECT_KEY.matcher(key).matches()) {
            throw new IllegalStateException("Invalid private document storage reference");
        }
        return URI.create(baseUrl + "/storage/v1/object/" + bucket + "/" + key);
    }
}
