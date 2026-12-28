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

package online.digitilius.loom.max.effect;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import online.digitilius.loom.engine.adapter.ClasspathAssets;
import online.digitilius.loom.engine.adapter.HostEffectSink;
import online.digitilius.loom.engine.model.Sticker;
import online.digitilius.loom.engine.model.StickerSource;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.MaxJson;
import online.digitilius.loom.max.api.model.Attachment;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.SendMessageRequest;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.render.MaxHtmlFormatter;
import online.digitilius.loom.max.render.MaxImageCache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Max-specific {@link HostEffectSink} with callback inline quotes and timed bubble messages.
 */
public final class MaxHostEffectSink implements HostEffectSink {

    private static final Logger LOG = LoggerFactory.getLogger(MaxHostEffectSink.class);

    private final long chatId;
    private final DialogOutbox outbox;
    private final MaxApiClient client;
    private final MaxImageCache imageCache;
    private final ClasspathAssets assets;
    private final ScheduledExecutorService scheduler;
    private final ObjectMapper mapper;
    private final List<String> inlineQuotes = new ArrayList<>();
    private final List<ScheduledFuture<?>> scheduled = new ArrayList<>();
    private String callbackId;

    public MaxHostEffectSink(
            long chatId,
            DialogOutbox outbox,
            MaxApiClient client,
            MaxImageCache imageCache,
            ClasspathAssets assets,
            ScheduledExecutorService scheduler
    ) {
        this(chatId, outbox, client, imageCache, assets, scheduler, MaxJson.createMapper());
    }

    MaxHostEffectSink(
            long chatId,
            DialogOutbox outbox,
            MaxApiClient client,
            MaxImageCache imageCache,
            ClasspathAssets assets,
            ScheduledExecutorService scheduler,
            ObjectMapper mapper
    ) {
        this.chatId = chatId;
        this.outbox = Objects.requireNonNull(outbox, "outbox");
        this.client = Objects.requireNonNull(client, "client");
        this.imageCache = Objects.requireNonNull(imageCache, "imageCache");
        this.assets = assets == null ? ClasspathAssets.contextClassLoader() : assets;
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
    }

    public void setCallbackId(String callbackId) {
        this.callbackId = callbackId;
    }

    @Override
    public void dismissInbound(Object ref) {
        // Max bots cannot delete user messages in dialogs.
    }

    @Override
    public void callbackToast(String text) {
        if (text != null && !text.isBlank()) {
            inlineQuotes.add(text);
        }
    }

    @Override
    public void bubbleToast(String text, Duration ttl) {
        if (text == null || text.isBlank()) {
            return;
        }
        Duration lifetime = ttl == null ? Duration.ofSeconds(3) : ttl;
        outbox.enqueue(chatId, () -> {
            NewMessageBody body = new NewMessageBody(MaxHtmlFormatter.escapeHtml(text), List.of(), "html", false, null);
            var message = client.sendMessage(new SendMessageRequest(chatId, null, body));
            String mid = message.body() == null ? null : message.body().mid();
            if (mid != null) {
                ScheduledFuture<?> future = scheduler.schedule(
                        () -> outbox.enqueue(chatId, () -> {
                            try {
                                client.deleteMessage(mid);
                            } catch (Exception ex) {
                                LOG.debug("Bubble TTL delete failed for {}: {}", mid, ex.toString());
                            }
                            return null;
                        }),
                        lifetime.toMillis(),
                        TimeUnit.MILLISECONDS);
                synchronized (scheduled) {
                    scheduled.add(future);
                }
            }
            return null;
        });
    }

