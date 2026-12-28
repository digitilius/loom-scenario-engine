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

package online.digitilius.loom.max;

import online.digitilius.loom.engine.adapter.ControlBinding;
import online.digitilius.loom.engine.adapter.EngineProvider;
import online.digitilius.loom.engine.adapter.HostEffects;
import online.digitilius.loom.engine.adapter.InputEvents;
import online.digitilius.loom.engine.adapter.ScreenView;
import online.digitilius.loom.engine.adapter.SimpleRenderContext;
import online.digitilius.loom.engine.engine.EngineResult;
import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.action.CancelAction;
import online.digitilius.loom.max.adapter.InstanceExecutor;
import online.digitilius.loom.max.api.MaxApiClient;
import online.digitilius.loom.max.api.model.Callback;
import online.digitilius.loom.max.api.model.Message;
import online.digitilius.loom.max.api.model.MessageBody;
import online.digitilius.loom.max.api.model.NewMessageBody;
import online.digitilius.loom.max.api.model.Recipient;
import online.digitilius.loom.max.api.model.Update;
import online.digitilius.loom.max.api.model.User;
import online.digitilius.loom.max.delivery.DialogOutbox;
import online.digitilius.loom.max.effect.MaxHostEffectSink;
import online.digitilius.loom.max.poll.PollMessages;
import online.digitilius.loom.max.render.MaxImageCache;
import online.digitilius.loom.max.render.MaxScreens;
import online.digitilius.loom.max.session.LiveMessageRegistry;
import online.digitilius.loom.max.session.ScreenDelivery;
import online.digitilius.loom.max.transport.LongPollingReceiver;
import online.digitilius.loom.max.transport.UpdateDeduplicator;
import online.digitilius.loom.max.transport.WebhookHandler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.Consumer;

/**
 * Max messenger adapter: maps updates to the scenario engine and renders {@link ScreenView}s.
 */
