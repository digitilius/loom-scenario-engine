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

package online.digitilius.loom.max.api;

import static org.assertj.core.api.Assertions.assertThat;

import online.digitilius.loom.max.api.model.Update;

import tools.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

class UpdateJsonTest {

    private final ObjectMapper mapper = MaxJson.createMapper();

    @ParameterizedTest
    @ValueSource(strings = {
            "max/updates/message_created.json",
            "max/updates/message_callback.json",
            "max/updates/bot_started.json"
    })
    void fixturesDeserialize(String resource) throws Exception {
        byte[] json = getClass().getClassLoader().getResourceAsStream(resource).readAllBytes();
        Update update = mapper.readValue(new String(json, StandardCharsets.UTF_8), Update.class);
        assertThat(update.updateType()).isNotBlank();
        if ("max/updates/bot_started.json".equals(resource)) {
            assertThat(update.chatId()).isEqualTo(4242L);
            assertThat(update.message()).isNull();
        }
    }

    @Test
    void unknownFieldsIgnored() throws Exception {
        Update update = mapper.readValue("""
                {"update_type":"x","timestamp":1,"extra":true}
                """, Update.class);
        assertThat(update.updateType()).isEqualTo("x");
    }
}
