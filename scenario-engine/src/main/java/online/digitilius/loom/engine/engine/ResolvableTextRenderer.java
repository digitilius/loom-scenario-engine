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

package online.digitilius.loom.engine.engine;

import online.digitilius.loom.engine.engine.format.ValueFormatter;
import online.digitilius.loom.engine.i18n.ScenarioMessageResolver;
import online.digitilius.loom.engine.i18n.ScenarioRenderContext;
import online.digitilius.loom.engine.markup.MarkupParser;
import online.digitilius.loom.engine.model.dsl.ResolvableText;
import online.digitilius.loom.engine.model.dsl.TextArg;
import online.digitilius.loom.engine.model.text.RichText;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ResolvableTextRenderer {

    private ResolvableTextRenderer() {
    }

    public static String render(
            ResolvableText text,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            ScenarioRenderContext renderContext
    ) {
        String pattern = resolvePattern(text, renderContext);
        List<TextArg> args = text.args();
        if (args.isEmpty()) {
            return pattern;
        }
        Locale locale = locale(renderContext);
        Object[] resolved = resolveArgs(text, globalContext, localContext, locale);
        return new MessageFormat(pattern, locale).format(resolved);
    }

    public static String render(
            ResolvableText text,
            RenderScope scope,
            ScenarioRenderContext renderContext
    ) {
        String pattern = resolvePattern(text, renderContext);
        List<TextArg> args = text.args();
        if (args.isEmpty()) {
            return pattern;
        }
        Locale locale = locale(renderContext);
        Object[] resolved = resolveArgs(text, scope, locale);
        return new MessageFormat(pattern, locale).format(resolved);
    }

    public static RichText renderRich(
            ResolvableText text,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            ScenarioRenderContext renderContext
    ) {
        String pattern = resolvePattern(text, renderContext);
        RichText marked = MarkupParser.parse(pattern);
        List<TextArg> args = text.args();
        if (args.isEmpty()) {
            return marked;
        }
        Locale locale = locale(renderContext);
        return marked.applyMessageFormat(resolveArgs(text, globalContext, localContext, locale), locale);
    }

    public static RichText renderRich(
            ResolvableText text,
            RenderScope scope,
            ScenarioRenderContext renderContext
    ) {
        String pattern = resolvePattern(text, renderContext);
        RichText marked = MarkupParser.parse(pattern);
        List<TextArg> args = text.args();
        if (args.isEmpty()) {
            return marked;
        }
        Locale locale = locale(renderContext);
        return marked.applyMessageFormat(resolveArgs(text, scope, locale), locale);
    }

    private static Object[] resolveArgs(
            ResolvableText text,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            Locale locale
    ) {
        List<TextArg> args = text.args();
        Object[] resolved = new Object[args.size()];
        for (int i = 0; i < args.size(); i++) {
            resolved[i] = resolveArg(args.get(i), globalContext, localContext, locale);
        }
        return resolved;
    }

    private static Object[] resolveArgs(ResolvableText text, RenderScope scope, Locale locale) {
        List<TextArg> args = text.args();
        Object[] resolved = new Object[args.size()];
        for (int i = 0; i < args.size(); i++) {
            resolved[i] = resolveArg(args.get(i), scope, locale);
        }
        return resolved;
    }

    private static String resolvePattern(ResolvableText text, ScenarioRenderContext renderContext) {
        if (text.text() != null) {
            return text.text();
        }
        String key = text.textKey();
        if (renderContext == null) {
            return key;
        }
        ScenarioMessageResolver resolver = renderContext.messages();
        Locale locale = renderContext.locale();
        if (resolver == null || locale == null) {
            return key;
        }
        return resolver.resolve(key, locale);
    }

    private static Object resolveArg(
            TextArg arg,
            Map<String, Object> globalContext,
            Map<String, Object> localContext,
            Locale locale
    ) {
        if (arg instanceof TextArg.LiteralArg literal) {
            return literal.value();
        }
        if (arg instanceof TextArg.RefArg ref) {
            Object value = ContextHelper.resolveObject(globalContext, localContext, ref.path());
            if (value == null) {
                return "";
            }
            if (ref.format() == null) {
                return value;
            }
            return ValueFormatter.format(value, ref.format(), locale, ref.path());
        }
        throw new IllegalStateException("Unsupported TextArg: " + arg);
    }

    private static Object resolveArg(TextArg arg, RenderScope scope, Locale locale) {
        if (arg instanceof TextArg.LiteralArg literal) {
            return literal.value();
        }
        if (arg instanceof TextArg.RefArg ref) {
            Object value = scope == null ? null : scope.get(ref.path());
            if (value == null) {
                return "";
            }
            if (ref.format() == null) {
                return value;
            }
            return ValueFormatter.format(value, ref.format(), locale, ref.path());
        }
        throw new IllegalStateException("Unsupported TextArg: " + arg);
    }

    private static Locale locale(ScenarioRenderContext renderContext) {
        if (renderContext != null && renderContext.locale() != null) {
            return renderContext.locale();
        }
        return Locale.getDefault();
    }
}
