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

/**
 * A {@link ScenarioDiagnostics} implementation whose methods are all no-ops.
 *
 * <p>Registered as a Spring {@linkplain org.springframework.context.annotation.Fallback
 * fallback} bean when only {@link online.digitilius.loom.engine.EngineConfiguration} is
 * imported. The Spring Boot starter replaces it with SLF4J and optional Micrometer
 * listeners when auto-configuration runs.</p>
 */
public final class NoOpScenarioDiagnostics implements ScenarioDiagnostics {
}