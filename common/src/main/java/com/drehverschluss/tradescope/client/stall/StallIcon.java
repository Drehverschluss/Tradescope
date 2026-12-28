package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.stall.StallData;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;

/**
 * The picture of a market stall in messages: always the market on level 3 with somebody behind the counter, whatever the own stall looks like, because skins can be of any size. Drawn from the
 * real model as soon as somebody sees it, and then kept: no picture of the game is in this mod. Render thread only.
 */
public final class StallIcon {
    private static final int TIER = 3;
    private static final float TURN = 32;
    private static final ResourceLocation PICTURE = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "dynamic/stall_message");
    /** The usual skin of Steve, for a player who does not exist. */
    private static final GameProfile SOMEBODY = new GameProfile(new UUID(0, 15), "Somebody");
    /** Screen pixels of the picture that is there, 0 for none. */
    private static int drawn;
    private static boolean broken;

    private StallIcon() {}

    /** The resource packs were loaded again, or the world is another one. */
    public static void clear() {
        drawn = 0;
        broken = false;
    }

    /** @param size its width and height in the units of the window */
    public static void draw(GuiGraphics graphics, int x, int y, int size) {
        if (broken || Minecraft.getInstance().level == null) return;
        int pixels = (int) Math.ceil(size * Minecraft.getInstance().getWindow().getGuiScale());
        if (drawn < pixels) try {
            graphics.flush();
            make(pixels, size);
            drawn = pixels;
        } catch (RuntimeException | LinkageError e) { // only a picture
            broken = true;
            Constants.LOG.warn("The picture of the stall for messages cannot be drawn", e);
            return;
        }
        RenderSystem.enableBlend();
        graphics.blit(PICTURE, x, y, size, size, 0, 0, 1, 1, 1, 1);
        RenderSystem.disableBlend();
    }

    private static void make(int pixels, int size) {
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget(), target = new TextureTarget(pixels, pixels, true, Minecraft.ON_OSX);
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        VertexSorting sorting = RenderSystem.getVertexSorting();
        Matrix4fStack view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        try (StallPictures pictures = new StallPictures(); NativeImage image = new NativeImage(pixels, pixels, false)) {
            target.setClearColor(0, 0, 0, 0);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, size, size, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
            view.identity().translation(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            GuiGraphics own = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            pictures.draw(own, StallData.NEW.withTier(TIER).withOwner(SOMEBODY).withKeeper(StallData.Keeper.OWNER), 0, 0, size, size, TURN, 1, -1);
            own.flush();
            target.bindRead();
            image.downloadTexture(0, false);
            image.flipY();
            NativeImage kept = new NativeImage(pixels, pixels, false);
            kept.copyFrom(image);
            minecraft.getTextureManager().register(PICTURE, new DynamicTexture(kept));
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            target.destroyBuffers();
            main.bindWrite(true);
        }
    }
}
