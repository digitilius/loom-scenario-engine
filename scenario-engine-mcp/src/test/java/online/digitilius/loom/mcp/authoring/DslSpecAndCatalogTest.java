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

package online.digitilius.loom.mcp.authoring;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DslSpecAndCatalogTest {

    @Test
    void packagedSpecSchemaAndSkillAreOnTheClasspath() {
        assertThat(ClasspathDocs.spec()).contains("DSL version | 2.2");
        assertThat(ClasspathDocs.schema()).contains("scenario-dsl-2.2.schema.json");
        assertThat(ClasspathDocs.skill()).contains("Loom Scenario DSL 2.2");
    }

    @Test
    void specSectionAndTableOfContents() {
        String spec = ClasspathDocs.spec();
        assertThat(DslSpecSections.tableOfContents(spec)).contains("2. Lexical rules");
        assertThat(DslSpecSections.section(spec, "2")).contains("Lexical rules");
        assertThat(DslSpecSections.section(spec, "2.4")).contains("closed");
    }

    @Test
    void diagnosticCatalogContainsRefStartAndBindLoad() {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> codes = (List<Map<String, Object>>) DiagnosticCatalog.catalog(null).get("codes");
        assertThat(codes).extracting(row -> row.get("code")).contains("REF_START", "BIND_LOAD");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> bind = (List<Map<String, Object>>) DiagnosticCatalog.catalog("BIND_").get("codes");
        assertThat(bind).isNotEmpty();
        assertThat(bind).allMatch(row -> row.get("code").toString().startsWith("BIND_"));
    }
}
