package com.drehverschluss.tradescope.client.items;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.item.ItemStack;

/**
 * A place of a window an item can be put into as a pattern: it is copied, nothing is ever used up.
 *
 * @param x      on the screen, like the other three
 * @param filled there is something in it already, it would be replaced
 */
public record ItemTarget(int x, int y, int width, int height, boolean filled, Acceptor acceptor) {
    private static final int GLOW = 0xFFFFD678, GLOW_FILL = 0x32FFD678, GLOW_WEAK = 0xFFB08054, GLOW_FILLED = 0x80B08054;

    public enum Amount {
        /** The whole stack. */
        ALL,
        /** A single one, or one more if the same item is in there already. */
        ONE,
        /** From a list of all items: a single one there only means the item, so what is replaced keeps its number. */
        LISTED
    }

    @FunctionalInterface
    public interface Acceptor {
        void put(ItemStack stack, Amount amount);
    }

    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    /** What is in a place afterwards. */
    public static ItemStack put(ItemStack before, ItemStack stack, Amount amount) {
        int count = switch (amount) {
            case ALL -> stack.getCount();
            case ONE -> ItemStack.isSameItemSameComponents(before, stack) ? before.getCount() + 1 : 1;
            case LISTED -> stack.getCount() == 1 && !before.isEmpty() ? before.getCount() : stack.getCount();
        };
        return stack.copyWithCount(Math.min(stack.getMaxStackSize(), count));
    }

    /** Shows where the item at the mouse pointer fits, in coordinates of the screen. Without depth, or it would hide an item that another mod draws later. */
    public static void glow(GuiGraphics graphics, List<ItemTarget> targets, double mouseX, double mouseY) {
        for (ItemTarget target : targets) {
            boolean hovered = target.contains(mouseX, mouseY);
            int left = target.x, top = target.y, right = left + target.width, bottom = top + target.height, color = hovered ? GLOW : target.filled ? GLOW_FILLED : GLOW_WEAK;
            RenderType type = RenderType.guiOverlay();
            graphics.fill(type, left, top, right, top + 1, color);
            graphics.fill(type, left, bottom - 1, right, bottom, color);
            graphics.fill(type, left, top + 1, left + 1, bottom - 1, color);
            graphics.fill(type, right - 1, top + 1, right, bottom - 1, color);
            if (hovered) graphics.fill(type, left + 1, top + 1, right - 1, bottom - 1, GLOW_FILL);
        }
    }
}
