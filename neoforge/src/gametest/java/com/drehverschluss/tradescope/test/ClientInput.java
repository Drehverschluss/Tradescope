package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.client.screen.ItemWindow;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.client.style.Styles;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.neoforged.neoforge.client.ClientHooks;
import org.lwjgl.glfw.GLFW;

/** Mouse and keys of the tests, the same way the game gets them from the real ones. Client only. */
public final class ClientInput {
    /** The real mouse and the real keyboard are ignored from now on. */
    public static boolean active;
    /** Input of the test itself. */
    private static boolean acting;
    public static final Set<Integer> HELD = new HashSet<>();
    /** Container packets and packets of mods sent since the last {@link #watch}. */
    private static final List<String> SENT = new ArrayList<>();
    private static int pressed = -1;
    /** Hints drawn so far. */
    public static int hints;
    /** "Press T to enable the trash slot for this screen!" comes once for a few seconds, whatever is under the mouse. */
    public static boolean isTipOfTrashSlot(List<?> lines) {
        return lines.getFirst() instanceof net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip text && Mods.text(text).contains("trash slot");
    }

    /** The parts of the last one. */
    public static List<?> lastHint = List.of();
    /** Its place on the screen without the frame: x, y, width, height. */
    public static int[] lastBox;

    private ClientInput() {}

    public static boolean ignoresReal() {
        return active && !acting;
    }

    private static void act(Runnable input) {
        acting = true;
        try {
            input.run();
        } finally {
            acting = false;
        }
    }

    public static void sent(Packet<?> packet) {
        String name = packet instanceof ServerboundCustomPayloadPacket payload ? payload.payload().type().id().toString() : packet.getClass().getSimpleName();
        if (name.contains(":") || name.contains("Container") || name.contains("Creative") || name.contains("Trade") || name.contains("PlayerAction")) SENT.add(name);
    }

    static void watch() {
        SENT.clear();
    }

    static List<String> sent() {
        return List.copyOf(SENT);
    }

    static void hold(int... keys) {
        HELD.clear();
        for (int key : keys) HELD.add(key);
    }

    /** Moves the pointer; relative to the window if a container window is open. The trade window starts inside the frame of its style. */
    static void move(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        double scale = minecraft.getWindow().getGuiScale();
        double left = x + 0.5, top = y + 0.5;
        if (minecraft.screen instanceof ItemWindow<?> screen) {
            left += (int) Mods.get(screen, "left");
            top += (int) Mods.get(screen, "top");
        } else if (minecraft.screen instanceof AbstractContainerScreen<?> screen) {
            left += screen.getGuiLeft();
            top += screen.getGuiTop();
        }
        Mods.set(minecraft.mouseHandler, MouseHandler.class, "xpos", left * scale);
        Mods.set(minecraft.mouseHandler, MouseHandler.class, "ypos", top * scale);
        if (pressed >= 0 && minecraft.screen != null) { // what MouseHandler.handleAccumulatedMovement does while a button is down
            minecraft.screen.mouseMoved(left, top);
            if (Mods.loaded("emi")) Mods.call(Mods.type("dev.emi.emi.screen.EmiScreenManager"), "mouseDragged", left, top, pressed, 1.0, 1.0); // its mixin sits in that method
            if (!ClientHooks.onScreenMouseDragPre(minecraft.screen, left, top, pressed, 1, 1) && !minecraft.screen.mouseDragged(left, top, pressed, 1, 1)) {
                ClientHooks.onScreenMouseDragPost(minecraft.screen, left, top, pressed, 1, 1);
            }
        }
    }

    private static int modifiers() {
        return (HELD.contains(GLFW.GLFW_KEY_LEFT_SHIFT) ? GLFW.GLFW_MOD_SHIFT : 0) | (HELD.contains(GLFW.GLFW_KEY_LEFT_CONTROL) ? GLFW.GLFW_MOD_CONTROL : 0) | (HELD.contains(GLFW.GLFW_KEY_LEFT_ALT) ? GLFW.GLFW_MOD_ALT : 0);
    }

    static void button(int button, boolean down) {
        pressed = down ? button : -1;
        Minecraft minecraft = Minecraft.getInstance();
        act(() -> Mods.call(minecraft.mouseHandler, "onPress", minecraft.getWindow().getWindow(), button, down ? 1 : 0, modifiers()));
    }

    static void click(int button) {
        button(button, true);
        button(button, false);
    }

    static void wheel(double notches) {
        Minecraft minecraft = Minecraft.getInstance();
        act(() -> Mods.call(minecraft.mouseHandler, "onScroll", minecraft.getWindow().getWindow(), 0.0, notches));
    }

    static void key(int key) {
        Minecraft minecraft = Minecraft.getInstance();
        long window = minecraft.getWindow().getWindow();
        act(() -> {
            minecraft.keyboardHandler.keyPress(window, key, GLFW.glfwGetKeyScancode(key), InputConstants.PRESS, modifiers());
            minecraft.keyboardHandler.keyPress(window, key, GLFW.glfwGetKeyScancode(key), InputConstants.RELEASE, modifiers());
        });
    }

    /** Letters and digits for a text field. */
    static void type(String text) {
        Minecraft minecraft = Minecraft.getInstance();
        act(() -> { for (char c : text.toCharArray()) Mods.call(minecraft.keyboardHandler, "charTyped", minecraft.getWindow().getWindow(), (int) c, 0); });
    }

    // ---------------------------------------------------------------- places in the trade window

    /** The height of the trade window and the editor without the frame. */
    static int height() {
        return Styles.showsHotbar() ? 208 : 186;
    }

    /** Middle of a slot of the inventory, 0 to 35. */
    static int[] slot(int slot) {
        if (slot < 9) return new int[] {119 + slot * 18, 193};
        return new int[] {119 + (slot - 9) % 9 * 18, 135 + (slot - 9) / 9 * 18};
    }

    static int[] given(int place) {
        return new int[] {119 + place % 4 * 18, 41 + place / 4 * 18};
    }

    static int[] received(int place) {
        return new int[] {209 + place % 4 * 18, 41 + place / 4 * 18};
    }

    /** Middle of the item of an offer; the list scrolls there. */
    static int[] offer(int index) {
        TradeScreen screen = (TradeScreen) Minecraft.getInstance().screen;
        Object list = Mods.get(screen, "list");
        for (Object row : (List<?>) Mods.call(list, "rows")) {
            if ((int) Mods.call(row, "offer") != index) continue;
            int y = (int) Mods.call(row, "y"), scroll = (int) Mods.call(list, "scroll");
            if (y - scroll < 34 || y - scroll + 18 > height() - 7) Mods.call(list, "scrollTo", y - 100);
            return new int[] {17, y + 9 - (int) Mods.call(list, "scroll")};
        }
        throw new IllegalStateException("offer " + index + " is not in the list");
    }
}
