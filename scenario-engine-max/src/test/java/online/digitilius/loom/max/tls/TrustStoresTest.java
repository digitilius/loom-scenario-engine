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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.X509Certificate;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

class TrustStoresTest {

    @Test
    void buildsDefaultSslContext() throws Exception {
        SSLContext context = TrustStores.createSslContext(null);
        assertThat(context.getProtocol()).isEqualTo("TLS");
    }

    @Test
    void mergesCustomPemWithJdkTrust(@TempDir Path dir) throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509Certificate sample = null;
        for (var manager : factory.getTrustManagers()) {
            if (manager instanceof javax.net.ssl.X509TrustManager x509
                    && x509.getAcceptedIssuers().length > 0) {
                sample = x509.getAcceptedIssuers()[0];
                break;
            }
        }
        assertThat(sample).isNotNull();
        Path pem = dir.resolve("custom.pem");
        String encoded = "-----BEGIN CERTIFICATE-----\n"
                + java.util.Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(sample.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
        Files.writeString(pem, encoded);
        SSLContext context = TrustStores.createSslContext(
                new TrustStores.TrustStoreConfig(pem, null, "PEM", true));
        assertThat(context).isNotNull();
    }

    @Test
    void customTrustStoreWithoutDefault(@TempDir Path dir) throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        X509Certificate sample = factory.getTrustManagers()[0] instanceof javax.net.ssl.X509TrustManager x509
                ? x509.getAcceptedIssuers()[0]
                : null;
        Path pem = dir.resolve("only.pem");
        String encoded = "-----BEGIN CERTIFICATE-----\n"
                + java.util.Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(sample.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
        Files.writeString(pem, encoded);
        assertThat(TrustStores.createSslContext(new TrustStores.TrustStoreConfig(
                pem, null, "PEM", false))).isNotNull();
    }
}
