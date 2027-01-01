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

/**
 * Public stable API. Diagnostic codes for DSL 2.2 load and validation failures.
 *
 * <p>The constant name is the wire {@code code}. Codes are not localized. One code names one
 * class of violation; the document node sits in {@code pointer} and the detail in {@code message}.
 * {@code BIND_INVOKE_UNDECLARED} is a warning from L3 catalog checks when {@code invoke} names
 * a handler the catalog does not list. Document validation and bootstrap do not emit it.
 */
public enum DiagnosticCode {

    /** SnakeYAML could not parse the document. */
    YAML_SYNTAX("Fix the YAML syntax and load the document again."),

    /** A mapping repeats a key. */
    YAML_DUPLICATE_KEY("Remove the repeated key so each mapping key appears once."),

    /** The document exceeds the 2 MiB, alias, or nesting limit. */
    YAML_LIMIT("Reduce document size, aliases, or nesting to the loader limits."),

    /** The root is missing, empty, or not a mapping. */
    YAML_ROOT("Provide a YAML mapping as the document root."),

    /** A closed mapping contains a key the DSL does not define. */
    YAML_UNKNOWN_FIELD("Remove the unknown field and use only keys defined by DSL 2.2."),

    /** A value has the wrong YAML type, is blank, or has a bad duration, format, or date. */
    YAML_TYPE("Use the YAML type and format required by the DSL for this key."),

    /** A required key is missing. */
    YAML_REQUIRED("Add the required key."),

    /** A node does not match the one allowed shape, such as a single entry key or text xor textKey. */
    YAML_SHAPE("Use exactly one allowed shape for this node."),

    /** The document reads {@code error.message}. */
    YAML_FORBIDDEN_READ("Do not read error.message. Show the failure with a toast."),

    /** {@code start} does not name a key of {@code steps}. */
    REF_START("Set start to a step id that exists in steps."),

    /** {@code next} or {@code goto} names a step that is not in this scenario. */
    REF_STEP("Point next or goto at a step id that exists in this scenario."),

    /** {@code call}, a {@code scenario} action, or {@code details} names an unregistered scenario. */
    REF_SCENARIO("Use a registered scenario id, or correct the id."),

    /** A fragment name, params, arguments, nested fragment, or required section is wrong. */
    REF_FRAGMENT("Use a known fragment name with the declared params, arguments, and section."),

    /** Two rows share an id. */
    ROW_ID_DUPLICATE("Give each row a unique id."),

    /** Row placement, alone-in-row, toast/poll limits, or a forbidden combination of row keys. */
    ROW_SHAPE("Fix row placement, alone-in-row items, or toast and poll limits."),

    /** Controller id does not match the scenario id, or two generic controllers are registered. */
    BIND_CONTROLLER("Bind one controller whose id matches the scenario id."),

    /** {@code load} has no method, or {@code @ScenarioLoad} has a bad signature. */
    BIND_LOAD("Declare a matching @ScenarioLoad method for this load name."),

    /** {@code commit} has no action, a bad signature, or {@code invoke} names a value-parameter handler. */
    BIND_COMMIT("Declare a matching commit or action handler with the required signature."),

    /** A choice provider, enum, or options source is invalid. */
    BIND_SOURCE("Fix the choice provider, enum, or options source."),

    /** {@code @OnStepEnter} or {@code @OnStepExit} names a step that is not in the scenario. */
    BIND_STEP_HANDLER("Point the step handler at a step id that exists in this scenario."),

    /** {@code ContextKey} declarations conflict. */
    BIND_CONTEXT_KEY("Declare each context key once with a consistent type and scope."),

    /**
     * {@code invoke} names a handler the binding catalog does not list. L3 reports this as a
     * warning; bootstrap does not fail the host for an undeclared invoke.
     */
    BIND_INVOKE_UNDECLARED("Declare a handler for this invoke name.");

    private final String hint;

    DiagnosticCode(String hint) {
        this.hint = hint;
    }

    /**
     * Default English hint for this code: what the author should do. Hints stay inside DSL 2.2.
     */
    public String hint() {
        return hint;
    }
}
