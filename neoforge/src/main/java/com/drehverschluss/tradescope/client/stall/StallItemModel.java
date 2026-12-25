package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallItem;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** The item: the stall itself with its own form and tier, made as large as fits into one block. */
final class StallItemModel extends BakedModelWrapper<BakedModel> {
    private record Look(ResourceLocation form, int tier, StallData.Light light, boolean figure) {}

    private final Map<Look, BakedModel> models = new ConcurrentHashMap<>();
    private final ItemOverrides overrides = new ItemOverrides() {
        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
            if (Minecraft.getInstance().level == null) return model;
            StallData data = StallItem.data(stack).visible();
            return models.computeIfAbsent(new Look(data.form(), data.tier(), data.light(), data.keeper() == StallData.Keeper.MERCHANT), look -> new Whole(originalModel, data));
        }
    };

    StallItemModel(BakedModel original) {
        super(original);
    }

    @Override
    public ItemOverrides getOverrides() {
        return overrides;
    }

    private static final class Whole extends BakedModelWrapper<BakedModel> {
        private final List<BakedQuad> quads = new ArrayList<>();

        Whole(BakedModel original, StallData data) {
            super(original);
            StallData known = StallForm.shown(Minecraft.getInstance().level.registryAccess(), data);
            StallGeometry geometry = StallGeometry.of(known);
            if (geometry == null) return;
            float scale = 16 / Math.max(StallSpace.WIDTH * 16F, geometry.top(known, true));
            for (int part = 0; part < StallSpace.PARTS; part++) {
                BlockPos offset = StallSpace.offset(Direction.NORTH, part);
                for (BakedQuad quad : StallModel.allQuads(known, StallMaterials.lamps(known, StallForm.tier(Minecraft.getInstance().level.registryAccess(), known).lamps()), Direction.NORTH, part, true)) {
                    int[] vertices = quad.getVertices().clone();
                    for (int vertex = 0; vertex < 4; vertex++) {
                        int at = vertex * vertices.length / 4;
                        vertices[at] = small(vertices[at], offset.getX() - 0.5F, scale, 0.5F);
                        vertices[at + 1] = small(vertices[at + 1], offset.getY() - geometry.top(known, true) / 32, scale, 0.5F);
                        vertices[at + 2] = small(vertices[at + 2], offset.getZ() - 1, scale, 0.5F);
                    }
                    quads.add(new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), quad.getSprite(), quad.isShade(), quad.hasAmbientOcclusion()));
                }
            }
        }

        private static int small(int position, float move, float scale, float middle) {
            return Float.floatToRawIntBits((Float.intBitsToFloat(position) + move) * scale + middle);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return side == null ? quads : List.of();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType layer) {
            return getQuads(state, side, random);
        }

        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean left) {
            originalModel.applyTransform(context, pose, left);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return List.of(Sheets.cutoutBlockSheet());
        }
    }
}
