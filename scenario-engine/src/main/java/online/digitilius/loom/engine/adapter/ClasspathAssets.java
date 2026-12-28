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

import java.util.Optional;

/**
 * Loads optional classpath resources for markdown bodies and step images.
 * Missing or unreadable paths yield {@link Optional#empty()}; adapters skip them.
 */
public interface ClasspathAssets {

    Optional<String> readUtf8(String classpath);

    Optional<byte[]> readBytes(String classpath);

    static ClasspathAssets contextClassLoader() {
        return ContextClasspathAssets.INSTANCE;
    }
}
