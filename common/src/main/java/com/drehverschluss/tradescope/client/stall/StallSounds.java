package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.look.motion.Motion;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What a clicked part of a stall sounds like: every sound at its second, quiet and only nearby. On the clock of the stalls, so it waits while the game is paused. */
final class StallSounds {
    private static final double HEARD = 16;
    private static final float VOLUME = 0.5F;

    private record Waiting(Level level, Vec3 at, StallEntity stall, String control, double due, ResourceLocation sound) {}

    private static final List<Waiting> WAITING = new ArrayList<>();

    private StallSounds() {}

    /** Clicked again: what has not been heard yet of the last time is left out. */
    static void play(StallEntity stall, String control, List<Motion.Sound> sounds, double now) {
        WAITING.removeIf(one -> one.stall == stall && one.control.equals(control));
        StallForm.Control place = stall.tier().controls().get(control);
        if (sounds.isEmpty() || place == null || place.boxes().isEmpty()) return;
        List<Double> box = place.boxes().getFirst();
        Vec3 at = StallSpace.toWorld(stall.facing(), (box.get(0) + box.get(3)) / 2, (box.get(1) + box.get(4)) / 2, (box.get(2) + box.get(5)) / 2).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
        for (Motion.Sound sound : sounds) WAITING.add(new Waiting(stall.getLevel(), at, stall, control, now + sound.at(), sound.sound()));
        tick(now);
    }

    static void tick(double now) {
        if (WAITING.isEmpty()) return;
        Level level = Minecraft.getInstance().level;
        WAITING.removeIf(one -> one.level != level);
        for (Waiting one : List.copyOf(WAITING)) if (now >= one.due - 1e-6) {
            WAITING.remove(one);
            SoundEvent sound = sound(one.sound);
            if (sound != null && one.at.closerThan(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), HEARD)) level.playLocalSound(one.at.x, one.at.y, one.at.z, sound, SoundSource.BLOCKS, VOLUME, 1, false);
        }
    }

    /** Null: its mod or pack is not there, so nothing is heard and nothing is said. */
    @Nullable
    private static SoundEvent sound(ResourceLocation id) {
        if (Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) return null;
        return BuiltInRegistries.SOUND_EVENT.getOptional(id).orElseGet(() -> SoundEvent.createVariableRangeEvent(id));
    }
}
