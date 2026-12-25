package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * The only things of a stall that are drawn every frame: the owner behind the counter and the sign above, both only in free sight. Everything else is part of the chunk.
 * The sign is no name tag of an entity on purpose: mods that show those through walls leave it alone.
 */
public class StallRenderer implements BlockEntityRenderer<StallEntity> {
    /** Are the figure and the sign in sight? Looked up a few times a second. */
    private record Sight(long until, boolean figure, boolean sign) {}

    private static final int SIGHT_TICKS = 5;
    /** Blocks per pixel of the letters, and the height of a line of the sign. */
    private static final float LETTERS = 0.025F, LINE = 10 * LETTERS;
    private final PlayerModel<AbstractClientPlayer> wide, slim;
    private final Font font;
    private final Map<StallEntity, Sight> sights = new WeakHashMap<>();

    public StallRenderer(BlockEntityRendererProvider.Context context) {
        wide = figure(context, false);
        slim = figure(context, true);
        font = context.getFont();
    }

    private static PlayerModel<AbstractClientPlayer> figure(BlockEntityRendererProvider.Context context, boolean slim) {
        PlayerModel<AbstractClientPlayer> model = new PlayerModel<>(context.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim);
        model.young = false;
        return model;
    }

    @Override
    public void render(StallEntity stall, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = Math.sqrt(room(stall).distanceToSqr(eye));
        StallData data = stall.look().data();
        if (data.owner().isEmpty() || data.keeper() != StallData.Keeper.OWNER) return;
        // While somebody breaks the main part, the game draws cracks over everything that uses its own buffers here, also over the face.
        if (!(buffers instanceof MultiBufferSource.BufferSource)) buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        Vec3 place = stall.tier().keeper().map(at -> StallSpace.toWorld(stall.facing(), at.x, at.y, at.z)).orElse(null);
        boolean figure = place != null && distance <= ClientServices.CLIENT.stallFigureDistance();
        boolean sign = distance <= ClientServices.CLIENT.stallNameDistance() && ClientServices.CLIENT.stallNameDistance() > 0 && Minecraft.renderNames();
        if (!figure && !sign) return;
        Sight sight = sight(stall, eye, place);
        if (figure && sight.figure) figure(stall, data.owner().get(), place, pose, buffers);
        if (sign && sight.sign) sign(stall, pose, buffers, light);
    }

    /** Like a player, without armor and cape, standing as in the model file. */
    private void figure(StallEntity stall, ResolvableProfile owner, Vec3 place, PoseStack pose, MultiBufferSource buffers) {
        PlayerSkin skin = owner.id().isPresent() ? Minecraft.getInstance().getSkinManager().getInsecureSkin(owner.gameProfile()) : DefaultPlayerSkin.get(owner.gameProfile());
        pose.pushPose();
        pose.translate(place.x, place.y, place.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - stall.facing().toYRot()));
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501F, 0);
        int light = LevelRenderer.getLightColor(stall.getLevel(), BlockPos.containing(Vec3.atLowerCornerOf(stall.getBlockPos()).add(place).add(0, 1.5, 0)));
        (skin.model() == PlayerSkin.Model.SLIM ? slim : wide).renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** Not behind walls. The stall itself never is in the way. */
    private Sight sight(StallEntity stall, Vec3 eye, @Nullable Vec3 place) {
        long now = stall.getLevel().getGameTime();
        Sight known = sights.get(stall);
        if (known != null && now < known.until && known.until - now <= SIGHT_TICKS) return known;
        Vec3 corner = Vec3.atLowerCornerOf(stall.getBlockPos());
        boolean figure = false;
        // head, shoulders and belly
        if (place != null) for (double[] point : new double[][] {{0, 1.8, 0}, {0.3, 1.4, 0.3}, {-0.3, 1.4, -0.3}, {0, 0.9, 0}}) figure = figure || free(stall.getLevel(), eye, corner.add(place).add(point[0], point[1], point[2]));
        // The sign has its own answer: above a high stall it can be seen while the counter is hidden. Its middle and both ends, every line of it.
        Vec3 bottom = corner.add(signPlace(stall));
        Vec3 across = new Vec3(eye.z - bottom.z, 0, bottom.x - eye.x).normalize().scale(signWidth(stall) * 0.45);
        boolean sign = false;
        for (int line = 0; line < signLines(stall).size(); line++) for (int end = -1; end <= 1; end++) sign = sign || free(stall.getLevel(), eye, bottom.add(across.scale(end)).add(0, (line + 0.5) * LINE, 0));
        Sight sight = new Sight(now + SIGHT_TICKS, figure, sign);
        sights.put(stall, sight);
        return sight;
    }

    private static boolean free(Level level, Vec3 eye, Vec3 point) {
        return level.clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    // ---------------------------------------------------------------- the sign

    /** What is written above the stall, from top to bottom. More lines grow upwards, everything here counts with them. */
    private static List<FormattedCharSequence> signLines(StallEntity stall) {
        return StallSign.lines(stall.look().data().text(), stall.look().data().ownerName());
    }

    /** In blocks. */
    private double signWidth(StallEntity stall) {
        return signLines(stall).stream().mapToInt(font::width).max().orElse(0) * LETTERS;
    }

    /** The middle of its lower edge, above the roof or the head of the owner, seen from the corner of the main part. */
    private static Vec3 signPlace(StallEntity stall) {
        StallGeometry geometry = StallGeometry.of(stall.look().data());
        return StallSpace.toWorld(stall.facing(), 0, Math.max(geometry == null ? 0 : geometry.top(stall.look().data()), 34) + 2, 0);
    }

    /** Looks like the name of a player, but nothing of it shines through a wall. */
    private void sign(StallEntity stall, PoseStack pose, MultiBufferSource buffers, int light) {
        List<FormattedCharSequence> lines = signLines(stall);
        Vec3 place = signPlace(stall);
        int background = (int) (Minecraft.getInstance().options.getBackgroundOpacity(0.25F) * 255) << 24;
        pose.pushPose();
        pose.translate(place.x, place.y + lines.size() * LINE, place.z);
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        pose.scale(LETTERS, -LETTERS, -LETTERS); // the background lies behind the letters
        for (int line = 0; line < lines.size(); line++) if (font.width(lines.get(line)) > 0) font.drawInBatch(lines.get(line), -font.width(lines.get(line)) / 2F, line * 10 + 1, -1, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, background, light);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 136;
    }

    /**
     * The loader asks for it, and mods that leave out what is hidden (Entity Culling): the whole stall with its sign, not only the block of the main part. If this were
     * smaller, the sign would be gone while only the counter is hidden.
     */
    public AABB getRenderBoundingBox(StallEntity stall) {
        AABB room = room(stall);
        if (stall.look().data().keeper() != StallData.Keeper.OWNER) return room;
        Vec3 bottom = Vec3.atLowerCornerOf(stall.getBlockPos()).add(signPlace(stall));
        double half = signWidth(stall) / 2;
        return room.minmax(new AABB(bottom.x - half, bottom.y, bottom.z - half, bottom.x + half, bottom.y + signLines(stall).size() * LINE, bottom.z + half));
    }

    private static AABB room(StallEntity stall) {
        AABB box = new AABB(stall.getBlockPos());
        for (int part = 0; part < StallSpace.PARTS; part++) box = box.minmax(new AABB(stall.getBlockPos().offset(StallSpace.offset(stall.facing(), part))));
        return box;
    }
}
