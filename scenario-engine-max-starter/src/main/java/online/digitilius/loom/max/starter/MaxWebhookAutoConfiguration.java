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

import online.digitilius.loom.max.MaxAdapter;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.Executor;

/**
 * Registers {@link MaxWebhookController} when servlet web and webhook mode are active.
 */
@AutoConfiguration(after = MaxAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(RestController.class)
@ConditionalOnProperty(prefix = "loom.max", name = "enabled", havingValue = "true")
@ConditionalOnProperty(prefix = "loom.max", name = "mode", havingValue = "webhook")
public class MaxWebhookAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    MaxWebhookController maxWebhookController(
            MaxAdapter adapter,
            MaxProperties properties,
            ObjectMapper mapper,
            Executor maxWebhookExecutor
    ) {
        String configured = properties.getWebhook().getSecret();
        if (!StringUtils.hasText(configured)) {
            throw new IllegalStateException("loom.max.webhook.secret is required in webhook mode");
        }
        return new MaxWebhookController(adapter, configured, mapper, maxWebhookExecutor);
    }
}
