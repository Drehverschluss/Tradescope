package com.drehverschluss.tradescope.compat.rei;

import com.drehverschluss.tradescope.client.ClientGamblerShop;
import com.drehverschluss.tradescope.gambler.GamblerCommand;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import me.shedaniel.rei.api.client.registry.entry.EntryRegistry;
import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.TradescopeNeoForgeClient;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.gambler.GamblerShop;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.stall.Stalls;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.drag.DraggableStack;
import me.shedaniel.rei.api.client.gui.drag.DraggableStackVisitor;
import me.shedaniel.rei.api.client.gui.drag.DraggedAcceptorResult;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.api.client.registry.screen.FocusedStackProvider;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.entry.comparison.ItemComparatorRegistry;
import me.shedaniel.rei.api.common.entry.type.VanillaEntryTypes;
import me.shedaniel.rei.forge.REIPluginClient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** Only loaded by REI itself. The same as for JEI: the item under the mouse for the recipe keys, and items dragged from the list. */
@REIPluginClient
public class TradescopeReiPlugin implements REIClientPlugin {
    /** Every kind of mystery goods is an entry of its own in the list. */
    @Override
    public void registerItemComparators(ItemComparatorRegistry registry) {
        registry.registerComponents(Mystery.item);
        registry.register((context, stack) -> GamblerShop.kind(stack).hashCode(), Stalls.item); // the one of the gambler has a recipe of its own
    }

    /** REI shows every item there is, also what is in no tab of the creative inventory. Coins nobody can use do not belong there, and neither does a gambler who never comes. */
    @Override
    public void registerEntries(EntryRegistry registry) {
        List<ItemStack> shown = Coins.shown();
        registry.removeEntryIf(entry -> entry.getValue() instanceof ItemStack stack && Coins.isOwn(stack) && shown.stream().noneMatch(coin -> stack.is(coin.getItem())));
        if (!ClientGamblerShop.comes()) registry.removeEntryIf(entry -> entry.getValue() instanceof ItemStack stack && stack.is(GamblerCommand.egg));
    }

    @Override
    public void registerScreens(ScreenRegistry registry) {
        registry.registerDraggableStackVisitor(new DraggableStackVisitor<Screen>() {
            @Override
            public <R extends Screen> boolean isHandingScreen(R screen) {
                return screen instanceof ItemTargetScreen;
            }

            /**
             * The mouse counts: the item that REI draws lags behind. The places light up in the window, like for items from the inventory.
             * Not "consumed": REI would take a favorite out of its list then.
             */
            @Override
            public DraggedAcceptorResult acceptDraggedStack(DraggingContext<Screen> context, DraggableStack dragged) {
                return context.getScreen() instanceof ItemTargetScreen window && ItemLists.drop(window, ReiList.item(dragged.getStack()), ItemLists.mouseX(), ItemLists.mouseY())
                    ? DraggedAcceptorResult.ACCEPTED : DraggedAcceptorResult.PASS;
            }
        });
        try {
            registry.registerFocusedStack(focusedStack());
        } catch (ReflectiveOperationException e) {
            Constants.LOG.warn("The recipe keys of REI do not work in the trade window with this version: {}", e.toString());
        }
        ItemLists.add(new ReiList());
    }

    /** The list makes room for the message about the own stalls. */
    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        zones.register(AbstractContainerScreen.class, screen -> TradescopeNeoForgeClient.message(screen).map(area -> new Rectangle(area.getX(), area.getY(), area.getWidth(), area.getHeight())).stream().toList());
    }

    /** The answer has to be an object of Architectury, on which Tradescope never depends. REI brings it along, so it is only looked up here. */
    private static FocusedStackProvider focusedStack() throws ReflectiveOperationException {
        Class<?> result = Class.forName("dev.architectury.event.CompoundEventResult");
        Method found = result.getMethod("interruptTrue", Object.class), nothing = result.getMethod("pass");
        InvocationHandler provider = (proxy, method, args) -> switch (method.getName()) {
            case "provide" -> {
                var shown = args[0] instanceof ItemWindow<?> window ? window.shownItemAt(ItemLists.mouseX(), ItemLists.mouseY()).orElse(null) : null;
                yield shown == null ? nothing.invoke(null) : found.invoke(null, EntryStack.of(VanillaEntryTypes.ITEM, shown.stack().copy()));
            }
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> "Tradescope";
            default -> InvocationHandler.invokeDefault(proxy, method, args);
        };
        return (FocusedStackProvider) Proxy.newProxyInstance(TradescopeReiPlugin.class.getClassLoader(), new Class<?>[] {FocusedStackProvider.class}, provider);
    }
}
