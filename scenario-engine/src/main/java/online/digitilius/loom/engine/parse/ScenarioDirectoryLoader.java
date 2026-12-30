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
 * Loads every {@code scenario-*.yaml} of a directory into a {@link ScenarioRegistry}.
 *
 * <p>Bootstrap loads scenarios from the descriptors attached to controllers, so this is a
 * development and test convenience rather than a host entry point.</p>
 */
@InternalApi
public final class ScenarioDirectoryLoader {

    private static final String SCENARIO_FILE_PREFIX = "scenario-";

    private final FragmentDirectoryLoader fragmentDirectoryLoader = new FragmentDirectoryLoader();

    public void loadInto(ScenarioRegistry registry, Path directory) throws IOException {
        loadInto(registry, directory, directory.resolve("fragments"));
    }

    public void loadInto(ScenarioRegistry registry, Path directory, Path fragmentsDirectory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw ScenarioParseException.of(DiagnosticCode.YAML_SYNTAX, "", "Scenarios directory not found: " + directory);
        }
        FragmentRegistry fragmentRegistry = new FragmentRegistry();
        fragmentDirectoryLoader.loadIntoIfPresent(fragmentRegistry, fragmentsDirectory);
        fragmentRegistry.freeze();
        ScenarioYamlLoader loader = new ScenarioYamlLoader(fragmentRegistry);
        YamlDirectoryScanner.readEach(
                directory,
                name -> name.startsWith(SCENARIO_FILE_PREFIX) && YamlDirectoryScanner.isYamlFile(name),
                "Failed to load scenario ",
                path -> registry.register(loader.load(path)));
        registry.requireRoot();
    }
}
