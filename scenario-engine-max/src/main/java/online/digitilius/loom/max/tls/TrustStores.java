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

package online.digitilius.loom.max.tls;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Builds an {@link SSLContext} that trusts both the JDK default {@code cacerts} and optional custom material.
 */
public final class TrustStores {

    private TrustStores() {
    }

    /**
     * Configuration for an additional truststore file or PEM certificate.
     *
     * @param path           truststore or PEM file path
     * @param password       keystore password (ignored for PEM)
     * @param type           {@code PKCS12}, {@code JKS}, or {@code PEM}
     * @param includeDefault when {@code true}, JDK {@code cacerts} remain trusted
     */
    public record TrustStoreConfig(Path path, char[] password, String type, boolean includeDefault) {
        /**
         * Clears the password array when this config is discarded.
         */
        public void clearPassword() {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
        }
    }

    /**
     * Creates an {@link SSLContext} from the supplied configuration.
     *
     * @param config optional custom trust material; {@code null} uses only JDK defaults
     * @return initialized context
     */
    public static SSLContext createSslContext(TrustStoreConfig config)
            throws GeneralSecurityException, IOException {
        X509TrustManager defaultManager = defaultTrustManager();
        List<X509TrustManager> managers = new ArrayList<>();
        if (config == null || config.includeDefault()) {
            managers.add(defaultManager);
        }
        if (config != null && config.path() != null) {
            managers.add(customTrustManager(config));
        }
        X509TrustManager composite = composite(managers.toArray(X509TrustManager[]::new));
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {composite}, null);
        return context;
    }

    private static X509TrustManager defaultTrustManager() throws GeneralSecurityException {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        return firstX509(factory);
    }

    private static X509TrustManager customTrustManager(TrustStoreConfig config)
            throws GeneralSecurityException, IOException {
        Objects.requireNonNull(config.path(), "path");
        String type = config.type() == null ? "PKCS12" : config.type().toUpperCase();
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        if ("PEM".equals(type)) {
            try (InputStream in = new BufferedInputStream(Files.newInputStream(config.path()))) {
                CertificateFactory factory = CertificateFactory.getInstance("X.509");
                int index = 0;
                for (Certificate certificate : factory.generateCertificates(in)) {
                    keyStore.setCertificateEntry("pem-" + index++, certificate);
                }
            }
        } else {
            try (InputStream in = Files.newInputStream(config.path())) {
                KeyStore loaded = KeyStore.getInstance(type);
                char[] password = config.password() == null ? new char[0] : config.password();
                loaded.load(in, password);
                var aliases = loaded.aliases();
                while (aliases.hasMoreElements()) {
                    String alias = aliases.nextElement();
                    if (loaded.isCertificateEntry(alias)) {
                        keyStore.setCertificateEntry(alias, loaded.getCertificate(alias));
                    } else if (loaded.isKeyEntry(alias)) {
                        Certificate[] chain = loaded.getCertificateChain(alias);
                        if (chain != null) {
                            for (int i = 0; i < chain.length; i++) {
                                keyStore.setCertificateEntry(alias + "-" + i, chain[i]);
                            }
                        }
                    }
                }
            }
        }
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(keyStore);
        return firstX509(factory);
    }

    private static X509TrustManager composite(X509TrustManager[] managers) {
        return new X509TrustManager() {
            @Override
            public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType)
                    throws java.security.cert.CertificateException {
                tryTrust(chain, authType, true);
            }

            @Override
            public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType)
                    throws java.security.cert.CertificateException {
                tryTrust(chain, authType, false);
            }

            private void tryTrust(java.security.cert.X509Certificate[] chain, String authType, boolean client)
                    throws java.security.cert.CertificateException {
                java.security.cert.CertificateException last = null;
                for (X509TrustManager manager : managers) {
                    try {
                        if (client) {
                            manager.checkClientTrusted(chain, authType);
                        } else {
                            manager.checkServerTrusted(chain, authType);
                        }
                        return;
                    } catch (java.security.cert.CertificateException ex) {
                        last = ex;
                    }
                }
                throw last == null
                        ? new java.security.cert.CertificateException("No trust managers configured")
                        : last;
            }

            @Override
            public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                return Arrays.stream(managers)
                        .flatMap(manager -> Arrays.stream(manager.getAcceptedIssuers()))
                        .toArray(java.security.cert.X509Certificate[]::new);
            }
        };
    }

    private static X509TrustManager firstX509(TrustManagerFactory factory) {
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509TrustManager x509) {
                return x509;
            }
        }
        throw new IllegalStateException("No X509TrustManager available");
    }
}
