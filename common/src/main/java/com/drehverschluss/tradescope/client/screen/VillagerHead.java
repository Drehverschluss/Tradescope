package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.Constants;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.npc.AbstractVillager;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The head of a villager, straight from the front. The game draws the whole villager like the player in the inventory, and only the head can be seen: so resource packs and mods
 * that change its model, its face or its animations look right in here as well.
 */
final class VillagerHead {
    /** Of the usual model, in its pixels. */
    static final int WIDTH = 8, HEIGHT = 10;
    private static final float NECK = 24.016F, MODEL_SCALE = 0.9375F;
    /** The same brightness from the front and from behind, so nothing of the face is shaded. */
    private static final Vector3f FRONT = new Vector3f(0, 0, 1), BACK = new Vector3f(0, 0, -1);
    private static final Set<String> REPORTED = new HashSet<>();

    private VillagerHead() {}

    /**
     * @param x      the corner of the head inside of the window, whose own corner is at {@code left, top} on the screen
     * @param size   screen pixels for one pixel of the model
     * @param dimmed color that lies over it, 0 for none
     */
    static void draw(GuiGraphics graphics, @Nullable AbstractVillager villager, int left, int top, int x, int y, int size, int dimmed) {
        if (villager == null) return;
        graphics.flush();
        graphics.enableScissor(left + x, top + y, left + x + WIDTH * size, top + y + HEIGHT * size);
        try {
            figure(graphics, villager, x, y, size);
        } catch (RuntimeException | LinkageError e) { // a resource pack or another mod: the place stays empty
            if (REPORTED.add(e.toString())) Constants.LOG.warn("The head of {} cannot be drawn in the window", villager, e);
        } finally {
            graphics.disableScissor();
            Lighting.setupFor3DItems();
        }
        if (dimmed != 0) graphics.fill(x, y, x + WIDTH * size, y + HEIGHT * size, 200, dimmed);
    }

    private static void figure(GuiGraphics graphics, AbstractVillager villager, int x, int y, int size) {
        float body = villager.yBodyRot, bodyBefore = villager.yBodyRotO, head = villager.yHeadRot, headBefore = villager.yHeadRotO, yaw = villager.getYRot(), yawBefore = villager.yRotO, pitch = villager.getXRot(), pitchBefore = villager.xRotO;
        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        try {
            villager.yBodyRot = villager.yBodyRotO = villager.yHeadRot = villager.yHeadRotO = villager.yRotO = 180;
            villager.setYRot(180);
            villager.setXRot(0);
            villager.xRotO = 0;
            float pixel = MODEL_SCALE * villager.getAgeScale() * villager.getScale() / 16, scale = size / pixel;
            PoseStack pose = new PoseStack(); // if something fails in the middle, the one of the window is still in order
            pose.last().pose().set(graphics.pose().last().pose());
            pose.translate(x + WIDTH * size / 2F, y + (HEIGHT + NECK) * size, 100);
            pose.scale(scale, scale, -scale);
            pose.mulPose(new Quaternionf().rotateZ((float) Math.PI));
            RenderSystem.setShaderLights(FRONT, BACK);
            dispatcher.setRenderShadow(false);
            RenderSystem.runAsFancy(() -> dispatcher.render(villager, 0, 0, 0, 0, Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true), pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT));
        } finally {
            dispatcher.setRenderShadow(true);
            graphics.flush();
            villager.yBodyRot = body;
            villager.yBodyRotO = bodyBefore;
            villager.yHeadRot = head;
            villager.yHeadRotO = headBefore;
            villager.setYRot(yaw);
            villager.yRotO = yawBefore;
            villager.setXRot(pitch);
            villager.xRotO = pitchBefore;
        }
    }
}
