package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.network.MysteryNews;
import com.drehverschluss.tradescope.network.MysteryRevealed;
import com.drehverschluss.tradescope.network.MysteryRevealed.Shown;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** What a player sees and hears of mystery goods: a short light in the slot and a sound. The item is there at once, nothing waits for either of them. */
public final class ClientMystery {
    private static final int MILLIS = 900;
    /** For an ordinary, a good and one of the best finds. */
    private static final int[] COLORS = {0xE8E0FF, 0x7FF0FF, 0xFFCE46};

    private record Light(long since, int grade) {}

    /** By slot of the inventory. */
    private static final Map<Integer, Light> LIGHTS = new HashMap<>();
    /** What was found while the present window was open, by slot. No trader takes it, but the player shall see it well. */
    private static final Map<Integer, ItemStack> FRESH = new HashMap<>();
    private static java.lang.ref.WeakReference<AbstractContainerMenu> menu = new java.lang.ref.WeakReference<>(null);

    private ClientMystery() {}

    public static void clear() {
        LIGHTS.clear();
        FRESH.clear();
    }

    /** Has this just come out of mystery goods? */
    public static boolean isFresh(int slot, ItemStack stack) {
        var player = Minecraft.getInstance().player;
        return !FRESH.isEmpty() && player != null && player.containerMenu == menu.get() && FRESH.containsKey(slot) && ItemStack.isSameItemSameComponents(FRESH.get(slot), stack);
    }

    static void receive(MysteryNews news) {
        if (ClientServices.CLIENT.mysteryNews()) Minecraft.getInstance().gui.getChat().addMessage(news.line());
    }

    static void receive(MysteryRevealed revealed) {
        long now = Util.getMillis();
        int best = 0;
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        if (player.containerMenu != menu.get()) FRESH.clear();
        menu = new java.lang.ref.WeakReference<>(player.containerMenu);
        for (Shown one : revealed.items()) {
            LIGHTS.put(one.slot(), new Light(now, Math.clamp(one.grade(), 0, COLORS.length - 1)));
            best = Math.max(best, one.grade());
            FRESH.put(one.slot(), player.getInventory().getItem(one.slot()).copy());
        }
        opened(best); // once, however many there are
    }

    // ---------------------------------------------------------------- sounds, all of them those of the game

    private static void play(SoundEvent sound, float pitch, float volume, int delay) {
        SimpleSoundInstance instance = SimpleSoundInstance.forUI(sound, pitch, volume);
        if (delay == 0) Minecraft.getInstance().getSoundManager().play(instance);
        else Minecraft.getInstance().getSoundManager().playDelayed(instance, delay);
    }

    /** Like a key in a vault. */
    public static void bought() {
        if (!ClientServices.CLIENT.mysterySound()) return;
        play(SoundEvents.VAULT_INSERT_ITEM, 1, 0.7F, 0);
        play(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.4F, 0.5F, 1);
    }

    /** The better the find, the nicer it sounds. */
    private static void opened(int grade) {
        if (!ClientServices.CLIENT.mysterySound()) return;
        play(SoundEvents.VAULT_EJECT_ITEM, 1, 0.6F, 3);
        if (grade <= 0) return;
        float[] notes = grade == 1 ? new float[] {1, 1.26F, 1.5F} : new float[] {0.75F, 1, 1.26F, 1.5F, 2};
        for (int i = 0; i < notes.length; i++) {
            play(SoundEvents.NOTE_BLOCK_BELL.value(), notes[i], 0.5F, 4 + 2 * i);
            play(SoundEvents.AMETHYST_BLOCK_CHIME, notes[i], 0.8F, 4 + 2 * i);
        }
        if (grade >= 2) play(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1, 0.8F, 8);
    }

    // ---------------------------------------------------------------- light

    /** In front of the items of any window that shows the own inventory. The origin is the corner of the window. */
    public static void draw(GuiGraphics graphics, AbstractContainerMenu menu) {
        if (LIGHTS.isEmpty()) return;
        long now = Util.getMillis();
        LIGHTS.values().removeIf(light -> now - light.since >= MILLIS);
        if (LIGHTS.isEmpty() || Minecraft.getInstance().player == null) return;
        for (Slot slot : menu.slots) {
            Light light = slot.container == Minecraft.getInstance().player.getInventory() ? LIGHTS.get(slot.getContainerSlot()) : null;
            if (light == null || slot.x < 0) continue;
            float left = 1 - (now - light.since) / (float) MILLIS;
            int color = COLORS[light.grade], strong = (int) (255 * left) << 24 | color, soft = (int) (110 * left * left) << 24 | color;
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 360); // over the item and its number
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, soft);
            graphics.renderOutline(slot.x - 1, slot.y - 1, 18, 18, strong);
            graphics.pose().popPose();
        }
    }

    /** Slots that shine right now, only for tests. */
    static List<Integer> lights() {
        return List.copyOf(LIGHTS.keySet());
    }
}
