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

package online.digitilius.loom.engine.parse;

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.fragment.FragmentRegistry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Loads every fragment YAML file of a directory into a {@link FragmentRegistry}.
 *
 * <p>Bootstrap discovers fragments on the classpath, so this is a development and test convenience
 * rather than a host entry point.</p>
 */
@InternalApi
public final class FragmentDirectoryLoader {

    private final FragmentYamlLoader loader = new FragmentYamlLoader();

    public void loadInto(FragmentRegistry registry, Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw ScenarioParseException.of(DiagnosticCode.REF_FRAGMENT, "", "Fragments directory not found: " + directory);
        }
        YamlDirectoryScanner.readEach(
                directory,
                YamlDirectoryScanner::isYamlFile,
                "Failed to load fragment file ",
                path -> loader.loadInto(registry, path));
    }

    /**
     * Loads fragments from {@code directory} when it exists; otherwise leaves the registry unchanged.
     */
    public void loadIntoIfPresent(FragmentRegistry registry, Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return;
        }
        loadInto(registry, directory);
    }
}
