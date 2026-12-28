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
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.dsl.ResolvableText;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@ScenarioController(id = "checkout")
@ScenarioDescriptor("classpath:/scenarios/scenario-checkout.yaml")
public class CheckoutScenarioController {

    private static final AtomicLong ORDERS = new AtomicLong(1000);

    private final CartService cart;

    public CheckoutScenarioController(CartService cart) {
        this.cart = cart;
    }

    @OnStepEnter("note")
    ControllerResult note(ControllerContext context) {
        CartService.CartSnapshot snapshot = cart.read(context.scenarioContext());
        return context.stay()
                .setScenario(Map.of(
                        "cart.summary", snapshot.summary(),
                        "cart.total", snapshot.total()));
    }

    @OnStepEnter("confirm")
    ControllerResult confirm(ControllerContext context) {
        CartService.CartSnapshot snapshot = cart.read(context.scenarioContext());
        String note = context.getString("order.note");
        if (note == null || note.isBlank()) {
            note = "—";
        }
        return context.stay()
                .setScenario(Map.of(
                        "cart.summary", snapshot.summary(),
                        "cart.total", snapshot.total(),
                        "order.note", note));
    }

    @OnStepEnter("done")
    ControllerResult done(ControllerContext context) {
        return context.stay();
    }

    @Action("skip-note")
    ControllerResult skipNote() {
        return ControllerResult.gotoStep("confirm").setScenario("order.note", "—");
    }

    @Action("place-order")
    ControllerResult placeOrder(ControllerContext context) {
        CartService.CartSnapshot snapshot = cart.read(context.scenarioContext());
        if (snapshot.isEmpty()) {
            return ControllerResult.fail("Корзина пуста");
        }
        String orderId = "L-" + ORDERS.incrementAndGet();
        String note = context.getString("order.note");
        System.out.println("order " + orderId + " total=" + snapshot.total() + " note=" + note);
        System.out.println(snapshot.summary());
        CartService.CartSnapshot empty = cart.clear();
        return ControllerResult.gotoStep("done")
                .setSession(cart.globalPatch(empty))
                .setSession("order.id", orderId)
                .setSession("order.total", snapshot.total())
                .setSession("order.note", note == null ? "—" : note)
                .setScenario("order.id", orderId)
                .setScenario("order.total", snapshot.total())
                .withToast(Toast.success(ResolvableText.literal("Заказ принят")).inline());
    }
}
