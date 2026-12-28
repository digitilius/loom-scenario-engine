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

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

final class MapClasspathAssets implements ClasspathAssets {

    private final Map<String, byte[]> files = new HashMap<>();

    MapClasspathAssets putUtf8(String classpath, String content) {
        files.put(classpath, content.getBytes(StandardCharsets.UTF_8));
        return this;
    }

    MapClasspathAssets putBytes(String classpath, byte[] content) {
        files.put(classpath, content);
        return this;
    }

    @Override
    public Optional<String> readUtf8(String classpath) {
        return readBytes(classpath).map(bytes -> new String(bytes, StandardCharsets.UTF_8));
    }

    @Override
    public Optional<byte[]> readBytes(String classpath) {
        return Optional.ofNullable(files.get(classpath));
    }
}
