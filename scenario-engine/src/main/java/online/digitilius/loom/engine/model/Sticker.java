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

import java.time.Duration;
import java.util.Objects;

/**
 * Below-screen sticker overlay. Sibling of {@link Toast}, not nested.
 * Exactly one of {@code poolKey} or {@code source} must be set.
 *
 * <p>A sticker is always shown once. Unlike {@link Toast} it has no {@code persist} flag: it is
 * delivered as a {@link online.digitilius.loom.engine.engine.HostEffect.ShowSticker} effect
 * for one frame and dropped afterwards, and re-emitting the effect on every later render of the
 * same step would stack overlays that the engine has no way to clear. A message that must survive
 * the frame belongs in the step body or in a persistent toast.</p>
 *
 * <p>{@code ttl} is metadata for the host: the engine schedules nothing.</p>
 */
public record Sticker(
        String poolKey,
        StickerSource source,
        Duration ttl
) {

    public static final Duration DEFAULT_TTL = Duration.ofSeconds(8);

    public Sticker {
        boolean hasPool = poolKey != null;
        boolean hasSource = source != null;
        if (hasPool == hasSource) {
            throw new IllegalArgumentException("Sticker requires exactly one of poolKey or source");
        }
        if (hasPool && poolKey.isBlank()) {
            throw new IllegalArgumentException("poolKey must not be blank");
        }
        if (ttl == null) {
            ttl = DEFAULT_TTL;
        }
    }

    public static Sticker pool(String poolKey) {
        return new Sticker(Objects.requireNonNull(poolKey, "poolKey"), null, DEFAULT_TTL);
    }

    public static Sticker emoji(String value) {
        return new Sticker(null, new StickerSource.Emoji(value), DEFAULT_TTL);
    }

    public static Sticker file(String path) {
        return new Sticker(null, new StickerSource.File(path), DEFAULT_TTL);
    }

    public Sticker ttl(Duration ttl) {
        return new Sticker(poolKey, source, ttl);
    }
}
