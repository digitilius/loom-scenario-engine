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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * The scanner filters on the file name, which {@link Path#getFileName()} reports as {@code null}
 * for a root path, so the filter must survive a path without a name component.
 */
class YamlDirectoryScannerTest {

    @TempDir
    Path directory;

    @Test
    void readsAcceptedFilesInNameOrder() throws IOException {
        Files.writeString(directory.resolve("second.yaml"), "b: 2");
        Files.writeString(directory.resolve("first.yaml"), "a: 1");
        Files.writeString(directory.resolve("notes.txt"), "ignored");

        List<String> read = new ArrayList<>();
        YamlDirectoryScanner.readEach(
                directory,
                YamlDirectoryScanner::isYamlFile,
                "Failed to read ",
                path -> read.add(path.getFileName().toString()));

        assertEquals(List.of("first.yaml", "second.yaml"), read);
    }

    @Test
    void filterNeverSeesAPathWithoutAName() throws IOException {
        Files.writeString(directory.resolve("only.yml"), "a: 1");

        List<String> offered = new ArrayList<>();
        YamlDirectoryScanner.readEach(
                directory,
                name -> {
                    offered.add(name);
                    return false;
                },
                "Failed to read ",
                path -> {
                    throw new AssertionError("no file should be accepted");
                });

        assertEquals(List.of("only.yml"), offered);
    }

    @Test
    void wrapsAReadFailureWithTheFilePath() throws IOException {
        Path file = directory.resolve("broken.yaml");
        Files.writeString(file, "a: 1");

        ScenarioParseException ex = assertThrows(ScenarioParseException.class, () ->
                YamlDirectoryScanner.readEach(
                        directory,
                        YamlDirectoryScanner::isYamlFile,
                        "Failed to read scenario ",
                        path -> {
                            throw new IOException("disk gone");
                        }));

        assertEquals("Failed to read scenario " + file + ": disk gone", ex.getMessage());
    }
}
