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
import online.digitilius.loom.engine.context.ContextCodec;
import online.digitilius.loom.engine.context.ContextKeyRegistry;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;
import online.digitilius.loom.engine.fragment.FragmentRegistry;
import online.digitilius.loom.engine.model.ScenarioDefinition;
import online.digitilius.loom.engine.parse.DiagnosticCode;
import online.digitilius.loom.engine.parse.ScenarioParseException;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.parse.ScenarioYamlLoader;
import online.digitilius.loom.engine.choice.ChoiceProviderRegistry;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component("scenarioBootstrap")
public class ScenarioBootstrap implements SmartInitializingSingleton {

    private final ApplicationContext applicationContext;
    private final ResourceLoader resourceLoader;
    private final ScenarioRegistry scenarioRegistry;
    private final ScenarioControllerRegistry controllerRegistry;
    private final ScenarioHandlerRegistry handlerRegistry;
    private final ChoiceProviderRegistry choiceProviderRegistry;
    private final ScenarioLoadRegistry loadRegistry;
    private final FragmentRegistry fragmentRegistry;
    private final ContextKeyRegistry contextKeyRegistry;
    private final ContextCodec contextCodec;
    private ScenarioYamlLoader yamlLoader;
    private volatile boolean bootstrapped;

    @Value("${scenario.engine.require-root:true}")
    private boolean requireRoot = true;

    @Value("${scenario.engine.context-key-packages:}")
    private String contextKeyPackages = "";

    @Value("${scenario.engine.context-json-packages:}")
    private String contextJsonPackages = "";

    public ScenarioBootstrap(ApplicationContext applicationContext,
                             ResourceLoader resourceLoader,
                             ScenarioRegistry scenarioRegistry,
                             ScenarioControllerRegistry controllerRegistry,
                             ScenarioHandlerRegistry handlerRegistry,
                             ChoiceProviderRegistry choiceProviderRegistry,
                             ScenarioLoadRegistry loadRegistry,
                             FragmentRegistry fragmentRegistry,
                             ContextKeyRegistry contextKeyRegistry,
                             ContextCodec contextCodec) {
        this.applicationContext = applicationContext;
        this.resourceLoader = resourceLoader;
        this.scenarioRegistry = scenarioRegistry;
        this.controllerRegistry = controllerRegistry;
        this.handlerRegistry = handlerRegistry;
        this.choiceProviderRegistry = choiceProviderRegistry;
        this.loadRegistry = loadRegistry;
        this.fragmentRegistry = fragmentRegistry;
        this.contextKeyRegistry = contextKeyRegistry;
        this.contextCodec = contextCodec == null ? new ContextCodec() : contextCodec;
    }

    @Override
    public void afterSingletonsInstantiated() {
        applyJsonAllowlist(applicationContext.getBeansWithAnnotation(ScenarioController.class).values());
    }

    void bootstrap() {
        if (bootstrapped || scenarioRegistry.isFrozen()) {
            return;
        }
        synchronized (this) {
            if (bootstrapped || scenarioRegistry.isFrozen()) {
                return;
            }
            doBootstrap();
            bootstrapped = true;
        }
    }

    @EventListener(ContextRefreshedEvent.class)
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void onContextRefreshed(ContextRefreshedEvent event) {
        if (event.getApplicationContext() != applicationContext) {
            return;
        }
        bootstrap();
    }

    void doBootstrap() {
        new ClasspathFragmentLoader().loadInto(fragmentRegistry);
        fragmentRegistry.freeze();
        yamlLoader = new ScenarioYamlLoader(fragmentRegistry);

        ScenarioDescriptorResolver descriptorResolver = new ScenarioDescriptorResolver(resourceLoader);
        Map<String, Object> controllers = applicationContext.getBeansWithAnnotation(ScenarioController.class);
        List<PendingRegistration> pending = new ArrayList<>();
        List<Object> genericControllers = new ArrayList<>();

        for (Map.Entry<String, Object> entry : controllers.entrySet()) {
            Object controllerBean = entry.getValue();
            Class<?> controllerType = controllerBean.getClass();
            ScenarioController controllerAnnotation = AnnotationUtils.findAnnotation(
                    controllerType, ScenarioController.class);
            ScenarioDescriptor descriptorAnnotation = AnnotationUtils.findAnnotation(
                    controllerType, ScenarioDescriptor.class);

            if (controllerAnnotation != null && controllerAnnotation.generic()) {
                genericControllers.add(controllerBean);
                continue;
            }

            if (descriptorAnnotation == null) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_CONTROLLER,
                        controllerType.getName(),
                        "Missing @ScenarioDescriptor on controller " + controllerType.getName());
            }

