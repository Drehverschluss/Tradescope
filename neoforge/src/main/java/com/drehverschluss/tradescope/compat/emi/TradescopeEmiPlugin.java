package com.drehverschluss.tradescope.compat.emi;

import com.drehverschluss.tradescope.TradescopeNeoForgeClient;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.gambler.GamblerShop;
import com.drehverschluss.tradescope.stall.Stalls;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.widget.Bounds;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.stack.Comparison;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import net.minecraft.world.item.ItemStack;

/** Only loaded by EMI itself. The same as for JEI: the item under the mouse for the recipe keys, and items dragged from the list. */
@EmiEntrypoint
public class TradescopeEmiPlugin implements EmiPlugin {
    /** The last item of a window. As long as it is the same, EMI has to get the same object, or it believes that it is being dragged. */
    private static ItemStack shown = ItemStack.EMPTY;
    private static EmiStack answer = EmiStack.EMPTY;

    @Override
    public void register(EmiRegistry registry) {
        registry.addGenericStackProvider((screen, x, y) -> {
            ItemStack stack = screen instanceof ItemWindow<?> window ? window.shownItemAt(x, y).map(ItemWindow.ShownItem::stack).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
            if (stack.isEmpty()) return EmiStackInteraction.EMPTY;
            if (!ItemStack.matches(stack, shown)) {
                shown = stack.copy();
                answer = EmiStack.of(shown);
            }
            return new EmiStackInteraction(answer, null, false); // a click on it belongs to the window
        });
        registry.addGenericDragDropHandler((screen, dragged, x, y) -> isFromList(dragged) && screen instanceof ItemTargetScreen window && ItemLists.drop(window, EmiList.item(dragged), x, y));
        registry.addGenericExclusionArea((screen, areas) -> TradescopeNeoForgeClient.message(screen).ifPresent(area -> areas.accept(new Bounds(area.getX(), area.getY(), area.getWidth(), area.getHeight()))));
        registry.setDefaultComparison(Stalls.item, Comparison.compareData(stack -> GamblerShop.kind(stack.getItemStack()))); // the one of the gambler has a recipe of its own
        ItemLists.add(new EmiList());
    }

    /** With EMI everything that has recipes can be dragged, also what is in the window already. */
    static boolean isFromList(EmiIngredient dragged) {
        return dragged != answer;
    }
}
