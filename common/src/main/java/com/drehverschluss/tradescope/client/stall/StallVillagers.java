package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.client.gambler.Dice;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** The villagers behind the counters: they look at whoever comes near, and now and then one says something. Both only on this client. */
public final class StallVillagers {
    /** How far the head has turned, in degrees away from the front and down, before and after the last tick. */
    private static final class Head {
        private float yaw, yawBefore, pitch, pitchBefore;
        private long tick;
    }

    private static final int SEES = 8, HEARD = 16, MOST_YAW = 70, MOST_PITCH = 30, SPEED = 10, SOUND_CHANCE = 600;
    private static final Map<StallEntity, Head> HEADS = new WeakHashMap<>();

    private StallVillagers() {}

    /** Its feet in the world, null if this form has no place for somebody. */
    static Vec3 feet(StallEntity stall, Vec3 place) {
        return Vec3.atLowerCornerOf(stall.getBlockPos()).add(place);
    }

    /** @param place its feet, seen from the corner of the main part */
    static void draw(StallEntity stall, StallWorker.Shown shown, Vec3 place, Direction facing, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        AbstractVillager villager = VillagerFigures.of(shown);
        if (villager == null) return;
        Vec3 feet = feet(stall, place);
        Head head = head(stall, feet, facing);
        float ahead = facing.toYRot();
        villager.moveTo(feet.x, feet.y, feet.z, ahead, 0);
        villager.yBodyRot = villager.yBodyRotO = ahead;
        villager.yHeadRot = ahead + head.yaw;
        villager.yHeadRotO = ahead + head.yawBefore;
        villager.setXRot(head.pitch);
        villager.xRotO = head.pitchBefore;
        ShaderBlocks.asOne(buffers, () -> Minecraft.getInstance().getEntityRenderDispatcher().render(villager, place.x, place.y, place.z, ahead, partialTick, pose, buffers, light));
    }

    /** Only the head turns, as fast as the one of a villager in the world. */
    private static Head head(StallEntity stall, Vec3 feet, Direction facing) {
        Head head = HEADS.computeIfAbsent(stall, one -> new Head());
        long now = stall.getLevel().getGameTime();
        if (now == head.tick) return head;
        int ticks = now < head.tick || now - head.tick > 20 ? 20 : (int) (now - head.tick);
        head.tick = now;
        float yaw = 0, pitch = 0;
        Player player = ClientServices.CLIENT.stallVillagersLook() ? stall.getLevel().getNearestPlayer(feet.x, feet.y + 1.6, feet.z, SEES, false) : null;
        if (player != null) {
            Vec3 way = player.getEyePosition().subtract(feet.add(0, 1.6, 0));
            float wanted = Mth.wrapDegrees((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90 - facing.toYRot());
            if (Math.abs(wanted) < 110) { // nobody looks behind himself
                yaw = Mth.clamp(wanted, -MOST_YAW, MOST_YAW);
                pitch = Mth.clamp((float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG), -MOST_PITCH, MOST_PITCH);
            }
        }
        for (int i = 0; i < ticks; i++) {
            head.yawBefore = head.yaw;
            head.pitchBefore = head.pitch;
            head.yaw = Mth.approach(head.yaw, yaw, SPEED);
            head.pitch = Mth.approach(head.pitch, pitch, SPEED);
        }
        return head;
    }

    /** Every client tick: the usual sounds, but rarely. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.isPaused() || !ClientServices.CLIENT.stallVillagersTalk()) return;
        RandomSource random = player.getRandom();
        StallLooks.forEach((main, shown) -> {
            if (!(shown.source() instanceof StallEntity stall) || stall.look().worker().isEmpty() || random.nextInt(SOUND_CHANCE) != 0 || !main.closerToCenterThan(player.position(), HEARD)) return;
            if (stall.look().worker().get().isGambler()) {
                Dice.roll(Vec3.atBottomCenterOf(main).add(0, 1, 0), random);
                return;
            }
            player.level().playLocalSound(main.getX() + 0.5, main.getY() + 1.6, main.getZ() + 0.5, SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 1, (random.nextFloat() - random.nextFloat()) * 0.2F + 1, false);
        });
    }
}
