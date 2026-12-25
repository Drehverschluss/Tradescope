package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm.Spark;
import com.drehverschluss.tradescope.stall.StallSpace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Flames above the fire of a stall, sparks at its end rods and drops of falling lava: few of them, only near, and without a sound. The game itself leaves some or all out if the
 * player wants fewer particles. All of it is only to look at.
 */
public final class StallSparks {
    private static final double DISTANCE = 20;

    private StallSparks() {}

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.isPaused() || !minecraft.level.tickRateManager().runsNormally()) return;
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        StallLooks.forEach((main, stall) -> {
            if (stall.hidden() || stall.sparks().isEmpty() || stall.look().data().light() == StallData.Light.OFF || main.distToCenterSqr(eye) > DISTANCE * DISTANCE) return;
            for (Spark spark : stall.sparks()) fly(minecraft.level, spark.kind(), StallSpace.toWorld(stall.facing(), spark.at().x, spark.at().y, spark.at().z).add(Vec3.atLowerCornerOf(main)), minecraft.level.random);
        });
    }

    /** The chances are for one of 20 ticks in a second. */
    private static void fly(ClientLevel level, Spark.Kind kind, Vec3 at, RandomSource random) {
        float chance = random.nextFloat();
        switch (kind) {
            case FLAME, SOUL_FLAME -> {
                Vec3 from = at.add(beside(random, 0.16), random.nextFloat() * 0.15, beside(random, 0.16));
                if (chance < 0.07F) level.addParticle(kind == Spark.Kind.FLAME ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME, from.x, from.y, from.z, 0, 0.01, 0);
                else if (chance < 0.12F) level.addParticle(ParticleTypes.SMOKE, from.x, from.y + 0.35, from.z, 0, 0.01, 0);
            }
            case END_ROD -> {
                if (chance < 0.03F) level.addParticle(ParticleTypes.END_ROD, at.x + beside(random, 0.12), at.y + beside(random, 0.35), at.z + beside(random, 0.12), random.nextGaussian() * 0.005, random.nextGaussian() * 0.005, random.nextGaussian() * 0.005);
            }
            case LAVA -> {
                if (chance < 0.02F) level.addParticle(ParticleTypes.FALLING_LAVA, at.x + beside(random, 0.2), at.y - random.nextFloat() * 0.4, at.z + beside(random, 0.2), 0, 0, 0);
            }
        }
    }

    private static double beside(RandomSource random, double most) {
        return (random.nextDouble() * 2 - 1) * most;
    }
}
