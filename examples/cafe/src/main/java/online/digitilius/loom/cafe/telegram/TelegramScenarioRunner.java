/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package online.digitilius.loom.cafe.telegram;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import online.digitilius.loom.cafe.ScenarioEngineFactory;
import online.digitilius.loom.engine.adapter.ControlBinding;
import online.digitilius.loom.engine.adapter.HostEffects;
import online.digitilius.loom.engine.adapter.InputEvents;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.model.action.CancelAction;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Profile("telegram")
public class TelegramScenarioRunner implements CommandLineRunner {

    private final ScenarioEngineFactory engines;
    private final ControlBinding binding;
    private final ObjectMapper mapper;
    private final String token;
    private final Map<Long, Long> liveMessages = new ConcurrentHashMap<>();

    public TelegramScenarioRunner(
            ScenarioEngineFactory engines,
            ControlBinding binding,
            ObjectMapper mapper,
            @Value("${cafe.telegram.token:}") String token
    ) {
        this.engines = engines;
        this.binding = binding;
        this.mapper = mapper;
        this.token = token;
    }

    @Override
    public void run(String... args) throws Exception {
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Set TELEGRAM_BOT_TOKEN for the telegram profile");
        }
        TelegramBotClient client = new TelegramBotClient(token, mapper);
        TelegramScreens screens = new TelegramScreens(mapper);
        long offset = 0;
        System.out.println("Telegram long poll started");
        while (!Thread.currentThread().isInterrupted()) {
            JsonNode root = client.getUpdates(offset);
            for (JsonNode update : root.path("result")) {
                offset = Math.max(offset, update.path("update_id").asLong() + 1);
                handle(client, screens, update);
            }
        }
    }

    private void handle(TelegramBotClient client, TelegramScreens screens, JsonNode update)
            throws IOException, InterruptedException {
        if (update.has("callback_query")) {
            JsonNode query = update.get("callback_query");
            long chatId = query.path("message").path("chat").path("id").asLong();
            String callbackId = query.path("id").asString();
            dispatch(client, screens, chatId, callbackId, InputEvents.fromToken(
                    binding, instanceId(chatId), query.path("data").asString()));
            return;
        }
        if (!update.has("message")) {
            return;
        }
        JsonNode message = update.get("message");
        long chatId = message.path("chat").path("id").asLong();
        String text = message.path("text").asString("");
        if (text.startsWith("/start")) {
            dispatch(client, screens, chatId, null, new InputEvent.CallbackInput(new CancelAction()));
            return;
        }
        if (text.isBlank()) {
            return;
        }
        dispatch(client, screens, chatId, null, InputEvents.text(text, message.path("message_id").asLong()));
    }

    private void dispatch(
            TelegramBotClient client,
            TelegramScreens screens,
            long chatId,
            String callbackId,
            InputEvent event
    ) throws IOException, InterruptedException {
        String instanceId = instanceId(chatId);
        EngineResult result = engines.forInstance(instanceId).dispatch(event);
        String[] callbackText = {null};
        HostEffects.apply(result, new TelegramHostEffectSink(text -> callbackText[0] = text));
        if (callbackId != null) {
            client.answerCallback(callbackId, callbackText[0]);
        }
        if (!(result instanceof EngineResult.Render render)) {
            liveMessages.remove(chatId);
            binding.unbind(instanceId);
            engines.release(instanceId);
            return;
        }
        ScreenView view = ScreenView.compose(render.model(), null);
        var painted = screens.paint(view, binding.bind(instanceId, view.keyboard()));
        var payload = client.messagePayload(painted.text(), painted.entities(), painted.keyboard());
        Long current = liveMessages.get(chatId);
        if (current != null && client.editMessage(chatId, current, payload)) {
            return;
        }
        liveMessages.put(chatId, client.sendMessage(chatId, payload));
    }

    private static String instanceId(long chatId) {
        return "tg:" + chatId;
    }
}
