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
import online.digitilius.loom.cafe.menu.MenuCatalog;
import online.digitilius.loom.cafe.menu.MenuItem;
import online.digitilius.loom.engine.annotation.Action;
import online.digitilius.loom.engine.annotation.OnStepEnter;
import online.digitilius.loom.engine.annotation.ScenarioController;
import online.digitilius.loom.engine.annotation.ScenarioDescriptor;
import online.digitilius.loom.engine.controller.ControllerContext;
import online.digitilius.loom.engine.controller.ControllerResult;
import online.digitilius.loom.engine.model.Toast;
import online.digitilius.loom.engine.model.dsl.ResolvableText;

import java.util.Map;

@ScenarioController(id = "item")
@ScenarioDescriptor("classpath:/scenarios/scenario-item.yaml")
public class ItemScenarioController {

    private final MenuCatalog catalog;
    private final CartService cart;

    public ItemScenarioController(MenuCatalog catalog, CartService cart) {
        this.catalog = catalog;
        this.cart = cart;
    }

    @OnStepEnter("qty")
    ControllerResult show(ControllerContext context) {
        MenuItem item = catalog.find(context.getString("order.itemId")).orElse(null);
        if (item == null) {
            return ControllerResult.fail("Позиция не найдена");
        }
        return context.stay()
                .setScenario(Map.of(
                        "item.title", item.title(),
                        "item.price", item.price(),
                        "item.description", item.description()));
    }

    @Action("add-line")
    ControllerResult addLine(ControllerContext context) {
        String itemId = context.getString("order.itemId");
        if (catalog.find(itemId).isEmpty()) {
            return ControllerResult.fail("Позиция не найдена");
        }
        long qty = readQty(context.get("order.qty"));
        CartService.CartSnapshot next = cart.add(cart.read(context.scenarioContext()), itemId, qty);
        return ControllerResult.exit()
                .setSession(cart.globalPatch(next))
                .withToast(Toast.success(ResolvableText.literal("Добавлено в корзину")).inline());
    }

    private static long readQty(Object raw) {
        if (raw instanceof Number number) {
            return number.longValue();
        }
        if (raw == null) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.toString().trim());
        } catch (NumberFormatException ex) {
            return 0L;
        }
    }
}