    @Override
    public void showSticker(Sticker sticker) {
        if (sticker == null) {
            return;
        }
        if (sticker.source() instanceof StickerSource.Emoji emoji) {
            bubbleToast(emoji.value(), sticker.ttl());
            return;
        }
        if (sticker.source() instanceof StickerSource.File file) {
            assets.readBytes(file.path()).ifPresentOrElse(bytes -> outbox.enqueue(chatId, () -> {
                try {
                    String token = imageCache.tokenFor(bytes, fileName(file.path()), guessContentType(file.path()));
                    ObjectNode payload = mapper.createObjectNode();
                    payload.put("token", token);
                    NewMessageBody body = new NewMessageBody(
                            "·",
                            List.of(new Attachment("image", payload)),
                            "html",
                            false,
                            null);
                    sendTimedDelete(client.sendMessage(new SendMessageRequest(chatId, null, body)), sticker.ttl());
                } catch (Exception ex) {
                    LOG.warn("Sticker file upload failed: {}", ex.toString());
                }
                return null;
            }), () -> LOG.warn("Sticker classpath resource missing: {}", file.path()));
        }
    }

    private void sendTimedDelete(online.digitilius.loom.max.api.model.Message message, Duration ttl)
            throws Exception {
        String mid = message.body() == null ? null : message.body().mid();
        if (mid == null) {
            return;
        }
        Duration lifetime = ttl == null ? Sticker.DEFAULT_TTL : ttl;
        ScheduledFuture<?> future = scheduler.schedule(
                () -> outbox.enqueue(chatId, () -> {
                    try {
                        client.deleteMessage(mid);
                    } catch (Exception ex) {
                        LOG.debug("Sticker TTL delete failed for {}: {}", mid, ex.toString());
                    }
                    return null;
                }),
                lifetime.toMillis(),
                TimeUnit.MILLISECONDS);
        synchronized (scheduled) {
            scheduled.add(future);
        }
    }

    /**
     * Drains inline quotes accumulated for the next screen render.
     */
    public List<String> drainInlineQuotes() {
        if (inlineQuotes.isEmpty()) {
            return List.of();
        }
        List<String> copy = List.copyOf(inlineQuotes);
        inlineQuotes.clear();
        return copy;
    }

    /**
     * Sends inline quotes as a separate message when no screen render follows.
     */
    public void flushOrphanInlineQuotes() {
        List<String> quotes = drainInlineQuotes();
        if (quotes.isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (String quote : quotes) {
            if (!text.isEmpty()) {
                text.append('\n');
            }
            text.append("<blockquote>").append(MaxHtmlEscape.escape(quote)).append("</blockquote>");
        }
        outbox.enqueue(chatId, () -> {
            client.sendMessage(new SendMessageRequest(
                    chatId, null, new NewMessageBody(text.toString(), null, "html", false, null)));
            return null;
        });
    }

    /**
     * Acknowledges the active callback if one is bound.
     */
    public void acknowledgeCallback() {
        if (callbackId == null || callbackId.isBlank()) {
            return;
        }
        String id = callbackId;
        callbackId = null;
        outbox.enqueue(chatId, () -> {
            client.answerCallback(id, null);
            return null;
        });
    }

    public void cancelScheduled() {
        synchronized (scheduled) {
            for (ScheduledFuture<?> future : scheduled) {
                future.cancel(false);
            }
            scheduled.clear();
        }
    }

    private static String fileName(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String guessContentType(String path) {
        if (path.endsWith(".png")) {
            return "image/png";
        }
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (path.endsWith(".gif")) {
            return "image/gif";
        }
        if (path.endsWith(".webp")) {
            return "image/webp";
        }
        return "application/octet-stream";
    }

    /** Minimal HTML escape for orphan quote flush. */
    static final class MaxHtmlEscape {
        private MaxHtmlEscape() {
        }

        static String escape(String value) {
            StringBuilder out = new StringBuilder(value.length());
            for (int i = 0; i < value.length(); i++) {
                char ch = value.charAt(i);
                switch (ch) {
                    case '&' -> out.append("&amp;");
                    case '<' -> out.append("&lt;");
                    case '>' -> out.append("&gt;");
                    default -> out.append(ch);
                }
            }
            return out.toString();
        }
    }
}
