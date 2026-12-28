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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

final class ContextClasspathAssets implements ClasspathAssets {

    static final ContextClasspathAssets INSTANCE = new ContextClasspathAssets();

    private ContextClasspathAssets() {
    }

    @Override
    public Optional<String> readUtf8(String classpath) {
        return readBytes(classpath).map(bytes -> new String(bytes, StandardCharsets.UTF_8));
    }

    @Override
    public Optional<byte[]> readBytes(String classpath) {
        if (classpath == null || classpath.isBlank()) {
            return Optional.empty();
        }
        String path = classpath.startsWith("/") ? classpath.substring(1) : classpath;
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = ContextClasspathAssets.class.getClassLoader();
        }
        try (InputStream in = classLoader.getResourceAsStream(path)) {
            if (in == null) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException ex) {
            return Optional.empty();
        }
    }
}
