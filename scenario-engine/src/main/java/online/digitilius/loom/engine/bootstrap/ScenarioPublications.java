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

import online.digitilius.loom.engine.annotation.InternalApi;
import online.digitilius.loom.engine.load.ScenarioLoadRegistry;
import online.digitilius.loom.engine.parse.ScenarioRegistry;
import online.digitilius.loom.engine.registry.ScenarioControllerRegistry;
import online.digitilius.loom.engine.registry.ScenarioHandlerRegistry;

import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Publishes {@link DeployedWorld} snapshots and pins the one a dispatch is reading.
 *
 * <p>The pin is a thread-local, not a scoped value: this library targets Java 21 and must not
 * require preview APIs. A nested call on the same thread keeps the outer pin. The previous
 * value is restored in {@code finally}, including when the action throws, so a pooled thread
 * does not keep a world after the dispatch returns.</p>
 */
@InternalApi
public final class ScenarioPublications {

    private static final ThreadLocal<DeployedWorld> PIN = new ThreadLocal<>();

    private final Object lock = new Object();
    private volatile DeployedWorld latest;

    private ScenarioRegistry scenarios;
    private ScenarioControllerRegistry controllers;
    private ScenarioHandlerRegistry handlers;
    private ScenarioLoadRegistry loads;

    void bind(ScenarioRegistry scenarios,
              ScenarioControllerRegistry controllers,
              ScenarioHandlerRegistry handlers,
              ScenarioLoadRegistry loads) {
        this.scenarios = scenarios;
        this.controllers = controllers;
        this.handlers = handlers;
        this.loads = loads;
    }

    /**
     * Copies the registry maps into {@link #latest} once. Later calls do nothing, so a hot deploy
     * that already published is not replaced by the bootstrap snapshot.
     */
    @InternalApi
    public void seal() {
        synchronized (lock) {
            if (latest == null) {
                latest = capture();
            }
        }
    }

    /**
     * Runs {@code action} against the world pinned for this thread.
     * A nested call reuses that world instead of reading {@link #latest} again.
     */
    @InternalApi
    public <T> T pin(Supplier<T> action) {
        DeployedWorld previous = PIN.get();
        if (previous == null) {
            DeployedWorld world = latest;
            if (world != null) {
                PIN.set(world);
            }
        }
        try {
            return action.get();
        } finally {
            if (previous == null) {
                PIN.remove();
            } else {
                PIN.set(previous);
            }
        }
    }

    @InternalApi
    public static boolean pinHeld() {
        return PIN.get() != null;
    }

    /**
     * The world registry reads must use: the pinned one, otherwise the latest publication.
     * Returns null before the first {@link #seal()} or successful deploy.
     */
    @InternalApi
    public DeployedWorld current() {
        DeployedWorld pinned = PIN.get();
        if (pinned != null) {
            return pinned;
        }
        return latest;
    }

    void commit(UnaryOperator<DeployedWorld> mutator, Runnable sideEffects) {
        synchronized (lock) {
            DeployedWorld base = latest != null ? latest : capture();
            DeployedWorld next = mutator.apply(base);
            if (sideEffects != null) {
                sideEffects.run();
            }
            next.mirrorTo(scenarios, controllers, handlers);
            latest = next;
        }
    }

    private DeployedWorld capture() {
        return DeployedWorld.capture(scenarios, controllers, handlers, loads);
    }
}
