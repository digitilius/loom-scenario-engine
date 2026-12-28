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

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import online.digitilius.loom.autoconfigure.engine.EngineAutoConfiguration;
import online.digitilius.loom.engine.adapter.ControlBinding;
import online.digitilius.loom.engine.adapter.EngineProvider;
import online.digitilius.loom.engine.adapter.InMemoryControlBinding;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.max.MaxAdapter;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.delivery.RateLimiter;
import online.digitilius.loom.max.delivery.RetryPolicy;
import online.digitilius.loom.max.poll.PollMessages;
import online.digitilius.loom.max.render.MaxImageCache;
import online.digitilius.loom.max.render.MaxScreens;
import online.digitilius.loom.max.session.LiveMessageRegistry;
import online.digitilius.loom.max.session.ScreenDelivery;
import online.digitilius.loom.max.tls.TrustStores;
import online.digitilius.loom.max.transport.LongPollingReceiver;
import online.digitilius.loom.max.transport.UpdateDeduplicator;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.function.Consumer;

/**
 * Spring Boot auto-configuration for {@link MaxAdapter}.
 */
@AutoConfiguration(after = EngineAutoConfiguration.class)
@ConditionalOnClass(MaxAdapter.class)
@ConditionalOnProperty(prefix = "loom.max", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(MaxProperties.class)
public class MaxAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ControlBinding maxControlBinding() {
        return new InMemoryControlBinding();
    }

    @Bean
    @ConditionalOnMissingBean
    JsonMapper maxObjectMapper() {
        return MaxJson.createMapper();
    }

    @Bean
    @ConditionalOnMissingBean
    MaxApiClient maxApiClient(MaxProperties properties) throws Exception {
        if (!StringUtils.hasText(properties.getToken())) {
            throw new IllegalStateException("loom.max.token is required when loom.max.enabled=true");
        }
        MaxApiClient.Builder builder = MaxApiClient.builder()
                .token(properties.getToken())
                .baseUrl(properties.getBaseUrl());
        MaxProperties.TrustStore trust = properties.getTrustStore();
        if (StringUtils.hasText(trust.getPath())) {
            TrustStores.TrustStoreConfig config = new TrustStores.TrustStoreConfig(
                    Path.of(trust.getPath()),
                    trust.getPassword() == null ? null : trust.getPassword().toCharArray(),
                    trust.getType(),
                    trust.isIncludeDefault());
            builder.sslContext(TrustStores.createSslContext(config));
        }
        return builder.build();
    }

    @Bean
    @ConditionalOnMissingBean
    DialogOutbox maxDialogOutbox() {
        return new DialogOutbox(new RateLimiter(System::nanoTime), new RetryPolicy());
    }

    @Bean
    @ConditionalOnMissingBean
    LiveMessageRegistry maxLiveMessageRegistry() {
        return new LiveMessageRegistry(Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean
    MaxImageCache maxImageCache(MaxApiClient client, MaxProperties properties) {
        return new MaxImageCache(client, new RetryPolicy(), properties.getImageCacheSize());
    }

    @Bean
    @ConditionalOnMissingBean
    MaxScreens maxScreens(ObjectMapper mapper) {
        return new MaxScreens(mapper);
    }

    @Bean
    @ConditionalOnMissingBean
    ScreenDelivery maxScreenDelivery(
            MaxApiClient client,
            DialogOutbox outbox,
            LiveMessageRegistry registry
    ) {
        return new ScreenDelivery(client, outbox, registry);
    }

    @Bean
    @ConditionalOnMissingBean
    PollMessages maxPollMessages(MaxApiClient client, DialogOutbox outbox, ObjectMapper mapper) {
        return new PollMessages(client, outbox, mapper);
    }

    @Bean
    @ConditionalOnMissingBean
    UpdateDeduplicator maxUpdateDeduplicator() {
        return new UpdateDeduplicator(Clock.systemUTC());
    }

    /**
     * Pass this consumer to {@link online.digitilius.loom.engine.adapter.LruEngineProvider}
     * together with {@link MaxProperties#getMaxInstances()} so LRU eviction clears live messages.
     */
    @Bean
    @ConditionalOnMissingBean(name = "maxEngineInstanceEvicted")
    Consumer<String> maxEngineInstanceEvicted(LiveMessageRegistry liveRegistry, PollMessages pollMessages) {
        return instanceId -> {
            liveRegistry.onEvicted(instanceId);
            pollMessages.clearInstance(instanceId);
        };
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    MaxAdapter maxAdapter(
            MaxProperties properties,
            ObjectProvider<EngineProvider<ScenarioEngine>> engineProvider,
            ControlBinding binding,
            MaxApiClient client,
            DialogOutbox outbox,
            UpdateDeduplicator deduplicator,
            LiveMessageRegistry liveRegistry,
            MaxImageCache imageCache,
            MaxScreens screens,
            ScreenDelivery delivery,
            PollMessages pollMessages
    ) {
        EngineProvider<ScenarioEngine> engines = engineProvider.getIfAvailable();
        if (engines == null) {
            throw new IllegalStateException(
                    "EngineProvider<ScenarioEngine> bean is required when loom.max.enabled=true");
        }
        MaxAdapter.Builder builder = new MaxAdapter.Builder()
                .engines(engines)
                .binding(binding)
                .client(client)
                .outbox(outbox)
                .deduplicator(deduplicator)
                .liveRegistry(liveRegistry)
                .imageCache(imageCache)
                .screens(screens)
                .delivery(delivery)
                .pollMessages(pollMessages);
        MaxAdapter[] holder = new MaxAdapter[1];
        if (properties.getMode() == MaxProperties.Mode.polling) {
            LongPollingReceiver receiver = new LongPollingReceiver(
                    client,
                    30,
                    100,
                    List.of(
                            "message_created",
                            "message_callback",
                            "bot_started",
                            "bot_stopped",
                            "dialog_removed",
                            "dialog_cleared"),
                    update -> {
                        if (holder[0] != null) {
                            holder[0].onUpdate(update);
                        }
                    });
            builder.pollingReceiver(receiver);
        } else {
            builder.webhookMode(true);
        }
        MaxAdapter adapter = builder.build();
        holder[0] = adapter;
        return adapter;
    }

    @Bean
    @ConditionalOnMissingBean
    MaxAdapterLifecycle maxAdapterLifecycle(MaxAdapter adapter) {
        return new MaxAdapterLifecycle(adapter);
    }
}
