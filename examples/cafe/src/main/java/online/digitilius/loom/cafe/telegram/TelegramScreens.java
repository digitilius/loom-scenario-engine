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

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import online.digitilius.loom.engine.adapter.BodySegment;
import online.digitilius.loom.engine.adapter.BoundButton;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.model.text.TextEntity;
import online.digitilius.loom.engine.model.text.TextStyle;

import java.util.ArrayList;
import java.util.List;

final class TelegramScreens {

    private final ObjectMapper mapper;

    TelegramScreens(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    Painted paint(ScreenView view, List<List<BoundButton>> keyboard) {
        StringBuilder text = new StringBuilder();
        List<ObjectNode> entities = new ArrayList<>();
        appendSegments(text, entities, view.body());
        if (view.promptMessage() != null && !view.promptMessage().isBlank()) {
            appendLine(text, view.promptMessage());
        }
        if (view.emptyMessage() != null && !view.emptyMessage().isBlank()) {
            appendLine(text, view.emptyMessage());
        }
        return new Painted(text.toString(), entities, inlineKeyboard(keyboard));
    }

    private void appendSegments(StringBuilder text, List<ObjectNode> entities, List<BodySegment> body) {
        for (BodySegment segment : body) {
            switch (segment) {
                case BodySegment.Plain plain -> appendLine(text, plain.text());
                case BodySegment.Rich rich -> appendStyled(text, entities, rich.text(), rich.entities(), null);
                case BodySegment.Markdown markdown -> appendLine(text, markdown.source());
                case BodySegment.Quote quote -> appendStyled(text, entities, quote.text(), quote.entities(), "blockquote");
                case BodySegment.Pre pre -> appendStyled(text, entities, pre.text(), List.of(), "pre");
            }
        }
    }

    private void appendStyled(
            StringBuilder text,
            List<ObjectNode> entities,
            String chunk,
            List<TextEntity> source,
            String wrapType
    ) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        if (!text.isEmpty()) {
            text.append('\n');
        }
        int offset = text.length();
        text.append(chunk);
        if (wrapType != null) {
            entities.add(entity(wrapType, offset, chunk.length(), null));
        }
        if (source != null) {
            for (TextEntity entity : source) {
                entities.add(entity(telegramType(entity.style()), offset + entity.offset(), entity.length(), entity.url()));
            }
        }
    }

    private static void appendLine(StringBuilder text, String chunk) {
        if (chunk == null || chunk.isEmpty()) {
            return;
        }
        if (!text.isEmpty()) {
            text.append('\n');
        }
        text.append(chunk);
    }

    private ArrayNode inlineKeyboard(List<List<BoundButton>> keyboard) {
        ArrayNode rows = mapper.createArrayNode();
        if (keyboard == null) {
            return rows;
        }
        for (List<BoundButton> row : keyboard) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            ArrayNode buttons = mapper.createArrayNode();
            for (BoundButton button : row) {
                ObjectNode node = mapper.createObjectNode();
                node.put("text", button.enabled() ? button.label() : "· " + button.label());
                node.put("callback_data", button.token());
                buttons.add(node);
            }
            rows.add(buttons);
        }
        return rows;
    }

    private ObjectNode entity(String type, int offset, int length, String url) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", type);
        node.put("offset", offset);
        node.put("length", length);
        if (url != null) {
            node.put("url", url);
        }
        return node;
    }

    private static String telegramType(TextStyle style) {
        return switch (style) {
            case BOLD -> "bold";
            case ITALIC -> "italic";
            case UNDERLINE -> "underline";
            case STRIKETHROUGH -> "strikethrough";
            case SPOILER -> "spoiler";
            case CODE -> "code";
            case LINK -> "text_link";
        };
    }

    record Painted(String text, List<ObjectNode> entities, ArrayNode keyboard) {
    }
}
