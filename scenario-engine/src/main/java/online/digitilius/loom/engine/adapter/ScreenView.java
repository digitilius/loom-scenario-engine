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

package online.digitilius.loom.engine.adapter;

import online.digitilius.loom.engine.engine.InputEvent;
import online.digitilius.loom.engine.engine.ScenarioEngine;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.model.InputRender;
import online.digitilius.loom.engine.model.InteractionMode;
import online.digitilius.loom.engine.model.PollRender;
import online.digitilius.loom.engine.model.RenderModel;
import online.digitilius.loom.engine.model.RenderTextBlock;
import online.digitilius.loom.engine.model.text.TextStyle;
import online.digitilius.loom.engine.render.ScenarioRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Platform-neutral screen assembled from {@link RenderModel} for channel adapters.
 * <p>
 * Recommended push loop: map a platform event to {@link InputEvent}, call
 * {@link ScenarioEngine#dispatch}, apply {@link HostEffects}, then {@link #compose}
 * and {@link ControlBinding#bind} before painting. Bot and webhook adapters should use
 * {@code dispatch}, not {@link ScenarioRenderer}. Resume ({@code promptResume}) is not
 * part of this kit.
 */
public record ScreenView(
        List<BodySegment> body,
        String promptMessage,
        List<TextStyle> promptFormat,
        String emptyMessage,
        List<TextStyle> emptyFormat,
        Optional<byte[]> image,
        PollRender poll,
        ScreenKeyboard keyboard,
        InteractionMode mode,
        Object initialValue
) {

    public ScreenView {
        body = body == null ? List.of() : List.copyOf(body);
        promptFormat = promptFormat == null ? List.of() : List.copyOf(promptFormat);
        emptyFormat = emptyFormat == null ? List.of() : List.copyOf(emptyFormat);
        image = image == null ? Optional.empty() : image;
        keyboard = keyboard == null ? new ScreenKeyboard(List.of()) : keyboard;
    }

    public static ScreenView compose(RenderModel model, ScenarioRenderContext renderContext) {
        return compose(model, renderContext, ClasspathAssets.contextClassLoader());
    }

    public static ScreenView compose(
            RenderModel model,
            ScenarioRenderContext renderContext,
            ClasspathAssets assets
    ) {
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(assets, "assets");
        List<BodySegment> body = new ArrayList<>();
        List<RenderTextBlock> blocks = model.textBlocks();
        if (blocks != null) {
            for (RenderTextBlock block : blocks) {
                if (block instanceof RenderTextBlock.Plain plain) {
                    body.add(new BodySegment.Plain(plain.text()));
                } else if (block instanceof RenderTextBlock.Rich rich) {
                    body.add(new BodySegment.Rich(rich.text(), rich.entities()));
                } else if (block instanceof RenderTextBlock.Markdown markdown) {
                    assets.readUtf8(markdown.classpath())
                            .ifPresent(source -> body.add(new BodySegment.Markdown(source)));
                } else if (block instanceof RenderTextBlock.Quote quote) {
                    body.add(new BodySegment.Quote(quote.text(), quote.entities()));
                } else if (block instanceof RenderTextBlock.Pre pre) {
                    body.add(new BodySegment.Pre(pre.text(), pre.language()));
                }
            }
        }
        InputRender input = model.input();
        Optional<byte[]> image = Optional.empty();
        String imageClasspath = model.imageClasspath();
        if (imageClasspath != null && !imageClasspath.isBlank()) {
            image = assets.readBytes(imageClasspath);
        }
        return new ScreenView(
                body,
                input == null ? null : input.promptMessage(),
                input == null ? List.of() : input.promptFormat(),
                input == null ? null : input.emptyMessage(),
                input == null ? List.of() : input.emptyFormat(),
                image,
                model.poll(),
                ScreenKeyboard.from(model, renderContext),
                model.interactionMode(),
                input == null ? null : input.initialValue());
    }

    /**
     * Body segments joined by {@code \n}. Prompt, empty-state, and fields are not appended;
     * adapters place {@link #promptMessage()} / {@link #emptyMessage()} themselves.
     */
    public String joinedPlain() {
        StringBuilder text = new StringBuilder();
        for (BodySegment segment : body) {
            String chunk = switch (segment) {
                case BodySegment.Plain plain -> plain.text();
                case BodySegment.Rich rich -> rich.text();
                case BodySegment.Markdown markdown -> markdown.source();
                case BodySegment.Quote quote -> quote.text();
                case BodySegment.Pre pre -> pre.text();
            };
            if (chunk == null || chunk.isEmpty()) {
                continue;
            }
            if (!text.isEmpty()) {
                text.append('\n');
            }
            text.append(chunk);
        }
        return text.toString();
    }
}
