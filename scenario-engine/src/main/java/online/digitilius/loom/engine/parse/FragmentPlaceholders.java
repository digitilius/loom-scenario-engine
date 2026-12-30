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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class FragmentPlaceholders {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([^}]+)}");

    private FragmentPlaceholders() {
    }

    static Set<String> collect(ParseContext ctx, Object node) {
        Set<String> names = new LinkedHashSet<>();
        collectInto(ctx, node, names);
        return names;
    }

    static Object substitute(ParseContext ctx, Object node, Map<String, String> arguments, String path) {
        if (node == null) {
            return null;
        }
        if (node instanceof String text) {
            return substituteString(ctx, text, arguments, path);
        }
        if (node instanceof Map<?, ?> mapRaw) {
            Map<String, Object> result = new java.util.LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : mapRaw.entrySet()) {
                String key = String.valueOf(entry.getKey());
                result.put(key, substitute(ctx, entry.getValue(), arguments, path + "." + key));
            }
            return result;
        }
        if (node instanceof List<?> list) {
            List<Object> result = new java.util.ArrayList<>(list.size());
            for (int i = 0; i < list.size(); i++) {
                result.add(substitute(ctx, list.get(i), arguments, path + "[" + i + "]"));
            }
            return result;
        }
        return node;
    }

    static void rejectNestedFragments(ParseContext ctx, Object node, String path) {
        if (node instanceof Map<?, ?> mapRaw) {
            if (mapRaw.containsKey("fragment")) {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path, "Nested fragment references are not allowed at " + path);
            }
            for (Map.Entry<?, ?> entry : mapRaw.entrySet()) {
                rejectNestedFragments(ctx, entry.getValue(), path + "." + entry.getKey());
            }
            return;
        }
        if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                rejectNestedFragments(ctx, list.get(i), path + "[" + i + "]");
            }
        }
    }

    private static void collectInto(ParseContext ctx, Object node, Set<String> names) {
        if (node instanceof String text) {
            Matcher matcher = PLACEHOLDER.matcher(text);
            while (matcher.find()) {
                String name = matcher.group(1);
                if (name == null || name.isBlank()) {
                    ctx.fail(DiagnosticCode.REF_FRAGMENT, "", "Empty fragment placeholder ${}");
                    continue;
                }
                if (name.indexOf('{') >= 0 || name.indexOf('}') >= 0) {
                    ctx.fail(DiagnosticCode.REF_FRAGMENT, "", "Invalid fragment placeholder: ${" + name + "}");
                    continue;
                }
                names.add(name);
            }
            return;
        }
        if (node instanceof Map<?, ?> map) {
            for (Object value : map.values()) {
                collectInto(ctx, value, names);
            }
            return;
        }
        if (node instanceof List<?> list) {
            for (Object value : list) {
                collectInto(ctx, value, names);
            }
        }
    }

    private static String substituteString(
            ParseContext ctx,
            String text,
            Map<String, String> arguments,
            String path
    ) {
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        boolean failed = false;
        while (matcher.find()) {
            String name = matcher.group(1);
            if (name == null || name.isBlank() || !arguments.containsKey(name)) {
                ctx.fail(DiagnosticCode.REF_FRAGMENT, path, "Unresolved fragment placeholder ${" + name + "} at " + path);
                failed = true;
                continue;
            }
            out.append(text, last, matcher.start());
            out.append(arguments.get(name));
            last = matcher.end();
        }
        if (failed) {
            return text;
        }
        out.append(text, last, text.length());
        String result = out.toString();
        if (result.contains("${")) {
            ctx.fail(DiagnosticCode.REF_FRAGMENT, path, "Unresolved fragment placeholder remaining at " + path + ": " + result);
            return result;
        }
        return result;
    }
}
