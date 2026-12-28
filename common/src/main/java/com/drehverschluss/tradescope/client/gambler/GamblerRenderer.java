package com.drehverschluss.tradescope.client.gambler;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.gambler.OwnTrader.Look;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.resources.metadata.animation.VillagerMetaDataSection;
import net.minecraft.client.resources.metadata.animation.VillagerMetaDataSection.Hat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

/**
 * The gambler and every other own trader: the villager of the game in clothes of his own. Model and skin are exactly those of the game, so resource packs and mods that change
 * villagers (Fresh Animations with Entity Model Features) change him as well, without knowing him.
 */
public final class GamblerRenderer extends MobRenderer<Gambler, VillagerModel<Gambler>> {
    private static final ResourceLocation SKIN = ResourceLocation.withDefaultNamespace("textures/entity/villager/villager.png"), PLAINS = ResourceLocation.withDefaultNamespace("textures/entity/villager/type/plains.png");
    /** As large as a villager. */
    private static final float SCALE = 0.9375F;

    public GamblerRenderer(EntityRendererProvider.Context context) {
        super(context, new VillagerModel<>(context.bakeLayer(ModelLayers.VILLAGER)), 0.5F);
        addLayer(new Clothes(this));
    }

    @Override
    public ResourceLocation getTextureLocation(Gambler gambler) {
        return SKIN;
    }

    @Override
    protected void scale(Gambler gambler, PoseStack pose, float partialTick) {
        pose.scale(SCALE, SCALE, SCALE);
    }

    /** @param own a picture for him alone, laid out like the one of a profession; null: what a villager from the plains with his profession wears */
    private record Wears(@javax.annotation.Nullable ResourceLocation own, @javax.annotation.Nullable ResourceLocation profession, Hat hat) {}

    private static final class Clothes extends RenderLayer<Gambler, VillagerModel<Gambler>> {
        /** Made again with the renderer whenever the packs change. */
        private final Map<Look, Wears> known = new HashMap<>();

        private Clothes(RenderLayerParent<Gambler, VillagerModel<Gambler>> parent) {
            super(parent);
        }

        @Override
        public void render(PoseStack pose, MultiBufferSource buffers, int light, Gambler gambler, float limbSwing, float limbSwingAmount, float partialTick, float age, float yaw, float pitch) {
            if (gambler.isInvisible()) return;
            Wears wears = known.computeIfAbsent(gambler.look(), Clothes::find);
            VillagerModel<Gambler> model = getParentModel();
            if (wears.own != null) {
                renderColoredCutoutModel(model, wears.own, pose, buffers, light, gambler, -1);
                return;
            }
            model.hatVisible(wears.hat == Hat.NONE); // a hat covers the hair, like at every villager
            renderColoredCutoutModel(model, PLAINS, pose, buffers, light, gambler, -1);
            model.hatVisible(true);
            if (wears.profession != null) renderColoredCutoutModel(model, wears.profession, pose, buffers, light, gambler, -1);
        }

        private static Wears find(Look look) {
            if (look.clothes().isPresent()) {
                ResourceLocation own = look.clothes().get().withPath(path -> "textures/entity/trader/" + path + ".png");
                if (resource(own).isPresent()) return new Wears(own, null, Hat.NONE);
                Constants.LOG.warn("There is no picture {} for the own trader {}, he wears the clothes of {}", own, look.kind(), look.profession());
            }
            ResourceLocation profession = look.profession().withPath(path -> "textures/entity/villager/profession/" + path + ".png");
            Optional<Resource> picture = resource(profession);
            Hat hat = Hat.NONE;
            if (picture.isPresent()) try {
                hat = picture.get().metadata().getSection(VillagerMetaDataSection.SERIALIZER).map(VillagerMetaDataSection::getHat).orElse(Hat.NONE);
            } catch (IOException e) {
                Constants.LOG.warn("Cannot read what belongs to {}: {}", profession, e.toString());
            }
            return new Wears(null, picture.isPresent() ? profession : null, hat);
        }

        private static Optional<Resource> resource(ResourceLocation picture) {
            return Minecraft.getInstance().getResourceManager().getResource(picture);
        }
    }
}
