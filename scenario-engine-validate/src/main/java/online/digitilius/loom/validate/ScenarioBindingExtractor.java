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

package online.digitilius.loom.validate;

import online.digitilius.loom.engine.model.ChoiceDetailsDefinition;
import online.digitilius.loom.engine.model.ChoicePaginationDefinition;
import online.digitilius.loom.engine.model.ChoiceSourceSpec;
import online.digitilius.loom.engine.model.ScenarioCallDefinition;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.model.ScenarioInputDefinition;
import online.digitilius.loom.engine.model.ScenarioStep;
import online.digitilius.loom.engine.model.action.InvokeAction;
import online.digitilius.loom.engine.model.dsl.MarkdownSource;
import online.digitilius.loom.engine.model.dsl.PollDefinition;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.ScenarioButtonItem;
import online.digitilius.loom.engine.model.dsl.ScenarioFieldItem;
import online.digitilius.loom.engine.model.dsl.ScenarioItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMarkdownItem;
import online.digitilius.loom.engine.model.dsl.ScenarioMessageItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPollItem;
import online.digitilius.loom.engine.model.dsl.ScenarioPreItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuizItem;
import online.digitilius.loom.engine.model.dsl.ScenarioQuoteItem;
import online.digitilius.loom.engine.model.dsl.ScenarioRow;
import online.digitilius.loom.engine.model.dsl.ScenarioTextItem;
import online.digitilius.loom.engine.model.dsl.TextArg;
import online.digitilius.loom.engine.model.dsl.VisibleWhen;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Collects host binding names from a parsed {@link ScenarioDefinition} with RFC 6901 pointers.
 * The walk uses the public model after fragment expansion; it is not a second YAML parser.
 */
final class ScenarioBindingExtractor {

    private ScenarioBindingExtractor() {
    }

    static ExtractedBindings extract(ScenarioDefinition definition) {
        List<NamedPointer> loads = new ArrayList<>();
        List<NamedPointer> commits = new ArrayList<>();
        List<NamedPointer> invokes = new ArrayList<>();
        List<NamedPointer> sources = new ArrayList<>();
        List<NamedPointer> enums = new ArrayList<>();
        List<NamedPointer> contextKeys = new ArrayList<>();

        collectRows(definition.header(), "/header", invokes, contextKeys);

        for (Map.Entry<String, ScenarioStep> entry : definition.steps().entrySet()) {
            String stepId = entry.getKey();
            ScenarioStep step = entry.getValue();
            String stepPointer = "/steps/" + escape(stepId);
            if (step.load() != null) {
                loads.add(new NamedPointer(step.load().name(), stepPointer + "/load"));
            }
            collectInput(step.input(), stepPointer + "/input", commits, sources, enums, contextKeys);
            collectCall(step.call(), stepPointer + "/call", contextKeys);
            collectRows(step.body(), stepPointer + "/body", invokes, contextKeys);
            collectRows(step.actions(), stepPointer + "/actions", invokes, contextKeys);
        }
        return new ExtractedBindings(loads, commits, invokes, sources, enums, contextKeys);
    }

    private static void collectInput(
            ScenarioInputDefinition input,
            String pointer,
            List<NamedPointer> commits,
            List<NamedPointer> sources,
            List<NamedPointer> enums,
            List<NamedPointer> contextKeys
    ) {
        if (input == null) {
            return;
        }
        if (input.commit() != null && !input.commit().isBlank()) {
            commits.add(new NamedPointer(input.commit(), pointer + "/commit"));
        }
        if (input.target() != null && !input.target().isBlank()) {
            contextKeys.add(new NamedPointer(input.target(), pointer + "/target"));
        }
        collectText(input.prompt(), pointer + "/prompt", contextKeys);
        collectText(input.emptyState(), pointer + "/emptyState", contextKeys);
        ChoiceSourceSpec source = input.source();
        if (source instanceof ChoiceSourceSpec.ProviderId provider) {
            sources.add(new NamedPointer(provider.id(), pointer + "/source"));
        } else if (source instanceof ChoiceSourceSpec.EnumSource enumSource) {
            enums.add(new NamedPointer(enumSource.className(), pointer + "/source"));
        }
        ChoicePaginationDefinition pagination = input.pagination();
        if (pagination != null) {
            if (pagination.pageKey() != null && !pagination.pageKey().isBlank()) {
                contextKeys.add(new NamedPointer(pagination.pageKey(), pointer + "/pagination/page"));
            }
            if (pagination.pageSizeKey() != null && !pagination.pageSizeKey().isBlank()) {
                contextKeys.add(new NamedPointer(pagination.pageSizeKey(), pointer + "/pagination"));
            }
            collectText(pagination.first(), pointer + "/pagination/first", contextKeys);
            collectText(pagination.prev(), pointer + "/pagination/prev", contextKeys);
            collectText(pagination.next(), pointer + "/pagination/next", contextKeys);
            collectText(pagination.last(), pointer + "/pagination/last", contextKeys);
            collectText(pagination.inactiveLabel(), pointer + "/pagination", contextKeys);
        }
        ChoiceDetailsDefinition details = input.details();
        if (details != null) {
            if (details.as() != null && !details.as().isBlank()) {
                contextKeys.add(new NamedPointer(details.as(), pointer + "/details/as"));
            }
            List<String> in = details.in();
            for (int i = 0; i < in.size(); i++) {
                contextKeys.add(new NamedPointer(in.get(i), pointer + "/details/in/" + i));
            }
        }
    }

