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

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Builds the {@link Yaml} instances used for scenario and fragment documents.
 *
 * <p>The limits are pinned here instead of relying on snakeyaml defaults so that an upgrade of the
 * library cannot silently relax them.
 */
final class ScenarioYamlFactory {

    /**
     * 2 MiB of source text. The largest hand-written scenario in practice is a few tens of
     * kilobytes, so this only bounds pathological input.
     */
    private static final int CODE_POINT_LIMIT = 2 * 1024 * 1024;

    /**
     * The DSL never asks for anchors, and a few of them in a shared fragment file are still
     * legitimate. This keeps alias expansion far below a billion-laughs blow-up.
     */
    private static final int MAX_ALIASES_FOR_COLLECTIONS = 50;

    /**
     * The deepest legitimate chain is roughly
     * {@code steps -> step -> input -> pagination -> label -> args -> arg}, about ten levels;
     * 50 leaves room for fragment-heavy documents while still bounding recursive parsing.
     */
    private static final int NESTING_DEPTH_LIMIT = 50;

    private ScenarioYamlFactory() {
    }

    static Yaml newYaml() {
        LoaderOptions options = new LoaderOptions();
        // Duplicate keys are the worst silent failure of this DSL: two steps sharing an id would
        // collapse into the last one and the lost step would simply never render.
        options.setAllowDuplicateKeys(false);
        options.setCodePointLimit(CODE_POINT_LIMIT);
        options.setMaxAliasesForCollections(MAX_ALIASES_FOR_COLLECTIONS);
        options.setNestingDepthLimit(NESTING_DEPTH_LIMIT);
        return new Yaml(options);
    }

    /**
     * Wraps a snakeyaml failure so that callers of the loaders only ever see
     * {@link ScenarioParseException} and always learn which document failed.
     */
    static ScenarioParseException invalidYaml(String source, YAMLException cause) {
        String message = source + " is not valid YAML: " + cause.getMessage();
        return ScenarioParseException.of(classifyYamlFailure(cause), source, message, cause);
    }

    static DiagnosticCode classifyYamlFailure(YAMLException cause) {
        String detail = cause.getMessage() == null ? "" : cause.getMessage();
        String lower = detail.toLowerCase();
        if (lower.contains("duplicate") && lower.contains("key")) {
            return DiagnosticCode.YAML_DUPLICATE_KEY;
        }
        if (lower.contains("exceeds the limit")
                || lower.contains("aliases for non-scalar")
                || lower.contains("nesting depth")) {
            return DiagnosticCode.YAML_LIMIT;
        }
        return DiagnosticCode.YAML_SYNTAX;
    }
}
