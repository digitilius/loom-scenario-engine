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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Walks a directory of YAML documents for the scenario and fragment directory loaders.
 */
final class YamlDirectoryScanner {

    private YamlDirectoryScanner() {
    }

    static boolean isYamlFile(String fileName) {
        return fileName.endsWith(".yaml") || fileName.endsWith(".yml");
    }

    /**
     * Reads every accepted file of {@code directory} in file-name order, which is what makes a
     * directory of documents load in the same sequence on every machine.
     *
     * @param failurePrefix text placed before the file path when reading that file fails
     */
    static void readEach(
            Path directory,
            Predicate<String> nameFilter,
            String failurePrefix,
            FileReader reader
    ) throws IOException {
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(path -> {
                        // getFileName() is null for a root path; Files.list never yields one, but
                        // the filter must not depend on that to avoid dereferencing null.
                        Path fileName = path.getFileName();
                        return fileName != null && nameFilter.test(fileName.toString());
                    })
                    .sorted()
                    .forEach(path -> read(path, failurePrefix, reader));
        }
    }

    private static void read(Path path, String failurePrefix, FileReader reader) {
        try {
            reader.read(path);
        } catch (IOException ex) {
            throw ScenarioParseException.of(
                    DiagnosticCode.YAML_SYNTAX,
                    path.toString(),
                    failurePrefix + path + ": " + ex.getMessage(),
                    ex);
        }
    }

    interface FileReader {
        void read(Path path) throws IOException;
    }
}
