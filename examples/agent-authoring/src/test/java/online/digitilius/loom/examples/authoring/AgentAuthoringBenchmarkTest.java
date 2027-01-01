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

package online.digitilius.loom.examples.authoring;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgentAuthoringBenchmarkTest {

    private static final Path ROOT = Path.of(System.getProperty("user.dir"));

    @Test
    void goldenDocumentsValidateClean() throws IOException {
        List<String> failures = AgentAuthoringHarnessMain.runGolden(ROOT.resolve("golden"));
        assertThat(failures).isEmpty();
    }

    @Test
    void recordedAttemptsMatchExpectations() throws IOException {
        List<String> failures = AgentAuthoringHarnessMain.runRecorded(ROOT.resolve("recorded"));
        assertThat(failures).isEmpty();
    }
}