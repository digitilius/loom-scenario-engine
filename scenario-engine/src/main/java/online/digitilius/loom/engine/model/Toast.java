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

package online.digitilius.loom.engine.model;

import online.digitilius.loom.engine.model.dsl.ResolvableText;

import java.time.Duration;
import java.util.Objects;

/**
 * Ephemeral UI feedback after an action/input. Not a scenario step.
 * {@code channel == null} means the host default. Engine does not schedule TTL timers.
 */
public record Toast(
        Type type,
        ResolvableText message,
        Channel channel,
        Duration ttl,
        boolean persist
) {

    public static final Duration DEFAULT_TTL = Duration.ofSeconds(3);

    public enum Type {
        INFO, SUCCESS, WARNING, ERROR
    }

    public enum Channel {
        INLINE, CALLBACK, BUBBLE
    }

    public Toast {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(message, "message");
        if (persist) {
            ttl = null;
        } else if (ttl == null && channel != Channel.CALLBACK) {
            ttl = DEFAULT_TTL;
        }
        if (channel == Channel.CALLBACK) {
            ttl = null;
        }
    }

    public static Toast info(ResolvableText message) {
        return new Toast(Type.INFO, message, null, DEFAULT_TTL, false);
    }

    public static Toast info(String messageKey) {
        return info(ResolvableText.key(messageKey));
    }

    public static Toast success(ResolvableText message) {
        return new Toast(Type.SUCCESS, message, null, DEFAULT_TTL, false);
    }

    public static Toast success(String messageKey) {
        return success(ResolvableText.key(messageKey));
    }

    public static Toast warning(ResolvableText message) {
        return new Toast(Type.WARNING, message, null, DEFAULT_TTL, false);
    }

    public static Toast warning(String messageKey) {
        return warning(ResolvableText.key(messageKey));
    }

    public static Toast error(ResolvableText message) {
        return new Toast(Type.ERROR, message, null, DEFAULT_TTL, false);
    }

    public static Toast error(String messageKey) {
        return error(ResolvableText.key(messageKey));
    }

    public Toast inline() {
        return new Toast(type, message, Channel.INLINE, ttl, persist);
    }

    public Toast bubble() {
        return new Toast(type, message, Channel.BUBBLE, ttl, persist);
    }

    public Toast callback() {
        return new Toast(type, message, Channel.CALLBACK, null, false);
    }

    public Toast ttl(Duration ttl) {
        return new Toast(type, message, channel, ttl, false);
    }

    public Toast persistent() {
        return new Toast(type, message, channel, null, true);
    }

    public Toast withMessage(ResolvableText message) {
        return new Toast(type, message, channel, ttl, persist);
    }

    public boolean isInlineRenderable() {
        return channel == null || channel == Channel.INLINE;
    }
}
