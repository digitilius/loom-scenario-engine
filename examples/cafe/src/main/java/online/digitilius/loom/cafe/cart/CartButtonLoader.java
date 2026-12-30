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

package online.digitilius.loom.cafe.cart;

import online.digitilius.loom.engine.annotation.ScenarioLoad;
import online.digitilius.loom.engine.load.LoaderContext;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class CartButtonLoader {

    private final CartService cart;

    public CartButtonLoader(CartService cart) {
        this.cart = cart;
    }

    @ScenarioLoad("cartButton")
    Map<String, Object> cartButton(LoaderContext ctx) {
        long count = cart.read(ctx.context()).count();
        return Map.of(CartService.CART_COUNT, count);
    }
}