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

package online.digitilius.loom.engine.bootstrap;

import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.context.ContextKey;
import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadMethod;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerMethod;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class ScenarioHotDeployer {

    private final ScenarioRegistry scenarioRegistry;
    private final ScenarioControllerRegistry controllerRegistry;
    private final ScenarioHandlerRegistry handlerRegistry;
    private final FragmentRegistry fragmentRegistry;
    private final ChoiceProviderRegistry choiceProviderRegistry;
    private final ContextKeyRegistry contextKeyRegistry;
    private final ScenarioLoadRegistry loadRegistry;
    private final ContextCodec contextCodec;
    private final ScenarioPublications publications;

    public ScenarioHotDeployer(ScenarioRegistry scenarioRegistry,
                               ScenarioControllerRegistry controllerRegistry,
                               ScenarioHandlerRegistry handlerRegistry,
                               FragmentRegistry fragmentRegistry,
                               ChoiceProviderRegistry choiceProviderRegistry) {
        this(scenarioRegistry, controllerRegistry, handlerRegistry, fragmentRegistry, choiceProviderRegistry,
                new ContextKeyRegistry());
    }

    public ScenarioHotDeployer(ScenarioRegistry scenarioRegistry,
                               ScenarioControllerRegistry controllerRegistry,
                               ScenarioHandlerRegistry handlerRegistry,
                               FragmentRegistry fragmentRegistry,
                               ChoiceProviderRegistry choiceProviderRegistry,
                               ContextKeyRegistry contextKeyRegistry) {
        this(scenarioRegistry, controllerRegistry, handlerRegistry, fragmentRegistry, choiceProviderRegistry,
                contextKeyRegistry, null, null);
    }

    @Autowired
    public ScenarioHotDeployer(ScenarioRegistry scenarioRegistry,
                               ScenarioControllerRegistry controllerRegistry,
                               ScenarioHandlerRegistry handlerRegistry,
                               FragmentRegistry fragmentRegistry,
                               ChoiceProviderRegistry choiceProviderRegistry,
                               ContextKeyRegistry contextKeyRegistry,
                               ScenarioLoadRegistry loadRegistry,
                               ContextCodec contextCodec) {
        this.scenarioRegistry = scenarioRegistry;
        this.controllerRegistry = controllerRegistry;
        this.handlerRegistry = handlerRegistry;
        this.fragmentRegistry = fragmentRegistry;
        this.choiceProviderRegistry = choiceProviderRegistry;
        this.contextKeyRegistry = contextKeyRegistry;
        this.loadRegistry = loadRegistry;
        this.contextCodec = contextCodec;
        this.publications = new ScenarioPublications();
        publications.bind(scenarioRegistry, controllerRegistry, handlerRegistry, loadRegistry);
        scenarioRegistry.attachDeployedWorld(publications);
        controllerRegistry.attachDeployedWorld(publications);
        handlerRegistry.attachDeployedWorld(publications);
        if (loadRegistry != null) {
            loadRegistry.attachDeployedWorld(publications);
        }
    }

    public ScenarioDefinition parse(String yamlContent) {
        return new ScenarioYamlLoader(fragmentRegistry).loadFromString(yamlContent);
    }

    public ScenarioDefinition deployYaml(String yamlContent) {
        ScenarioDefinition definition = parse(yamlContent);
        deploy(definition);
        return definition;
    }

    /**
     * Replaces the registered definition. The document is validated first, including {@code load}
     * names and commit actions, so a deploy that fails leaves the previous snapshot untouched.
     * The controller, handlers, loaders, and json allowlist are not changed.
     *
     * @param definition definition to publish
     */
    public void deploy(ScenarioDefinition definition) {
        ScenarioModelValidator.validate(definition);
        publications.commit(base -> {
            ScenarioCallTargetValidator.validateDefinition(
                    definition, id -> base.findDefinition(id).isPresent());
            ChoiceSourceValidator.validateDefinition(choiceProviderRegistry, definition);
            ScenarioLoadValidator.validateDefinition(definition, base.loaders()::containsKey);
            ScenarioCommitValidator.validateDefinition(
                    definition, name -> findAction(definition.id(), name, base, null));
            ScenarioStepHandlerValidator.validate(
                    definition, base.stepEnter(definition.id()), base.stepExit(definition.id()));
            return base.replaceDefinition(definition);
        }, null);
    }

    /**
     * Replaces the registered definition, its controller, and the controller's handler index.
     * {@code @ScenarioLoad} methods on {@code controller} are indexed, and the controller's package
     * is added to the {@link ContextCodec} allowlist. Indexing and validation finish before the
     * snapshot is published, so a failure leaves the previous scenario serving.
     *
     * @param definition definition to publish
     * @param controller controller instance serving the scenario
     */
    public void deploy(ScenarioDefinition definition, Object controller) {
        // ConcurrentHashMap rejects a null value, and handler scanning would dereference it.
        // Fail before any publication, so a null does not publish a document and then throw.
        Objects.requireNonNull(controller, "controller");
        Class<?> controllerType = ClassUtils.getUserClass(controller);
        ScenarioController controllerAnnotation =
                AnnotationUtils.findAnnotation(controllerType, ScenarioController.class);
        ScenarioControllerReturns.validateOnBootstrap(controllerType, controllerAnnotation);
        List<ContextKey<?>> keys = List.of();
        if (contextKeyRegistry != null) {
            keys = contextKeyRegistry.collectKeys(controller.getClass());
            contextKeyRegistry.requireCompatible(keys);
        }
        ScenarioHandlerIndexBuilder.IndexedHandlers handlers =
                ScenarioHandlerIndexBuilder.collect(definition.id(), controller);
        Map<String, ScenarioLoadMethod> scanned = ScenarioLoadIndexBuilder.collect(controller);
        ScenarioModelValidator.validate(definition);
        List<ContextKey<?>> keysToRegister = keys;
        publications.commit(base -> {
            if (contextKeyRegistry != null) {
                contextKeyRegistry.requireCompatible(keysToRegister);
            }
            ScenarioCallTargetValidator.validateDefinition(
                    definition, id -> base.findDefinition(id).isPresent());
            ChoiceSourceValidator.validateDefinition(choiceProviderRegistry, definition);
            Map<String, ScenarioLoadMethod> loaders = mergeLoaders(base.loaders(), scanned);
            ScenarioLoadValidator.validateDefinition(definition, loaders::containsKey);
            ScenarioCommitValidator.validateDefinition(
                    definition, name -> findAction(definition.id(), name, base, handlers.actions()));
            ScenarioStepHandlerValidator.validate(definition, handlers.stepEnter(), handlers.stepExit());
            return base.replaceScenario(
                            definition,
                            controller,
                            handlers.stepEnter(),
                            handlers.stepExit(),
                            handlers.actions(),
                            handlers.returns())
                    .withLoaders(loaders);
        }, () -> publishSideEffects(keysToRegister, controller));
    }

    private void publishSideEffects(List<ContextKey<?>> keys, Object controller) {
        if (contextKeyRegistry != null) {
            keys.forEach(contextKeyRegistry::register);
        }
        if (contextCodec == null || controller == null) {
            return;
        }
        String packageName = ClassUtils.getUserClass(controller).getPackageName();
        if (packageName != null && packageName.contains(".")) {
            contextCodec.addAllowedPackages(List.of(packageName));
        }
    }

    private Map<String, ScenarioLoadMethod> mergeLoaders(Map<String, ScenarioLoadMethod> existing,
                                                         Map<String, ScenarioLoadMethod> scanned) {
        if (scanned.isEmpty()) {
            return existing;
        }
        Map<String, ScenarioLoadMethod> next = new LinkedHashMap<>(existing);
        for (Map.Entry<String, ScenarioLoadMethod> entry : scanned.entrySet()) {
            ScenarioLoadMethod previous = existing.get(entry.getKey());
            if (previous != null && !sameUserClass(previous.bean(), entry.getValue().bean())) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_LOAD,
                        entry.getKey(),
                        "Duplicate @ScenarioLoad name: " + entry.getKey());
            }
            next.put(entry.getKey(), entry.getValue());
        }
        return Map.copyOf(next);
    }

    private static boolean sameUserClass(Object left, Object right) {
        return ClassUtils.getUserClass(left).equals(ClassUtils.getUserClass(right));
    }

    private static java.util.Optional<ScenarioHandlerMethod> findAction(String scenarioId,
                                          String actionName,
                                          DeployedWorld base,
                                          Map<String, ScenarioHandlerMethod> scenarioActions) {
        Map<String, ScenarioHandlerMethod> own = scenarioActions != null
                ? scenarioActions
                : base.actions(scenarioId);
        java.util.Optional<ScenarioHandlerMethod> specific =
                ScenarioHandlerRegistry.findActionIn(own, actionName);
        if (specific.isPresent()) {
            return specific;
        }
        return ScenarioHandlerRegistry.findActionIn(base.actions(ScenarioHandlerRegistry.GENERIC_SCENARIO_ID), actionName);
    }

    private static boolean commitResolves(String scenarioId,
                                          String actionName,
                                          DeployedWorld base,
                                          Map<String, ScenarioHandlerMethod> scenarioActions) {
        return findAction(scenarioId, actionName, base, scenarioActions).isPresent();
    }
}
