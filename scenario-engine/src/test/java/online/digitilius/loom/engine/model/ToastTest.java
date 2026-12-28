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

package online.digitilius.loom.engine.model;

import online.digitilius.loom.engine.model.dsl.ResolvableText;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToastTest {

    @Test
    void infoDefaultsToAThreeSecondTtl() {
        Toast toast = Toast.info("ok");

        assertEquals(Toast.Type.INFO, toast.type());
        assertEquals(Toast.DEFAULT_TTL, toast.ttl());
        assertFalse(toast.persist());
        assertTrue(toast.isInlineRenderable());
    }

    @Test
    void persistentToastDropsItsTtl() {
        Toast toast = Toast.success("saved").persistent();

        assertTrue(toast.persist());
        assertNull(toast.ttl());
    }

    @Test
    void callbackToastDropsTtlEvenWhenPersistWasSet() {
        Toast toast = new Toast(
                Toast.Type.INFO,
                ResolvableText.key("ping"),
                Toast.Channel.CALLBACK,
                Toast.DEFAULT_TTL,
                true);

        assertEquals(Toast.Channel.CALLBACK, toast.channel());
        assertNull(toast.ttl());
        assertFalse(toast.isInlineRenderable());
    }
}