public final class MaxAdapter implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(MaxAdapter.class);

    private final EngineProvider<ScenarioEngine> engines;
    private final ControlBinding binding;
    private final MaxApiClient client;
    private final DialogOutbox outbox;
    private final UpdateDeduplicator deduplicator;
    private final LiveMessageRegistry liveRegistry;
    private final MaxImageCache imageCache;
    private final MaxScreens screens;
    private final ScreenDelivery delivery;
    private final PollMessages pollMessages;
    private final InstanceExecutor instanceExecutor;
    private final ScheduledExecutorService scheduler;
    private final boolean dialogsOnly;
    private final LongPollingReceiver polling;
    private final Consumer<Update> updateConsumer = this::onUpdate;

    public MaxAdapter(Builder builder) {
        this.engines = Objects.requireNonNull(builder.engines, "engines");
        this.binding = Objects.requireNonNull(builder.binding, "binding");
        this.client = Objects.requireNonNull(builder.client, "client");
        this.outbox = Objects.requireNonNull(builder.outbox, "outbox");
        this.deduplicator = Objects.requireNonNull(builder.deduplicator, "deduplicator");
        this.liveRegistry = Objects.requireNonNull(builder.liveRegistry, "liveRegistry");
        this.imageCache = Objects.requireNonNull(builder.imageCache, "imageCache");
        this.screens = Objects.requireNonNull(builder.screens, "screens");
        this.delivery = Objects.requireNonNull(builder.delivery, "delivery");
        this.pollMessages = Objects.requireNonNull(builder.pollMessages, "pollMessages");
        this.instanceExecutor = Objects.requireNonNull(builder.instanceExecutor, "instanceExecutor");
        this.scheduler = builder.scheduler == null
                ? Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "max-effects");
                    t.setDaemon(true);
                    return t;
                })
                : builder.scheduler;
        this.dialogsOnly = builder.dialogsOnly;
        if (builder.pollingReceiver != null && builder.webhookMode) {
            throw new IllegalArgumentException("polling and webhook are mutually exclusive");
        }
        this.polling = builder.pollingReceiver;
    }

    public void start() {
        if (polling != null) {
            polling.start();
        }
    }

    public void stop() {
        if (polling != null) {
            polling.close();
        }
    }

    /**
     * Entry point for webhook integrations.
     */
    public void onUpdate(Update update) {
        if (update == null || deduplicator.seen(update)) {
            return;
        }
        Long chatId = chatId(update);
        if (chatId == null) {
            return;
        }
        String instanceId = instanceId(chatId);
        instanceExecutor.submit(instanceId, () -> handle(instanceId, chatId, update));
    }

    public Consumer<Update> updateConsumer() {
        return updateConsumer;
    }

    public WebhookHandler newWebhookHandler(String secret, Executor executor) {
        return new WebhookHandler(secret, online.digitilius.loom.max.api.MaxJson.createMapper(),
                updateConsumer, executor);
    }

    @Override
    public void close() {
        stop();
        scheduler.shutdownNow();
        instanceExecutor.close();
        outbox.close();
    }

    private void handle(String instanceId, long chatId, Update update) {
        String callbackId = null;
        boolean messageCallback = false;
        try {
            String updateType = update.updateType();
            messageCallback = "message_callback".equals(updateType);
            if ("bot_stopped".equals(updateType) || "dialog_removed".equals(updateType)
                    || "bot_removed".equals(updateType)) {
                binding.unbind(instanceId);
                engines.release(instanceId);
                liveRegistry.clear(chatId);
                pollMessages.clearInstance(instanceId);
                return;
            }
            if ("dialog_cleared".equals(updateType)) {
                liveRegistry.clear(chatId);
                return;
            }
            if (messageCallback) {
                Callback callback = update.callback();
                if (callback == null) {
                    return;
                }
                callbackId = callback.callbackId();
                String payload = callback.payload();
                if (payload != null && payload.startsWith("poll:")) {
                    pollMessages.tryHandleCallback(instanceId, chatId, payload);
                    MaxHostEffectSink sink = sink(chatId, callbackId);
                    sink.acknowledgeCallback();
                    return;
                }
                dispatch(update, instanceId, chatId, callbackId, true,
                        InputEvents.fromToken(binding, instanceId, payload));
                return;
            }
            InputEvent event = toEngineEvent(update, instanceId);
            if (event == null) {
                return;
            }
            dispatch(update, instanceId, chatId, null, false, event);
        } catch (Exception ex) {
            LOG.error("Failed to handle Max update {} for chat {}: {}", update.updateType(), chatId, ex.toString());
            if (messageCallback && callbackId != null && !callbackId.isBlank()) {
                try {
                    sink(chatId, callbackId).acknowledgeCallback();
                } catch (Exception ackEx) {
                    LOG.debug("Callback acknowledge after failure failed: {}", ackEx.toString());
                }
            }
        }
    }

    private void dispatch(
            Update update,
            String instanceId,
            long chatId,
            String callbackId,
            boolean afterCallback,
            InputEvent event
    ) throws Exception {
        ScenarioEngine engine = engines.forInstance(instanceId);
        EngineResult result = engine.dispatch(event);
        MaxHostEffectSink sink = sink(chatId, callbackId);
        HostEffects.apply(result, sink);
        if (!(result instanceof EngineResult.Render render)) {
            sink.acknowledgeCallback();
            sink.flushOrphanInlineQuotes();
            delivery.finish(chatId);
            binding.unbind(instanceId);
            engines.release(instanceId);
            pollMessages.clearInstance(instanceId);
            return;
        }
        ScenarioRenderContext renderContext = renderContext(update.userLocale());
        ScreenView view = ScreenView.compose(render.model(), renderContext);
        var boundKeyboard = binding.bind(instanceId, view.keyboard());
        String imageToken = null;
        if (view.image().isPresent()) {
            byte[] bytes = view.image().get();
            imageToken = imageCache.tokenFor(bytes, "screen.png", "image/png");
        }
        NewMessageBody body = screens.toBody(view, boundKeyboard, sink.drainInlineQuotes(), imageToken);
        if (afterCallback) {
            delivery.deliverAfterCallback(chatId, body);
        } else {
            delivery.deliverAfterText(chatId, body);
        }
        if (view.poll() != null) {
            pollMessages.sendPoll(instanceId, chatId, view.poll());
        }
        sink.acknowledgeCallback();
        sink.flushOrphanInlineQuotes();
    }

    private MaxHostEffectSink sink(long chatId, String callbackId) {
        MaxHostEffectSink sink = new MaxHostEffectSink(chatId, outbox, client, imageCache, null, scheduler);
        sink.setCallbackId(callbackId);
        return sink;
    }

    private ScenarioRenderContext renderContext(String localeTag) {
        if (localeTag == null || localeTag.isBlank()) {
            return null;
        }
        return new SimpleRenderContext(Locale.forLanguageTag(localeTag), null);
    }

    private InputEvent toEngineEvent(Update update, String instanceId) {
        if ("bot_started".equals(update.updateType())) {
            return new InputEvent.CallbackInput(new CancelAction());
        }
        if (!"message_created".equals(update.updateType())) {
            return null;
        }
        Message message = update.message();
        if (message == null) {
            return null;
        }
        if (dialogsOnly && message.recipient() != null
                && !"dialog".equalsIgnoreCase(message.recipient().chatType())) {
            return null;
        }
        User sender = message.sender();
        if (sender != null && Boolean.TRUE.equals(sender.isBot())) {
            return null;
        }
        MessageBody body = message.body();
        if (body == null) {
            return InputEvents.render();
        }
        String text = body.text();
        if (text == null || text.isBlank()) {
            return InputEvents.render();
        }
        if (text.startsWith("/start")) {
            return new InputEvent.CallbackInput(new CancelAction());
        }
        return InputEvents.text(text, body.mid());
    }

    private static Long chatId(Update update) {
        Message message = update.message();
        if (message != null && message.recipient() != null) {
            return message.recipient().chatId();
        }
        if (update.chatId() != null) {
            return update.chatId();
        }
        return null;
    }

    public static String instanceId(long chatId) {
        return "max:" + chatId;
    }

    public static final class Builder {
        private EngineProvider<ScenarioEngine> engines;
        private ControlBinding binding;
        private MaxApiClient client;
        private DialogOutbox outbox;
        private UpdateDeduplicator deduplicator;
        private LiveMessageRegistry liveRegistry;
        private MaxImageCache imageCache;
        private MaxScreens screens;
        private ScreenDelivery delivery;
        private PollMessages pollMessages;
        private InstanceExecutor instanceExecutor;
        private ScheduledExecutorService scheduler;
        private LongPollingReceiver pollingReceiver;
        private boolean webhookMode;
        private boolean dialogsOnly = true;

        public Builder engines(EngineProvider<ScenarioEngine> engines) {
            this.engines = engines;
            return this;
        }

        public Builder binding(ControlBinding binding) {
            this.binding = binding;
            return this;
        }

        public Builder client(MaxApiClient client) {
            this.client = client;
            return this;
        }

        public Builder outbox(DialogOutbox outbox) {
            this.outbox = outbox;
            return this;
        }

        public Builder deduplicator(UpdateDeduplicator deduplicator) {
            this.deduplicator = deduplicator;
            return this;
        }

        public Builder liveRegistry(LiveMessageRegistry liveRegistry) {
            this.liveRegistry = liveRegistry;
            return this;
        }

        public Builder imageCache(MaxImageCache imageCache) {
            this.imageCache = imageCache;
            return this;
        }

        public Builder screens(MaxScreens screens) {
            this.screens = screens;
            return this;
        }

        public Builder delivery(ScreenDelivery delivery) {
            this.delivery = delivery;
            return this;
        }

        public Builder pollMessages(PollMessages pollMessages) {
            this.pollMessages = pollMessages;
            return this;
        }

        public Builder instanceExecutor(InstanceExecutor instanceExecutor) {
            this.instanceExecutor = instanceExecutor;
            return this;
        }

        public Builder scheduler(ScheduledExecutorService scheduler) {
            this.scheduler = scheduler;
            return this;
        }

        public Builder pollingReceiver(LongPollingReceiver pollingReceiver) {
            this.pollingReceiver = pollingReceiver;
            this.webhookMode = false;
            return this;
        }

        public Builder webhookMode(boolean webhookMode) {
            this.webhookMode = webhookMode;
            return this;
        }

        public Builder dialogsOnly(boolean dialogsOnly) {
            this.dialogsOnly = dialogsOnly;
            return this;
        }

        public MaxAdapter build() {
            if (instanceExecutor == null) {
                instanceExecutor = new InstanceExecutor();
            }
            return new MaxAdapter(this);
        }
    }
}
