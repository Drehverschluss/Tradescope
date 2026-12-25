package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.look.rebuild.Construction;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * All stalls that are just being rebuilt, see {@link Rebuild}. Only something to look at on this client: for the server and for every click a stall is what it is at once. Only on
 * the main thread.
 */
public final class StallBuilding {
    /** Blocks, and how many at the same time. All others change at once. */
    private static final double NEAR = 48;
    private static final int MOST = 8;
    /** Dust and sparks of a whole rebuild, and how long one of them flies, in ticks. */
    private static final int DUST = 100, LIFE = 9;
    private static final float GOLDEN = 0.25F;
    private static final double HEARD = 16;
    /** The moments something is hammered, in seconds after the start. */
    private static final double[] SOUNDS = {0.05, 0.25, 0.45, 0.65, 0.85};
    private static final List<Rebuild> ALL = new ArrayList<>();
    private static int geometry;
    private static boolean prepared;
    /** The dust in the air, and how old it is in ticks. */
    private static final List<Dust> FLYING = new ArrayList<>();

    private static final class Dust {
        private final Particle particle;
        private final int life;
        private int age;

        private Dust(Particle particle, int life) {
            this.particle = particle;
            this.life = life;
        }

        /** It only gets smaller. By itself it would fall into splinters. */
        private boolean tick() {
            if (++age >= life) particle.remove();
            else particle.scale((float) Math.pow((double) (life - age) / (life - age + 1), 0.7));
            return particle.isAlive();
        }
    }

    private StallBuilding() {}

    // ---------------------------------------------------------------- what the world says

    /**
     * A stall came or is different now. Asked before the chunk hears of it.
     *
     * @param before what the chunk knew, null: nothing stood there
     * @return does the chunk have to leave it out?
     */
    static boolean changed(@Nullable StallLooks.Shown before, StallLooks.Shown now) {
        Rebuild running = of(now.source());
        if (Stalls.chunkArrives) {
            ALL.remove(running);
            prepare(now);
            return false;
        }
        if (running == null && before != null && before.facing() == now.facing() && StallGeometry.of(before.look().data()) == StallGeometry.of(now.look().data())) return false;
        if (running == null && !isWanted(now.source().getBlockPos())) return false;
        Rebuild.Side to = Rebuild.Side.of(now, false);
        if (to == null) {
            ALL.remove(running);
            return false;
        }
        if (running != null) {
            if (running.to().isLike(to)) running.refresh(to);
            else running.change(to);
            return running.step() != Rebuild.Step.LEAVING;
        }
        if (before == null) for (Rebuild left : ALL) if (left.to() == null && left.time() == 0 && StallSpace.room(left.from().main, left.from().facing).intersects(StallSpace.room(to.main, to.facing))) {
            left.change(to); // it was turned: the old one is gone, and here is the new one
            return true;
        }
        ALL.add(new Rebuild(before == null ? null : Rebuild.Side.of(before, true), to));
        return true;
    }

    /** Once after the start of the game: the first rebuild has to load everything it needs, and nobody shall see that. On another thread. */
    private static void prepare(StallLooks.Shown some) {
        if (prepared || !ClientServices.CLIENT.stallBuildAnimation()) return;
        prepared = true;
        Rebuild.Side side = Rebuild.Side.of(some, true);
        if (side != null) side.prepare();
    }

    /** A stall does not stand there any more. @param isTaken false: only its chunk is gone */
    static void gone(StallLooks.Shown before, boolean isTaken) {
        Rebuild running = of(before.source());
        if (running != null) {
            if (isTaken) running.change(null);
            if (!isTaken || running.from() == null) ALL.remove(running);
        } else if (isTaken && isWanted(before.source().getBlockPos())) {
            Rebuild.Side from = Rebuild.Side.of(before, true);
            if (from != null) ALL.add(new Rebuild(from, null));
        }
    }

    private static boolean isWanted(BlockPos main) {
        return ClientServices.CLIENT.stallBuildAnimation() && distance(main) <= NEAR;
    }

