package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientLooks;
import com.drehverschluss.tradescope.client.ClientMarkets;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.MarketRules;
import com.drehverschluss.tradescope.network.StallTurn;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallControls;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallItem;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/** The stall in the hand: where it would stand, whether it fits and how it is turned. Only the player who holds it sees this. */
public final class StallPreview {
    private static final IKeyConflictContext HOLDING = new IKeyConflictContext() {
        @Override
        public boolean isActive() {
            return KeyConflictContext.IN_GAME.isActive() && held() != null;
        }

        @Override
        public boolean conflicts(IKeyConflictContext other) {
            return other == this || other == KeyConflictContext.IN_GAME;
        }
    };
    public static final KeyMapping TURN = new KeyMapping("key.tradescope.turn_stall", HOLDING, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.tradescope");
    private static final int GREEN = MarketGround.GREEN, RED = MarketGround.RED;

    /**
     * What is shown right now, looked up once a tick.
     *
     * @param trouble what the client sees itself
     * @param land    otherwise what the server says about the land
     * @param free    blocks around the stall that stay free on this marketplace, 0 if there is no such rule here
     */
    private record Ghost(Stalls.Spot spot, StallData data, @Nullable StallTrouble trouble, Optional<Component> land, int free, List<List<BakedQuad>> parts) {
        boolean fits() {
            return trouble == null && land.isEmpty();
        }

        Optional<Component> problem() {
            return trouble != null ? Optional.of(trouble.text()) : land;
        }
    }

    @Nullable
    private static Ghost ghost;
    private static int turns;
    private static Set<ResourceLocation> moving = Set.of();

    private StallPreview() {}

    @Nullable
    private static InteractionHand held() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player.isSpectator()) return null;
        for (InteractionHand hand : InteractionHand.values()) if (minecraft.player.getItemInHand(hand).getItem() instanceof StallItem) return hand;
        return null;
    }

    /**
     * R does something in other mods as well, and the game tells all of them that it was pressed. With a stall in the hand it only turns the stall: this runs right after
     * the key was noted and before anybody asks for it.
     */
    public static void onKey(InputConstants.Key key) {
        if (!TURN.isActiveAndMatches(key)) return;
        for (KeyMapping other : Minecraft.getInstance().options.keyMappings) {
            if (other == TURN || !other.getKey().equals(key)) continue;
            other.setDown(false);
            while (other.consumeClick()) {} // forgotten
        }
    }

    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        InteractionHand hand = held();
        int wanted = hand == null ? 0 : turns;
        while (TURN.consumeClick()) if (hand != null) wanted = Math.floorMod(wanted + (Screen.hasShiftDown() ? -1 : 1), 4);
        if (wanted != turns && minecraft.player != null) {
            Stalls.setTurns(minecraft.player.getUUID(), wanted);
            Services.NETWORK.sendToServer(new StallTurn(wanted));
        }
        turns = wanted;
        MarketGround.tick(hand != null);
        Ghost last = ghost;
        ghost = null;
        if (hand == null || minecraft.level == null || !ClientServices.CLIENT.stallPreview() || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
            || !minecraft.player.canInteractWithBlock(hit.getBlockPos(), 1)) { // a camera that flies around looks at places the player cannot reach
            ClientMarkets.forgetAnswer();
            return;
        }
        ItemStack stack = minecraft.player.getItemInHand(hand);
        StallData data = ClientLooks.placed(StallItem.data(stack));
        Stalls.Spot spot = Stalls.spot(new BlockPlaceContext(minecraft.player, hand, stack, hit), turns);
        StallTrouble trouble = Stalls.check(minecraft.level, spot, data, minecraft.player, null);
        boolean same = last != null && last.spot.facing() == spot.facing() && last.data.equals(data);
        MarketRules.Known known = MarketRules.known(minecraft.level);
        Area area = known.areas().isEmpty() ? null : MarketRules.areaOf(known.areas(), spot);
        Optional<Component> land = ClientMarkets.problemAt(spot);
        ghost = new Ghost(spot, data, trouble, trouble == null ? land : Optional.empty(), area == null || area.isPlot() ? 0 : known.free(), same ? last.parts : StallModel.parts(data, spot.facing(), true));
        if (!same) moving = MovingPictures.of(ghost.parts.stream().flatMap(List::stream).toList());
    }

    // ---------------------------------------------------------------- in the world

    public static void draw(RenderLevelStageEvent event) {
        Ghost shown = ghost;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || Minecraft.getInstance().options.hideGui) return;
        PoseStack pose = new PoseStack();
        Vec3 eye = event.getCamera().getPosition();
        pose.translate(-eye.x, -eye.y, -eye.z);
        MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        MarketGround.draw(pose, buffers, eye);
        if (shown == null) return;
        Stalls.Spot way = shown.trouble != null ? shown.trouble.way() : shown.free > 0 && shown.fits() ? shown.spot : null;
        if (way != null) MarketGround.way(pose, buffers, way, shown.free, shown.fits() ? MarketGround.WHITE : RED);
        int color = shown.fits() ? GREEN : RED;
        MovingPictures.keepMoving(moving);
        // Depth first, so nothing inside of the stall shines through.
        for (RenderType layer : new RenderType[] {Layers.DEPTH, Layers.COLOR}) {
            VertexConsumer consumer = buffers.getBuffer(layer);
            for (int part = 0; part < StallSpace.PARTS; part++) {
                BlockPos at = shown.spot.main().offset(StallSpace.offset(shown.spot.facing(), part));
                pose.pushPose();
                pose.translate(at.getX(), at.getY(), at.getZ());
                for (BakedQuad quad : shown.parts.get(part)) {
                    float shade = Minecraft.getInstance().level.getShade(quad.getDirection(), quad.isShade());
                    int light = LightTexture.FULL_BRIGHT;
                    consumer.putBulkData(pose.last(), quad, new float[] {shade, shade, shade, shade}, tint(color, 16), tint(color, 8), tint(color, 0), 0.6F, new int[] {light, light, light, light}, OverlayTexture.NO_OVERLAY, false);
                }
                pose.popPose();
            }
            buffers.endBatch(layer);
        }
        AABB room = new AABB(shown.spot.main());
        for (int part = 0; part < StallSpace.PARTS; part++) room = room.minmax(new AABB(shown.spot.main().offset(StallSpace.offset(shown.spot.facing(), part))));
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        box(pose, lines, room.inflate(0.01), color);
        // The floor twice, a little inside: it stands out like in the drawing.
        box(pose, lines, new AABB(room.minX + 0.02, room.minY + 0.02, room.minZ + 0.02, room.maxX - 0.02, room.minY + 0.02, room.maxZ - 0.02), color);
        buffers.endBatch(RenderType.lines());
        if (shown.trouble == null || shown.trouble.way() != null || shown.trouble.reason() == StallTrouble.Reason.NOT_WHOLE) return;
        box(pose, buffers.getBuffer(Layers.IN_THE_WAY), new AABB(shown.trouble.pos()).inflate(0.004), 0xFF2010);
        buffers.endBatch(Layers.IN_THE_WAY);
    }

    /** The mix of white and the color, so the stall keeps its own colors a little. */
    private static float tint(int color, int shift) {
        return 0.45F + 0.55F * (color >> shift & 255) / 255F;
    }

    private static void box(PoseStack pose, VertexConsumer lines, AABB box, int color) {
        LevelRenderer.renderLineBox(pose, lines, box, (color >> 16 & 255) / 255F, (color >> 8 & 255) / 255F, (color & 255) / 255F, 1);
    }

    /** The outline of a standing stall shows all of it, not the one part below the crosshair. It is only there where a click does something: on whoever stands behind the counter. A lever has its own. */
    public static void highlight(RenderHighlightEvent.Block event) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos pos = event.getTarget().getBlockPos();
        BlockState state = minecraft.level.getBlockState(pos);
        if (!state.is(Stalls.block)) return;
        StallEntity stall = Stalls.find(minecraft.level, pos, state);
        if (stall == null) return;
        event.setCanceled(true);
        String control = stall.controlAt(event.getTarget().getLocation());
        if (control != null ? !StallControls.mayUse(minecraft.player, stall) : !stall.isMeantAt(event.getTarget().getLocation())) return;
        Vec3 eye = event.getCamera().getPosition();
        BlockPos main = stall.getBlockPos();
        VoxelShape lines = control != null ? stall.tier().controlShape(control, stall.facing()) : stall.tier().outline(stall.look().data(), stall.facing());
        LevelRenderer.renderShape(event.getPoseStack(), event.getMultiBufferSource().getBuffer(RenderType.lines()), lines, main.getX() - eye.x, main.getY() - eye.y, main.getZ() - eye.z, 0, 0, 0, 0.4F);
    }

    // ---------------------------------------------------------------- on the screen

    /** Just below the crosshair, never above the hotbar and not in the chat. */
    public static void hints(GuiGraphics graphics, DeltaTracker time) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ghost == null || minecraft.options.hideGui || !minecraft.options.getCameraType().isFirstPerson() || minecraft.screen != null) return;
        int middle = graphics.guiWidth() / 2, y = graphics.guiHeight() / 2 + 12;
        if (ghost.problem().isPresent()) for (FormattedCharSequence line : minecraft.font.split(ghost.problem().get(), Math.min(240, graphics.guiWidth() - 20))) {
            hint(graphics, line, middle, y, 0xFFFF7A6B);
            y += 11;
        }
        hint(graphics, Component.translatable("tradescope.stall.turn_hint", TURN.getTranslatedKeyMessage()).getVisualOrderText(), middle, y + 1, 0xFFD0D0D0);
    }

    /** On a dark ground, otherwise the frame of the stall runs through the letters. */
    private static void hint(GuiGraphics graphics, FormattedCharSequence text, int middle, int y, int color) {
        Font font = Minecraft.getInstance().font;
        int left = middle - font.width(text) / 2;
        graphics.fill(left - 3, y - 2, left + font.width(text) + 3, y + 9, 0x90000000);
        graphics.drawString(font, text, left, y, color, false);
    }

    /** Only the outer surface of a see-through stall. */
    private static final class Layers extends RenderType {
        static final RenderType DEPTH = layer("tradescope_stall_depth", DEPTH_WRITE), COLOR = layer("tradescope_stall_color", COLOR_WRITE);
        /** Also visible through the stall in front of it. */
        static final RenderType IN_THE_WAY = create("tradescope_in_the_way", DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 1536, CompositeState.builder().setShaderState(RENDERTYPE_LINES_SHADER)
            .setLineState(new LineStateShard(OptionalDouble.of(4))).setDepthTestState(NO_DEPTH_TEST).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

        private static RenderType layer(String name, WriteMaskStateShard writes) {
            return create(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 262_144, false, false, CompositeState.builder().setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_CULL_SHADER)
                .setTextureState(BLOCK_SHEET).setTransparencyState(TRANSLUCENT_TRANSPARENCY).setLightmapState(LIGHTMAP).setOverlayState(OVERLAY).setWriteMaskState(writes).createCompositeState(false));
        }

        private Layers() {
            super("", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 0, false, false, () -> {}, () -> {});
        }
    }
}
