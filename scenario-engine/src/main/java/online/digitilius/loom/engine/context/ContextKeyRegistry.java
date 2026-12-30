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

package online.digitilius.loom.engine.context;

import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Declared {@link ContextKey} constants. Scans controller (and extra configured) packages only;
 * an empty registry is valid in 0.3. After {@link #freeze()}, compatible keys may still be added.
 */
@Component
public class ContextKeyRegistry {

    private final ConcurrentHashMap<String, ContextKey<?>> keys = new ConcurrentHashMap<>();
    private volatile boolean frozen;

    public void register(ContextKey<?> key) {
        if (key == null) {
            return;
        }
        requireCompatible(List.of(key));
        keys.putIfAbsent(key.name(), key);
    }

    public List<ContextKey<?>> collectKeys(Class<?> type) {
        List<ContextKey<?>> found = new ArrayList<>();
        collectKeys(type, found);
        return found;
    }

    public void requireCompatible(Collection<ContextKey<?>> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return;
        }
        Map<String, ContextKey<?>> batch = new LinkedHashMap<>();
        for (ContextKey<?> key : incoming) {
            if (key == null) {
                continue;
            }
            ContextKey<?> previous = batch.putIfAbsent(key.name(), key);
            if (previous != null) {
                rejectIfConflict(previous, key);
            }
            ContextKey<?> existing = keys.get(key.name());
            if (existing != null) {
                rejectIfConflict(existing, key);
            }
        }
    }

    public void scanTypes(Collection<Class<?>> types) {
        if (types == null) {
            return;
        }
        List<ContextKey<?>> found = new ArrayList<>();
        for (Class<?> type : types) {
            collectKeys(type, found);
        }
        requireCompatible(found);
        found.forEach(this::register);
    }

    public void scanPackages(Collection<String> packages) {
        scanPackages(packages, false);
    }

    public void scanPackages(Collection<String> packages, boolean skipRootPackages) {
        if (packages == null || packages.isEmpty()) {
            return;
        }
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return beanDefinition.getMetadata().isIndependent();
            }
        };
        scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*")));
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        List<ContextKey<?>> found = new ArrayList<>();
        for (String basePackage : packages) {
            if (basePackage == null || basePackage.isBlank()) {
                continue;
            }
            String trimmed = basePackage.trim();
            if (skipRootPackages && !trimmed.contains(".")) {
                continue;
            }
            for (BeanDefinition definition : scanner.findCandidateComponents(trimmed)) {
                String className = definition.getBeanClassName();
                if (className == null) {
                    continue;
                }
                try {
                    collectKeys(Class.forName(className, false, loader), found);
                } catch (ClassNotFoundException ignored) {
                    // Skip indexed names that are not loadable in this class loader.
                }
            }
        }
        requireCompatible(found);
        found.forEach(this::register);
    }

    public void freeze() {
        frozen = true;
    }

    public boolean isFrozen() {
        return frozen;
    }

    public Optional<ContextKey<?>> find(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(keys.get(name));
    }

    public Map<String, ContextKey<?>> asMap() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(keys));
    }

    public boolean isEmpty() {
        return keys.isEmpty();
    }

    private void collectKeys(Class<?> type, List<ContextKey<?>> found) {
        if (type == null) {
            return;
        }
        Class<?> user = ClassUtils.getUserClass(type);
        collectDeclaredKeys(user, found);
        Class<?> superType = user.getSuperclass();
        while (superType != null && superType != Object.class) {
            collectDeclaredKeys(superType, found);
            superType = superType.getSuperclass();
        }
        for (Class<?> iface : ClassUtils.getAllInterfacesForClassAsSet(user)) {
            collectDeclaredKeys(iface, found);
        }
    }

    private void collectDeclaredKeys(Class<?> type, List<ContextKey<?>> found) {
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())
                    || !Modifier.isFinal(field.getModifiers())
                    || !ContextKey.class.isAssignableFrom(field.getType())) {
                continue;
            }
            field.setAccessible(true);
            try {
                Object value = field.get(null);
                if (value instanceof ContextKey<?> key) {
                    found.add(key);
                }
            } catch (IllegalAccessException ex) {
                throw ScenarioParseException.of(
                        DiagnosticCode.BIND_CONTEXT_KEY,
                        type.getName(),
                        "Cannot read ContextKey " + type.getName() + "." + field.getName(),
                        ex);
            }
        }
    }

    private static void rejectIfConflict(ContextKey<?> existing, ContextKey<?> key) {
        if (!existing.scope().equals(key.scope()) || !existing.type().equals(key.type())) {
            throw ScenarioParseException.of(
                    DiagnosticCode.BIND_CONTEXT_KEY,
                    key.name(),
                    "Context key '" + key.name() + "' declared as " + existing.scope() + "/"
                            + existing.type().getName() + " and " + key.scope() + "/" + key.type().getName());
        }
    }
}