    private static double distance(BlockPos main) {
        return Math.sqrt(main.distToCenterSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()));
    }

    /** Another world, or none. */
    static void clear() {
        FLYING.clear();
        ALL.clear();
    }

    /** Everything stands as it is now. */
    private static void finish() {
        for (Rebuild one : List.copyOf(ALL)) drop(one);
    }

    private static void drop(Rebuild one) {
        ALL.remove(one);
        if (one.to() != null) StallLooks.show(one.to().shown.source());
    }

    // ---------------------------------------------------------------- every picture

    /** The rebuild this stall comes out of, null: it stands as always. */
    @Nullable
    static Rebuild of(StallEntity stall) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).to() != null && ALL.get(i).to().shown.source() == stall) return ALL.get(i);
        return null;
    }

    /** How many are drawn here right now. */
    public static int size() {
        return ALL.size();
    }

    /** Before the game draws anything, also before it builds chunks. */
    public static void frame(float partialTick) {
        int version = StallGeometry.version();
        if (version != geometry) finish(); // the pictures lie somewhere else now
        geometry = version;
        if (ALL.isEmpty()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            clear();
            return;
        }
        begin();
        boolean window = minecraft.screen != null && !(minecraft.screen instanceof ChatScreen);
        double now = StallMotions.now(partialTick);
        for (Rebuild one : List.copyOf(ALL)) if (!one.update(now, window)) ALL.remove(one);
    }

    /** The nearest ones first. One that is only waiting makes room for a nearer one. */
    private static void begin() {
        List<Rebuild> fresh = ALL.stream().filter(one -> one.step() == Rebuild.Step.FRESH).sorted(Comparator.comparingDouble(StallBuilding::distance)).toList();
        for (Rebuild one : fresh) {
            List<Rebuild> busy = ALL.stream().filter(Rebuild::isWhole).toList();
            if (busy.size() >= MOST) {
                Rebuild furthest = busy.stream().filter(other -> other.step() == Rebuild.Step.WAITING).max(Comparator.comparingDouble(StallBuilding::distance)).orElse(null);
                if (furthest == null || distance(furthest) <= distance(one)) {
                    drop(one);
                    continue;
                }
                furthest.giveUp();
            }
            one.begin();
        }
    }

    private static double distance(Rebuild one) {
        return distance(one.corner());
    }

    /** Everything that belongs into the chunk, right after the chunk itself. @param view of the player, or of the light if a shader draws shadows, @param done after each stall: where its main part is */
    public static void drawStill(Vec3 eye, Matrix4f view, MultiBufferSource buffers, Consumer<Vector3f> done) {
        boolean forEye = view.m30() == 0 && view.m31() == 0 && view.m32() == 0; // the light is somewhere else
        for (Rebuild one : ALL) if (one.drawStill(forEye ? eye : null, buffers)) done.accept(Vec3.atLowerCornerOf(one.corner()).subtract(eye).toVector3f().mul(Rebuild.NEARER));
    }

    /** After the entities: from here on the game draws the block entities, and with them what moves at the stalls in the picture. */
    public static void beforeStalls() {
        for (Rebuild one : ALL) one.drawn = false;
    }

    /** What moves at a stall whose main part was not drawn: it is taken down, or its section is not in the picture. */
    public static void drawRest(Vec3 eye, Frustum frustum, float partialTick, MultiBufferSource buffers) {
        for (Rebuild one : ALL) {
            if (one.drawn || one.step() == Rebuild.Step.FRESH || !frustum.isVisible(one.room())) continue;
            BlockPos corner = one.corner();
            PoseStack pose = new PoseStack();
            pose.translate(corner.getX() - eye.x, corner.getY() - eye.y, corner.getZ() - eye.z);
            if (one.isWhole()) one.drawMoving(partialTick, pose, corner, buffers);
            else StallMotions.draw(one.to().shown.source(), Math.sqrt(one.room().distanceToSqr(eye)), partialTick, pose, buffers);
        }
    }

    // ---------------------------------------------------------------- dust, sparks and sounds

    /** Every tick of the client. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.isPaused() || !minecraft.level.tickRateManager().runsNormally()) return;
        FLYING.removeIf(dust -> !dust.tick());
        for (Rebuild one : ALL) if (one.step() == Rebuild.Step.BUILDING) {
            Rebuild.Side side = one.to() != null ? one.to() : one.from();
            dust(minecraft, side, Construction.risen(one.time()), one.top());
            if (one.sounds < SOUNDS.length && one.time() >= SOUNDS[one.sounds]) sound(minecraft.level, side, one.sounds++, one.to() != null);
        }
    }

    /** Where it is just being built. The particles of the game fly on where they are, so they follow the setting only here. */
    private static void dust(Minecraft minecraft, Rebuild.Side side, double risen, double top) {
        ParticleStatus setting = minecraft.options.particles().get();
        if (risen < 0 || risen > 1 || setting == ParticleStatus.MINIMAL) return;
        RandomSource random = minecraft.level.random;
        for (int i = 0; i < (setting == ParticleStatus.DECREASED ? DUST / 3 : DUST) / 15; i++) {
            boolean gold = random.nextFloat() < GOLDEN;
            float gray = 0.78F + random.nextFloat() * 0.2F;
            Vec3 at = side.point(random.nextDouble() * 48 - 24, Math.min(1, risen + random.nextDouble() * 0.06) * top, random.nextDouble() * 32 - 17);
            Particle dust = minecraft.particleEngine.createParticle(new DustParticleOptions(gold ? new Vector3f(1, 0.84F, 0.35F) : new Vector3f(gray, gray, gray), 0.55F + random.nextFloat() * 0.65F), at.x, at.y, at.z, 0, 0, 0);
            if (dust == null) continue;
            dust.setLifetime(32); // longer than it flies, so it keeps its first pictures, the full round ones
            dust.setParticleSpeed((random.nextDouble() - 0.5) * 0.1, 0.02 + random.nextDouble() * 0.05, (random.nextDouble() - 0.5) * 0.1);
            FLYING.add(new Dust(dust, LIFE - 1 + random.nextInt(3)));
        }
    }

    private static void sound(ClientLevel level, Rebuild.Side side, int number, boolean isBuilt) {
        Vec3 at = side.point(0, 16 + number * 10, 0);
        if (!at.closerThan(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(), HEARD)) return;
        SoundEvent sound = isBuilt ? SoundType.WOOD.getPlaceSound() : SoundType.WOOD.getHitSound();
        level.playLocalSound(at.x, at.y, at.z, sound, SoundSource.BLOCKS, 0.3F, 0.85F + number * 0.07F + level.random.nextFloat() * 0.08F, false);
    }
}
