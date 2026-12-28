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

package online.digitilius.loom.cafe;

import online.digitilius.loom.cafe.cart.CartService;
import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;

@ScenarioController(id = "cart")
@ScenarioDescriptor("classpath:/scenarios/scenario-cart.yaml")
public class CartScenarioController {

    private final CartService cart;

    public CartScenarioController(CartService cart) {
        this.cart = cart;
    }

    @OnStepEnter("review")
    ControllerResult show(ControllerContext context) {
        CartService.CartSnapshot snapshot = cart.read(context.scenarioContext());
        return context.stay()
                .setSession(cart.globalPatch(snapshot))
                .setScenario("cart.summary", snapshot.summary());
    }

    @Action("line-inc")
    ControllerResult increment(ControllerContext context) {
        String lineId = requireLine(context);
        if (lineId == null) {
            return ControllerResult.fail("Выберите строку корзины");
        }
        return apply(context, cart.increment(cart.read(context.scenarioContext()), lineId))
                .setScenario("cart.lineId", "");
    }

    @Action("line-dec")
    ControllerResult decrement(ControllerContext context) {
        String lineId = requireLine(context);
        if (lineId == null) {
            return ControllerResult.fail("Выберите строку корзины");
        }
        return apply(context, cart.decrement(cart.read(context.scenarioContext()), lineId))
                .setScenario("cart.lineId", "");
    }

    @Action("line-remove")
    ControllerResult remove(ControllerContext context) {
        String lineId = requireLine(context);
        if (lineId == null) {
            return ControllerResult.fail("Выберите строку корзины");
        }
        return apply(context, cart.remove(cart.read(context.scenarioContext()), lineId))
                .setScenario("cart.lineId", "");
    }

    @Action("clear-cart")
    ControllerResult clear(ControllerContext context) {
        return apply(context, cart.clear()).setScenario("cart.lineId", "");
    }

    @Action("go-checkout")
    ControllerResult checkout(ControllerContext context) {
        if (cart.read(context.scenarioContext()).isEmpty()) {
            return ControllerResult.fail("Корзина пуста");
        }
        return context.call("checkout").toResult();
    }

    private ControllerResult apply(ControllerContext context, CartService.CartSnapshot next) {
        return context.stay()
                .setSession(cart.globalPatch(next))
                .setScenario("cart.summary", next.summary());
    }

    private static String requireLine(ControllerContext context) {
        String lineId = context.getString("cart.lineId");
        if (lineId == null || lineId.isBlank()) {
            return null;
        }
        return lineId;
    }
}
