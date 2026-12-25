package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallSpace;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * The smoke from the chimney of a stall, calm and always the same, no matter how far away it is. The smoke of campfires does not care for the particle setting and is seen
 * from everywhere, so both rules of the other particles are kept here.
 */
public final class StallSmoke {
    private static final double DISTANCE = 32;
    /** A little more than one puff a second. */
    private static final float CHANCE = 0.06F;
    /** A campfire is wider than a chimney. */
    private static final float SIZE = 0.6F;

    private StallSmoke() {}

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        ParticleStatus setting = minecraft.options.particles().get();
        if (minecraft.level == null || minecraft.isPaused() || !minecraft.level.tickRateManager().runsNormally() || setting == ParticleStatus.MINIMAL) return;
        RandomSource random = minecraft.level.random;
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        StallLooks.forEach((main, stall) -> {
            if (stall.hidden() || stall.smoke().isEmpty() || stall.look().data().light() == StallData.Light.OFF || random.nextFloat() >= CHANCE) return;
            if (setting == ParticleStatus.DECREASED && random.nextInt(3) == 0) return;
            Vec3 from = stall.smoke().get(), at = StallSpace.toWorld(stall.facing(), from.x, from.y, from.z).add(Vec3.atLowerCornerOf(main));
            if (at.distanceToSqr(eye) > DISTANCE * DISTANCE || !minecraft.level.isLoaded(BlockPos.containing(at))) return;
            Particle puff = minecraft.particleEngine.createParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x + (random.nextFloat() - 0.5) * 0.1, at.y, at.z + (random.nextFloat() - 0.5) * 0.1, 0, 0.04, 0);
            if (puff != null) puff.scale(SIZE);
        });
    }
}
