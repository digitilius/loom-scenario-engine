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

package online.digitilius.loom.engine.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a type or member that is public only because the engine itself is split across packages.
 *
 * <p>Anything carrying this marker is outside the stable API surface. It may be renamed, moved,
 * given different parameters, or removed in any minor release, without a deprecation cycle and
 * without a migration note. Code outside this library must not call it, implement it, or subclass
 * it; a host that does so accepts that its build breaks on the next upgrade.</p>
 *
 * <p>The stable surface and the rules that govern the rest are listed in
 * {@code docs/api-stability.md}.</p>
 */
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR, ElementType.FIELD})
@Retention(RetentionPolicy.CLASS)
@Documented
public @interface InternalApi {
}
