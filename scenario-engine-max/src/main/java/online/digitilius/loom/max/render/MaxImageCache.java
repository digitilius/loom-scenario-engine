/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.max.render;

import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.model.UploadResult;
import online.digitilius.loom.max.api.model.UploadUrlResponse;
import online.digitilius.loom.max.delivery.RetryPolicy;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Thread-safe LRU cache of image upload tokens keyed by SHA-256 of file bytes.
 */
public final class MaxImageCache {

    private final MaxApiClient client;
    private final RetryPolicy retryPolicy;
    private final Map<String, String> cache;

    /**
     * @param client     Max API client
     * @param retryPolicy retry helper (handles {@code attachment.not.ready} on downstream sends)
     * @param maxEntries  LRU capacity
     */
    public MaxImageCache(MaxApiClient client, RetryPolicy retryPolicy, int maxEntries) {
        this.client = Objects.requireNonNull(client, "client");
        this.retryPolicy = retryPolicy == null ? new RetryPolicy() : retryPolicy;
        int capacity = Math.max(1, maxEntries);
        this.cache = new LinkedHashMap<>(capacity, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                return size() > capacity;
            }
        };
    }

    /**
     * Returns an upload token for the image bytes, uploading on cache miss.
     *
     * @param bytes      image content
     * @param fileName   multipart file name
     * @param contentType MIME type
     * @return attachment token
     */
    public String tokenFor(byte[] bytes, String fileName, String contentType) throws Exception {
        Objects.requireNonNull(bytes, "bytes");
        String key = sha256Hex(bytes);
        synchronized (cache) {
            String hit = cache.get(key);
            if (hit != null) {
                return hit;
            }
        }
        String token = upload(bytes, fileName, contentType);
        synchronized (cache) {
            cache.put(key, token);
        }
        return token;
    }

    /**
     * Clears a cached token (for example after an invalid-token API error).
     *
     * @param bytes image bytes whose cache entry should drop
     */
    public void invalidate(byte[] bytes) {
        if (bytes == null) {
            return;
        }
        String key = sha256Hex(bytes);
        synchronized (cache) {
            cache.remove(key);
        }
    }

    private String upload(byte[] bytes, String fileName, String contentType) throws Exception {
        return retryPolicy.execute(() -> {
            UploadUrlResponse endpoint = client.createUpload("image");
            String token = endpoint.token();
            URI uploadUri = URI.create(endpoint.url());
            UploadResult result = client.uploadMultipart(
                    uploadUri,
                    bytes,
                    fileName == null ? "image.bin" : fileName,
                    contentType == null ? "application/octet-stream" : contentType);
            if (result.token() != null && !result.token().isBlank()) {
                return result.token();
            }
            if (token != null && !token.isBlank()) {
                return token;
            }
            throw new IllegalStateException("upload response did not include token");
        });
    }

    static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    int cachedEntries() {
        synchronized (cache) {
            return cache.size();
        }
    }
}