            String controllerId = controllerAnnotation == null ? "" : controllerAnnotation.id();
            if (controllerId.isBlank()) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_CONTROLLER,
                        controllerType.getName(),
                        "@ScenarioController id must not be blank on " + controllerType.getName());
            }

            String descriptorPath = resolveDescriptorPath(descriptorAnnotation);
            ScenarioDefinition definition = loadDefinition(descriptorResolver, descriptorPath, controllerType.getName());

            if (!controllerId.equals(definition.id())) {
                throw BootstrapDiagnostics.exception(
                        DiagnosticCode.BIND_CONTROLLER,
                        descriptorPath,
                        "id",
                        "Scenario id mismatch for " + controllerType.getName()
                                + ": controller id='" + controllerId + "', yaml id='" + definition.id() + "'");
            }
            ScenarioControllerReturns.validateOnBootstrap(controllerType, controllerAnnotation);

            pending.add(new PendingRegistration(definition, controllerId, controllerBean));
        }

        if (genericControllers.size() > 1) {
            throw BootstrapDiagnostics.exception(
                    DiagnosticCode.BIND_CONTROLLER,
                    "",
                    "Only one @ScenarioController(generic = true) is allowed");
        }
        for (Object genericController : genericControllers) {
            controllerRegistry.register(ScenarioControllerRegistry.GENERIC_SCENARIO_ID, genericController);
        }

        for (PendingRegistration registration : pending) {
            ScenarioModelValidator.validate(registration.definition());
            scenarioRegistry.register(registration.definition());
            controllerRegistry.register(registration.scenarioId(), registration.controllerBean());
        }

        List<ScenarioDefinitionContributor> contributors = new ArrayList<>(
                applicationContext.getBeansOfType(ScenarioDefinitionContributor.class).values());
        AnnotationAwareOrderComparator.sort(contributors);
        ScenarioRegistrationContext registrationContext = new ScenarioRegistrationContext(scenarioRegistry);
        for (ScenarioDefinitionContributor contributor : contributors) {
            contributor.contribute(registrationContext);
        }
        for (ScenarioRegistrationContext.ContributedController contributed : registrationContext.controllers()) {
            Class<?> contributedType = ClassUtils.getUserClass(contributed.controller().getClass());
            ScenarioController contributedAnnotation = AnnotationUtils.findAnnotation(
                    contributedType, ScenarioController.class);
            ScenarioControllerReturns.validateOnBootstrap(contributedType, contributedAnnotation);
            controllerRegistry.register(contributed.scenarioId(), contributed.controller());
        }

        HashMap<String, Object> controllersByScenario = new HashMap<>();
        for (PendingRegistration registration : pending) {
            controllersByScenario.put(registration.scenarioId(), registration.controllerBean());
        }
        for (ScenarioRegistrationContext.ContributedController contributed : registrationContext.controllers()) {
            controllersByScenario.put(contributed.scenarioId(), contributed.controller());
        }
        for (Object genericController : genericControllers) {
            controllersByScenario.put(ScenarioControllerRegistry.GENERIC_SCENARIO_ID, genericController);
        }
        ScenarioHandlerIndexBuilder.build(handlerRegistry, controllersByScenario);
        ScenarioStepHandlerValidator.validateRegistered(
                scenarioRegistry.definitions(),
                handlerRegistry.stepEnterSnapshot(),
                handlerRegistry.stepExitSnapshot());
        scanContextKeys(controllersByScenario.values());

        ChoiceProviderIndexBuilder.build(choiceProviderRegistry, applicationContext);
        ChoiceSourceValidator.validateRegistered(scenarioRegistry, choiceProviderRegistry);
        ScenarioLoadIndexBuilder.build(loadRegistry, applicationContext);
        ScenarioLoadValidator.validateRegistered(scenarioRegistry, loadRegistry);
        ScenarioCommitValidator.validateRegistered(scenarioRegistry, handlerRegistry);
        ScenarioCallTargetValidator.validateRegistered(scenarioRegistry);

        if (requireRoot) {
            scenarioRegistry.requireRoot();
        }
        scenarioRegistry.freeze();
        controllerRegistry.freeze();
        handlerRegistry.freeze();
        choiceProviderRegistry.freeze();
        loadRegistry.freeze();
        contextKeyRegistry.freeze();
        scenarioRegistry.sealDeployedWorld();
    }

    private void scanContextKeys(java.util.Collection<Object> controllers) {
        java.util.LinkedHashSet<String> packages = controllerPackages(controllers);
        java.util.ArrayList<Class<?>> types = new java.util.ArrayList<>();
        for (Object controller : controllers) {
            if (controller == null) {
                continue;
            }
            types.add(ClassUtils.getUserClass(controller.getClass()));
        }
        contextKeyRegistry.scanTypes(types);
        contextKeyRegistry.scanPackages(packages, true);
        java.util.LinkedHashSet<String> extra = new java.util.LinkedHashSet<>(
                ContextCodec.parsePackageCsv(contextKeyPackages));
        if (!extra.isEmpty()) {
            contextKeyRegistry.scanPackages(extra, false);
        }
        applyJsonAllowlist(controllers);
    }

    private void applyJsonAllowlist(java.util.Collection<Object> controllers) {
        java.util.LinkedHashSet<String> jsonPackages = controllerPackages(controllers);
        jsonPackages.addAll(ContextCodec.parsePackageCsv(contextKeyPackages, contextJsonPackages));
        contextCodec.setAllowedPackages(jsonPackages);
    }

    private static java.util.LinkedHashSet<String> controllerPackages(java.util.Collection<Object> controllers) {
        java.util.LinkedHashSet<String> packages = new java.util.LinkedHashSet<>();
        if (controllers == null) {
            return packages;
        }
        for (Object controller : controllers) {
            if (controller == null) {
                continue;
            }
            String packageName = ClassUtils.getUserClass(controller.getClass()).getPackageName();
            if (packageName != null && packageName.contains(".")) {
                packages.add(packageName);
            }
        }
        return packages;
    }

    private static String resolveDescriptorPath(ScenarioDescriptor annotation) {
        if (!annotation.path().isBlank()) {
            return annotation.path();
        }
        return annotation.value();
    }

    private ScenarioDefinition loadDefinition(ScenarioDescriptorResolver resolver,
                                              String descriptorPath,
                                              String controllerName) {
        try (InputStream input = resolver.openDescriptor(descriptorPath)) {
            return yamlLoader.load(input, descriptorPath);
        } catch (IOException ex) {
            throw new ScenarioParseException(
                    "Failed to load scenario descriptor for " + controllerName + " at " + descriptorPath + ": "
                            + ex.getMessage(),
                    ex);
        }
    }

    private record PendingRegistration(ScenarioDefinition definition, String scenarioId, Object controllerBean) {
    }
}
