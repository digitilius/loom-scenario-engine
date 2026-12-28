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

package online.digitilius.loom.max.starter;

import online.digitilius.loom.max.api.MaxApiClient;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the Max messenger adapter ({@code loom.max.*}).
 */
@ConfigurationProperties(prefix = "loom.max")
public class MaxProperties {

    private boolean enabled;
    private String token;
    private String baseUrl = MaxApiClient.DEFAULT_BASE_URL;
    private Mode mode = Mode.polling;
    private final Webhook webhook = new Webhook();
    private final TrustStore trustStore = new TrustStore();
    private int maxInstances = 500;
    private int imageCacheSize = 500;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public Mode getMode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public Webhook getWebhook() {
        return webhook;
    }

    public TrustStore getTrustStore() {
        return trustStore;
    }

    public int getMaxInstances() {
        return maxInstances;
    }

    public void setMaxInstances(int maxInstances) {
        this.maxInstances = maxInstances;
    }

    public int getImageCacheSize() {
        return imageCacheSize;
    }

    public void setImageCacheSize(int imageCacheSize) {
        this.imageCacheSize = imageCacheSize;
    }

    public enum Mode {
        polling,
        webhook
    }

    public static class Webhook {
        private String path = "/max/webhook";
        private String secret;

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }
    }

    public static class TrustStore {
        private String path;
        private String password;
        private String type = "PKCS12";
        private boolean includeDefault = true;

        public String getPath() {
            return path;
        }

        public void setPath(String path) {
            this.path = path;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public boolean isIncludeDefault() {
            return includeDefault;
        }

        public void setIncludeDefault(boolean includeDefault) {
            this.includeDefault = includeDefault;
        }
    }
}
