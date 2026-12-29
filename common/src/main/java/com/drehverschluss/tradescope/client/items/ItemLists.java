package com.drehverschluss.tradescope.client.items;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * Mods that show a list of all items next to a window (JEI, REI, EMI). Dragging from the list is their own way and ends in
 * {@link #drop}. Only what would make a real item is caught before they see it: while a window for patterns is open, such a click
 * gives a pattern instead.
 */
public final class ItemLists {
    /** One of these mods. If anything in here fails, only this mod is not connected any more. */
    public interface ItemList {
        /** What players call the mod. */
        String name();

        /** Can the list be seen right now? Every one of these mods has a key that hides it. */
        boolean isShown();

        /** What is under the mouse in the list or the bookmarks: null for nothing, empty for something that is no item. */
        @Nullable
        ItemStack at(double mouseX, double mouseY);

        /** How many real items a click with this button would make, 0 if it would do something else. */
        int gives(int button);

        /** Is this the mode in which a click makes real items? With something in the hand it deletes that then. */
        boolean isCheating();

        /** Would a number key put a real item into the hotbar? */
        boolean givesWithKeys();

        /** Does the keyboard belong to the search of the list? */
        boolean isTyping();

        /** Escape while typing: leaves the search if the mod does not do that itself. True if it has. */
        default boolean leaveSearch() {
            return false;
        }

        /** Is an item from the list on its way to a window? The window shows where it fits. */
        boolean isDragging();

        /** The creative inventory has other items now. The list was made when the world was joined and does not notice by itself. */
        default void changed(List<ItemStack> gone, List<ItemStack> added) {}
    }

    /** Every window that is an {@link ItemTargetScreen}, for mods that want to know the classes in advance. */
    public static final List<Class<? extends AbstractContainerScreen<?>>> WINDOWS = List.of(EditorScreen.class, StallScreen.class, MysteryScreen.class);
    private static final int NONE = -1;
    private static final double FAR_AWAY = -100_000;
    private static final List<ItemList> LISTS = new ArrayList<>();
    private static WeakReference<ItemTargetScreen> opened = new WeakReference<>(null);
    /** The button nobody else has seen going down, so nobody may see it going up. */
    private static int caught = NONE;
    /** Where the mouse really is while a click ends somewhere else. */
    @Nullable
    private static double[] moved;

    private ItemLists() {}

    /** The mods start again with every world, the last one counts. */
    public static void add(ItemList list) {
        LISTS.removeIf(other -> other.getClass() == list.getClass());
        LISTS.add(list);
    }

    public static boolean isEmpty() {
        return LISTS.isEmpty();
    }

    /** The mod whose list can be seen, or if all of them are hidden the first one that is there. Null without such a mod. */
    @Nullable
    public static String name() {
        for (ItemList list : List.copyOf(LISTS)) if (ask(list, ItemList::isShown, false)) return list.name();
        return LISTS.isEmpty() ? null : LISTS.getFirst().name();
    }

    /** Tells every list what is new. If one cannot do that, only its list is old until the world is joined again. */
    public static void changed(List<ItemStack> before, List<ItemStack> now) {
        List<ItemStack> gone = before.stream().filter(stack -> now.stream().noneMatch(other -> ItemStack.matches(stack, other))).toList(), added = now.stream().filter(stack -> before.stream().noneMatch(other -> ItemStack.matches(stack, other))).toList();
        if (gone.isEmpty() && added.isEmpty()) return;
        for (ItemList list : List.copyOf(LISTS)) {
            try {
                list.changed(gone, added);
            } catch (RuntimeException | LinkageError e) {
                Constants.LOG.warn("{} cannot show new mystery goods before the world is joined again: {}", list.getClass().getSimpleName(), e.toString());
            }
        }
    }

    /** Call whenever a window for patterns is in front. */
    public static void opened(ItemTargetScreen screen) {
        opened = new WeakReference<>(screen);
    }

    private static <T> T ask(ItemList list, Function<ItemList, T> question, T otherwise) {
        try {
            return question.apply(list);
        } catch (RuntimeException | LinkageError e) {
            LISTS.remove(list);
            Constants.LOG.warn("The connection to {} does not work with its version: {}", list.getClass().getSimpleName(), e.toString());
            return otherwise;
        }
    }

    private static boolean any(Function<ItemList, Boolean> question) {
        for (ItemList list : List.copyOf(LISTS)) if (ask(list, question, false)) return true;
        return false;
    }

    public static boolean isTyping() {
        return any(ItemList::isTyping);
    }

    public static boolean isDragging() {
        return any(ItemList::isDragging);
    }

    /** Lets go of an item from a list. False if there is no place for it. */
    public static boolean drop(ItemTargetScreen screen, ItemStack stack, double mouseX, double mouseY) {
        if (stack.isEmpty() || screen.isHolding()) return false;
        for (ItemTarget target : screen.itemTargets()) {
            if (!target.contains(mouseX, mouseY)) continue;
            target.acceptor().put(stack.copy(), ItemTarget.Amount.LISTED);
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- no real items

    /** The window for patterns the player is in, also if recipes are in front of it. */
    @Nullable
    private static ItemTargetScreen window() {
        if (Minecraft.getInstance().screen instanceof ItemTargetScreen screen) return screen;
        ItemTargetScreen screen = opened.get();
        return screen != null && screen.isBehind() ? screen : null;
    }

    public static double mouseX() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.mouseHandler.xpos() * minecraft.getWindow().getGuiScaledWidth() / minecraft.getWindow().getScreenWidth();
    }

    public static double mouseY() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.mouseHandler.ypos() * minecraft.getWindow().getGuiScaledHeight() / minecraft.getWindow().getScreenHeight();
    }

    /** Before anyone else sees the button. True if nobody else may see it. */
    public static boolean mousePressed(int button) {
        caught = NONE;
        ItemTargetScreen window = window();
        if (window == null || Minecraft.getInstance().getOverlay() != null) return false;
        double x = mouseX(), y = mouseY();
        for (ItemList list : List.copyOf(LISTS)) {
            ItemStack stack = ask(list, one -> one.at(x, y), null);
            if (stack == null) continue;
            int count = ask(list, one -> one.gives(button), 0);
            boolean behind = window.isBehind();
            if (window.hasItemInHand() && ask(list, ItemList::isCheating, true)) { // neither more of it nor none of it any more
                caught = button;
                if (!behind) window.hold(ItemStack.EMPTY, x, y, button);
                return true;
            }
            if (count == 0 && (behind || !window.isHolding())) return false;
            caught = button;
            if (!behind) window.hold(window.isHolding() ? ItemStack.EMPTY : stack.copyWithCount(Math.min(count, stack.getMaxStackSize())), x, y, button);
            return true;
        }
        return false;
    }

    /**
     * REI and EMI only decide when the button is let go, with the keys that are held then. So a click that began as a harmless one
     * could still make an item. For everyone else it ends far away from the list; {@link #mouseDone} puts the mouse back.
     */
    public static boolean mouseReleased(int button) {
        if (caught == button) {
            caught = NONE;
            if (Minecraft.getInstance().screen instanceof ItemTargetScreen) Minecraft.getInstance().screen.mouseReleased(mouseX(), mouseY(), button);
            return true;
        }
        if (window() == null) return false;
        double x = mouseX(), y = mouseY();
        if (!any(list -> list.gives(button) > 0 && list.at(x, y) != null)) return false;
        MouseHandler mouse = Minecraft.getInstance().mouseHandler;
        moved = new double[] {mouse.xpos, mouse.ypos};
        mouse.xpos = mouse.ypos = FAR_AWAY;
        return false;
    }

    public static void mouseDone() {
        if (moved == null) return;
        MouseHandler mouse = Minecraft.getInstance().mouseHandler;
        mouse.xpos = moved[0];
        mouse.ypos = moved[1];
        moved = null;
    }

    /** The same for a number key: the window gets it instead. And Escape in the search of a list never closes the window. */
    public static boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Minecraft minecraft = Minecraft.getInstance();
        ItemTargetScreen window = window();
        if (window == null) return false;
        if (isTyping()) return keyCode == GLFW.GLFW_KEY_ESCAPE && any(list -> list.isTyping() && list.leaveSearch());
        boolean number = false;
        for (var key : minecraft.options.keyHotbarSlots) number |= key.matches(keyCode, scanCode);
        if (!number || !any(list -> list.givesWithKeys() && list.at(mouseX(), mouseY()) != null)) return false;
        if (!window.isBehind()) minecraft.screen.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }
}