    private static void collectCall(ScenarioCallDefinition call, String pointer, List<NamedPointer> contextKeys) {
        if (call == null) {
            return;
        }
        List<String> in = call.in();
        for (int i = 0; i < in.size(); i++) {
            contextKeys.add(new NamedPointer(in.get(i), pointer + "/in/" + i));
        }
    }

    private static void collectRows(
            List<ScenarioRow> rows,
            String sectionPointer,
            List<NamedPointer> invokes,
            List<NamedPointer> contextKeys
    ) {
        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
            ScenarioRow row = rows.get(rowIndex);
            String rowPointer = sectionPointer + "/" + rowIndex;
            collectVisibleWhen(row.visibleWhen(), rowPointer + "/visibleWhen", contextKeys);
            List<ScenarioItem> items = row.items();
            for (int itemIndex = 0; itemIndex < items.size(); itemIndex++) {
                collectItem(items.get(itemIndex), rowPointer + "/row/" + itemIndex, invokes, contextKeys);
            }
        }
    }

    private static void collectItem(
            ScenarioItem item,
            String pointer,
            List<NamedPointer> invokes,
            List<NamedPointer> contextKeys
    ) {
        switch (item) {
            case ScenarioButtonItem button -> {
                collectVisibleWhen(button.visibleWhen(), pointer + "/button/visibleWhen", contextKeys);
                collectText(button.text(), pointer + "/button", contextKeys);
                if (button.action() instanceof InvokeAction invoke) {
                    invokes.add(new NamedPointer(invoke.name(), pointer + "/button/action/name"));
                }
            }
            case ScenarioTextItem text -> collectText(text.text(), pointer + "/text", contextKeys);
            case ScenarioMessageItem message -> collectText(message.text(), pointer + "/message", contextKeys);
            case ScenarioQuoteItem quote -> collectText(quote.text(), pointer + "/quote", contextKeys);
            case ScenarioPreItem pre -> collectText(pre.text(), pointer + "/pre", contextKeys);
            case ScenarioFieldItem field ->
                    contextKeys.add(new NamedPointer(field.source(), pointer + "/field/source"));
            case ScenarioMarkdownItem markdown -> {
                if (markdown.source() instanceof MarkdownSource.Ref ref) {
                    contextKeys.add(new NamedPointer(ref.key(), pointer + "/markdown"));
                }
            }
            case ScenarioPollItem poll -> collectPoll(poll.poll(), pointer + "/poll", contextKeys);
            case ScenarioQuizItem quiz -> collectPoll(quiz.poll(), pointer + "/quiz", contextKeys);
            default -> {
                // separator and toast slots carry no binding names
            }
        }
    }

    private static void collectPoll(PollDefinition poll, String pointer, List<NamedPointer> contextKeys) {
        collectText(poll.question(), pointer + "/question", contextKeys);
        List<ResolvableText> options = poll.options();
        for (int i = 0; i < options.size(); i++) {
            collectText(options.get(i), pointer + "/options/" + i, contextKeys);
        }
        collectText(poll.explanation(), pointer + "/explanation", contextKeys);
    }

    private static void collectText(ResolvableText text, String pointer, List<NamedPointer> contextKeys) {
        if (text == null) {
            return;
        }
        List<TextArg> args = text.args();
        for (int i = 0; i < args.size(); i++) {
            if (args.get(i) instanceof TextArg.RefArg ref) {
                contextKeys.add(new NamedPointer(ref.path(), pointer + "/args/" + i + "/ref"));
            }
        }
    }

    private static void collectVisibleWhen(VisibleWhen visibleWhen, String pointer, List<NamedPointer> contextKeys) {
        if (visibleWhen != null && visibleWhen.key() != null && !visibleWhen.key().isBlank()) {
            contextKeys.add(new NamedPointer(visibleWhen.key(), pointer));
        }
    }

    static String escape(String token) {
        return token.replace("~", "~0").replace("/", "~1");
    }

    record NamedPointer(String name, String pointer) {
    }

    record ExtractedBindings(
            List<NamedPointer> loads,
            List<NamedPointer> commits,
            List<NamedPointer> invokes,
            List<NamedPointer> sources,
            List<NamedPointer> enums,
            List<NamedPointer> contextKeys
    ) {
    }
}
