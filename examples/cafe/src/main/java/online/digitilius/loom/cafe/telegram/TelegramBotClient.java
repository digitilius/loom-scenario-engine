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
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;

final class TelegramBotClient {

    private final String token;
    private final ObjectMapper mapper;
    private final HttpClient http;

    TelegramBotClient(String token, ObjectMapper mapper) {
        this.token = token;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    JsonNode getUpdates(long offset) throws IOException, InterruptedException {
        String query = "timeout=50&allowed_updates=%5B%22message%22%2C%22callback_query%22%5D";
        if (offset > 0) {
            query = query + "&offset=" + offset;
        }
        return post("getUpdates?" + query, mapper.createObjectNode());
    }

    long sendMessage(long chatId, ObjectNode payload) throws IOException, InterruptedException {
        payload.put("chat_id", chatId);
        JsonNode result = post("sendMessage", payload);
        return result.path("result").path("message_id").asLong();
    }

    boolean editMessage(long chatId, long messageId, ObjectNode payload) throws IOException, InterruptedException {
        payload.put("chat_id", chatId);
        payload.put("message_id", messageId);
        try {
            post("editMessageText", payload);
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    void answerCallback(String callbackId, String text) throws IOException, InterruptedException {
        ObjectNode body = mapper.createObjectNode();
        body.put("callback_query_id", callbackId);
        if (text != null && !text.isBlank()) {
            body.put("text", text.length() > 200 ? text.substring(0, 200) : text);
        }
        post("answerCallbackQuery", body);
    }

    ObjectNode messagePayload(String text, List<ObjectNode> entities, ArrayNode keyboard) {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("text", text == null || text.isBlank() ? "·" : text);
        if (entities != null && !entities.isEmpty()) {
            ArrayNode list = payload.putArray("entities");
            entities.forEach(list::add);
        }
        if (keyboard != null) {
            ObjectNode markup = payload.putObject("reply_markup");
            markup.set("inline_keyboard", keyboard);
        }
        return payload;
    }

    private JsonNode post(String method, ObjectNode body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.telegram.org/bot" + token + "/" + method))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode root = mapper.readTree(response.body());
        if (!root.path("ok").asBoolean(false)) {
            throw new IOException(method + " failed: " + root.path("description").asString());
        }
        return root;
    }
}
