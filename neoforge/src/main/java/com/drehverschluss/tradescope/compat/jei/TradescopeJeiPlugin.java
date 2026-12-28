package com.drehverschluss.tradescope.compat.jei;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.TradescopeNeoForgeClient;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.items.ItemTargetScreen;
import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.gambler.GamblerShop;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryData;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Only loaded by JEI itself. Tells JEI which item of a window is under the mouse, for the recipe keys, and where an item from its
 * list can be dropped.
 */
@JeiPlugin
public class TradescopeJeiPlugin implements IModPlugin {
    /** EMI shows its own list then and asks JEI for everything it knows, so each window would be there twice. */
    private static boolean isReplaced() {
        return Services.PLATFORM.isModLoaded("emi");
    }

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "jei_plugin");
    }

    /** Every kind of mystery goods is an entry of its own in the list. */
    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(Mystery.item, new ISubtypeInterpreter<ItemStack>() {
            @Override
            public Object getSubtypeData(ItemStack stack, UidContext context) {
                return stack.get(Mystery.DATA);
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                MysteryData data = stack.get(Mystery.DATA);
                return data == null ? "" : data.goods();
            }
        });
        // The shop of the gambler has a recipe of its own
        registration.registerSubtypeInterpreter(Stalls.item, new ISubtypeInterpreter<ItemStack>() {
            @Override
            public Object getSubtypeData(ItemStack stack, UidContext context) {
                return GamblerShop.kind(stack);
            }

            @Override
            public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                return GamblerShop.kind(stack);
            }
        });
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        if (!isReplaced()) ItemLists.add(new JeiList(runtime));
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) // one handler for the windows with all kinds of menus
    private static Class<ItemWindow<?>> windows() {
        return (Class) ItemWindow.class;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        if (isReplaced()) return;
        registration.addGlobalGuiHandler(new IGlobalGuiHandler() {
            /** The list makes room for the message about the own stalls. */
            @Override
            public Collection<Rect2i> getGuiExtraAreas() {
                return TradescopeNeoForgeClient.message(Minecraft.getInstance().screen).stream().toList();
            }
        });
        registration.addGuiContainerHandler(windows(), new IGuiContainerHandler<ItemWindow<?>>() {
            @Override
            public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(IClickableIngredientFactory factory, ItemWindow<?> screen, double mouseX, double mouseY) {
                return screen.shownItemAt(mouseX, mouseY)
                    .flatMap(shown -> factory.createBuilder(shown.stack()).buildWithArea(screen.getGuiLeft() + shown.x(), screen.getGuiTop() + shown.y(), 16, 16));
            }
        });
        for (Class<? extends AbstractContainerScreen<?>> window : ItemLists.WINDOWS) addDropping(registration, window);
    }

    private static <T extends Screen> void addDropping(IGuiHandlerRegistration registration, Class<T> window) {
        registration.addGhostIngredientHandler(window, new Dropping<>());
    }

    private static final class Dropping<T extends Screen> implements IGhostIngredientHandler<T> {
        /**
         * One place as large as the screen: where the item really goes is only decided when it is dropped. The list of the window may
         * have been scrolled until then, or a question may have come up.
         */
        @Override
        public <I> List<Target<I>> getTargetsTyped(T screen, ITypedIngredient<I> ingredient, boolean start) {
            if (!start || !(screen instanceof ItemTargetScreen window) || window.itemTargets().isEmpty() || ingredient.getIngredient(VanillaTypes.ITEM_STACK).isEmpty()) return List.of();
            JeiList.dragging = true;
            return List.of(new Target<>() {
                @Override
                public Rect2i getArea() {
                    return new Rect2i(0, 0, screen.width, screen.height);
                }

                @Override
                public void accept(I dropped) {
                    if (dropped instanceof ItemStack stack) ItemLists.drop(window, stack, ItemLists.mouseX(), ItemLists.mouseY());
                }
            });
        }

        @Override
        public void onComplete() {
            JeiList.dragging = false;
        }

        /** The window does it, like for items from the inventory. */
        @Override
        public boolean shouldHighlightTargets() {
            return false;
        }
    }
}
