/*
 * Copyright 2026 Stanislav Makarov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may obtain a copy of the License at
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

import online.digitilius.loom.engine.choice.CountContext;
import online.digitilius.loom.engine.choice.Countable;
import online.digitilius.loom.engine.model.action.CallScenarioAction;
import online.digitilius.loom.engine.model.action.ScenarioAction;
import org.springframework.stereotype.Component;

@Component
public class CartCountable implements Countable {

    private final CartService cart;

    public CartCountable(CartService cart) {
        this.cart = cart;
    }

    @Override
    public boolean supports(ScenarioAction action, CountContext ctx) {
        return action instanceof CallScenarioAction call && "cart".equals(call.id());
    }

    @Override
    public long count(ScenarioAction action, CountContext ctx) {
        return cart.read(ctx.providerContext().scenarioContext()).count();
    }
}
