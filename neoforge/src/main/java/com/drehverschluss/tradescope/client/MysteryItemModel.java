package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.screen.Veil;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryData;
import com.drehverschluss.tradescope.mystery.Thing;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Closed mystery goods look like the item their file names, in violet and with a golden question mark: see {@link Veil}. In the hand and on the ground the picture is one pixel thick, like every flat item
 * of the game, whatever the model of the item itself is.
 */
public final class MysteryItemModel extends BakedModelWrapper<BakedModel> {
    private static final java.util.function.Supplier<Thing> UNSET = com.google.common.base.Suppliers.memoize(() -> Thing.of(new ItemStack(net.minecraft.world.item.Items.CHEST)));
    private static final Map<Thing, BakedModel> LOOKS = new ConcurrentHashMap<>();

    private final BakedModel nothing;
    private final ItemOverrides overrides = new ItemOverrides() {
        @Override
        public BakedModel resolve(BakedModel model, ItemStack stack, @Nullable ClientLevel level, @Nullable LivingEntity holder, int seed) {
            Thing thing = stack.get(Mystery.DATA) instanceof MysteryData data ? data.picture(net.minecraft.Util.getMillis()) : UNSET.get(); // nobody has set it up yet
            if (thing == null) return model;
            BakedModel known = LOOKS.get(thing);
            if (known != null) return known;
            Veil.Whole picture = Veil.whole(thing.stack());
            if (picture == null) return nothing; // for a single frame
            BakedModel own = Minecraft.getInstance().getItemRenderer().getItemModelShaper().getItemModel(thing.stack());
            BakedModel look = new Picture(originalModel, own.isGui3d() || own.isCustomRenderer() ? originalModel : own, picture);
            LOOKS.put(thing, look);
            return look;
        }
    };

    private MysteryItemModel(BakedModel original) {
        super(original);
        nothing = new Picture(original, original, null);
    }

    public static void bake(ModelEvent.ModifyBakingResult event) {
        event.getModels().computeIfPresent(ModelResourceLocation.inventory(Mystery.ITEM_ID), (id, original) -> new MysteryItemModel(original));
    }

    /** Another resource pack: the items look different now. */
    public static void clear() {
        LOOKS.clear();
    }

    @Override
    public ItemOverrides getOverrides() {
        return overrides;
    }

    private static final class Picture extends BakedModelWrapper<BakedModel> {
        private static final float FRONT = 8.5F / 16, BACK = 7.5F / 16;

        /** Whose hand this item lies in best. */
        private final BakedModel held;
        private final List<BakedQuad> quads = new ArrayList<>();
        private final List<RenderType> layers;

        Picture(BakedModel original, BakedModel held, @Nullable Veil.Whole picture) {
            super(original);
            this.held = held;
            layers = picture == null ? List.of() : List.of(RenderType.entityTranslucentCull(picture.texture()));
            if (picture == null) return;
            quad(Direction.SOUTH, new float[][] {{0, 1, FRONT, 0, 0}, {0, 0, FRONT, 0, 1}, {1, 0, FRONT, 1, 1}, {1, 1, FRONT, 1, 0}});
            quad(Direction.NORTH, new float[][] {{1, 1, BACK, 1, 0}, {1, 0, BACK, 1, 1}, {0, 0, BACK, 0, 1}, {0, 1, BACK, 0, 0}});
            boolean[][] solid = picture.solid();
            for (int row = 0; row < 16; row++) for (int column = 0; column < 16; column++) {
                if (!solid[row][column]) continue;
                float left = column / 16F, right = (column + 1) / 16F, top = 1 - row / 16F, bottom = 1 - (row + 1) / 16F, u = (column + 0.5F) / 16, v = (row + 0.5F) / 16;
                if (row == 0 || !solid[row - 1][column]) quad(Direction.UP, new float[][] {{left, top, BACK, u, v}, {left, top, FRONT, u, v}, {right, top, FRONT, u, v}, {right, top, BACK, u, v}});
                if (row == 15 || !solid[row + 1][column]) quad(Direction.DOWN, new float[][] {{left, bottom, FRONT, u, v}, {left, bottom, BACK, u, v}, {right, bottom, BACK, u, v}, {right, bottom, FRONT, u, v}});
                if (column == 0 || !solid[row][column - 1]) quad(Direction.WEST, new float[][] {{left, top, BACK, u, v}, {left, bottom, BACK, u, v}, {left, bottom, FRONT, u, v}, {left, top, FRONT, u, v}});
                if (column == 15 || !solid[row][column + 1]) quad(Direction.EAST, new float[][] {{right, top, FRONT, u, v}, {right, bottom, FRONT, u, v}, {right, bottom, BACK, u, v}, {right, top, BACK, u, v}});
            }
        }

        /** @param corners x, y, z and the place in the picture */
        private void quad(Direction side, float[][] corners) {
            int[] vertices = new int[32];
            for (int i = 0; i < 4; i++) {
                for (int k = 0; k < 3; k++) vertices[i * 8 + k] = Float.floatToRawIntBits(corners[i][k]);
                vertices[i * 8 + 3] = -1; // the color of the picture
                vertices[i * 8 + 4] = Float.floatToRawIntBits(corners[i][3]);
                vertices[i * 8 + 5] = Float.floatToRawIntBits(corners[i][4]);
            }
            ClientHooks.fillNormal(vertices, side);
            quads.add(new BakedQuad(vertices, -1, side, sprite(), true));
        }

        /** Not what is seen, but some mods ask every face for one. */
        private TextureAtlasSprite sprite() {
            return originalModel.getParticleIcon(ModelData.EMPTY);
        }

        @Override
        public ItemOverrides getOverrides() {
            return ItemOverrides.EMPTY;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return side == null ? quads : List.of();
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType layer) {
            return getQuads(state, side, random);
        }

        /** In windows the picture is what it is already. */
        @Override
        public BakedModel applyTransform(ItemDisplayContext context, PoseStack pose, boolean left) {
            if (context != ItemDisplayContext.GUI) held.applyTransform(context, pose, left);
            return this;
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return List.of(this);
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return layers;
        }
    }
}
