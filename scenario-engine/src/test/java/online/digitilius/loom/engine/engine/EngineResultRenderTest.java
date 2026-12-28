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

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A render result crosses into adapter code, so the effect list it hands over is a copy the
 * adapter cannot change and the engine cannot change underneath it.
 */
class EngineResultRenderTest {

    @Test
    void effectsAreCopiedFromTheConstructorArgument() {
        List<HostEffect> effects = new ArrayList<>(List.of(new HostEffect.DismissInbound("first")));

        EngineResult.Render render = new EngineResult.Render(null, "instance-1", effects);
        effects.add(new HostEffect.DismissInbound("added later"));

        assertEquals(1, render.effects().size());
    }

    @Test
    void effectsRejectMutation() {
        EngineResult.Render render = new EngineResult.Render(
                null, "instance-1", new ArrayList<>(List.of(new HostEffect.DismissInbound("first"))));

        assertThrows(UnsupportedOperationException.class,
                () -> render.effects().add(new HostEffect.DismissInbound("no")));
    }

    @Test
    void nullEffectsBecomeAnEmptyList() {
        EngineResult.Render render = new EngineResult.Render(null, "instance-1", null);

        assertTrue(render.effects().isEmpty());
    }
}
