package com.drehverschluss.tradescope.client.stall;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.item.component.ResolvableProfile;

/** The owner of a stall with the own skin, like a player without armor and cape. No entity, only the model. */
public final class OwnerFigure {
    private final PlayerModel<AbstractClientPlayer> wide, slim;

    public OwnerFigure(EntityModelSet models) {
        wide = model(models, false);
        slim = model(models, true);
    }

    private static PlayerModel<AbstractClientPlayer> model(EntityModelSet models, boolean slim) {
        PlayerModel<AbstractClientPlayer> model = new PlayerModel<>(models.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
        model.young = false;
        return model;
    }

    /** The feet stand at the origin of the pose, one unit is a block, and it looks to the north. @param color lies over the skin, -1 for none */
    public void draw(ResolvableProfile owner, PoseStack pose, MultiBufferSource buffers, int light, int color) {
        PlayerSkin skin = owner.id().isPresent() ? Minecraft.getInstance().getSkinManager().getInsecureSkin(owner.gameProfile()) : DefaultPlayerSkin.get(owner.gameProfile());
        pose.pushPose();
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501F, 0);
        (skin.model() == PlayerSkin.Model.SLIM ? slim : wide).renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY, color);
        pose.popPose();
    }
}
