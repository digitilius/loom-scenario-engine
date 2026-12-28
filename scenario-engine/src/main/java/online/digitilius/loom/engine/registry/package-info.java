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

/**
 * Bootstrap-time indexes of controllers and handler methods.
 *
 * <p>Every type here is marked
 * {@link online.digitilius.loom.engine.annotation.InternalApi}: the package is public only
 * because bootstrap, dispatch, and the engine live in sibling packages. Hosts reach controllers
 * through {@code @ScenarioController} and the engine, never through these registries.</p>
 */
package online.digitilius.loom.engine.registry;
