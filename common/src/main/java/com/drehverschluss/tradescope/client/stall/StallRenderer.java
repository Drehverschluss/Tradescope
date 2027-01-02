package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.client.ClientSales;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.skin.SignPlace;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallWorker;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * The only things of a stall that are drawn every frame: what moves ({@link StallMotions}), and the owner or a villager behind the counter and the sign above, those only in free
 * sight. Everything else is part of the chunk.
 * The sign is no name tag of an entity on purpose: mods that show those through walls leave it alone.
 */
public class StallRenderer implements BlockEntityRenderer<StallEntity> {
    /** Are the figure and the sign in sight? Looked up a few times a second. */
    private record Sight(long until, boolean figure, boolean sign) {}

    /** Blocks from which a stall without anything that moves is looked at at all. */
    private static final int NEAR = 136;
    private static final int SIGHT_TICKS = 5;
    /** Blocks from which the name of a merchant can be read. */
    private static final double NAME_DISTANCE = 6;
    /** Blocks per pixel of the letters, and the height of a line of the sign. */
    private static final float LETTERS = 0.025F, LINE = 10 * LETTERS;
    /** Blocks the lower edge of the sign stays above everything of the stall in the picture, and so far it may come to the front. */
    private static final double EDGE = 0.06, TO_FRONT = 2;
    private final OwnerFigure owner;
    private final Font font;
    private final Map<StallEntity, Sight> sights = new WeakHashMap<>();

    public StallRenderer(BlockEntityRendererProvider.Context context) {
        owner = new OwnerFigure(context.getModelSet());
        font = context.getFont();
    }

    @Override
    public void render(StallEntity stall, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double distance = Math.sqrt(room(stall).distanceToSqr(eye));
        Rebuild rebuild = StallBuilding.of(stall);
        if (rebuild != null) rebuild.drawn = true;
        if (rebuild != null && rebuild.isWhole()) rebuild.drawMoving(partialTick, pose, stall.getBlockPos(), buffers);
        else StallMotions.draw(stall, distance, partialTick, pose, buffers); // wherever the merchant is: the dragon sits on the roof
        StallData data = stall.look().data();
        StallWorker.Shown worker = data.keeper() == StallData.Keeper.VILLAGER ? stall.look().worker().orElse(null) : null;
        if (worker == null && (data.owner().isEmpty() || data.keeper() != StallData.Keeper.OWNER)) return;
        // While somebody breaks the main part, the game draws cracks over everything that uses its own buffers here, also over the face.
        if (!(buffers instanceof MultiBufferSource.BufferSource)) buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        Rebuild.Stand stand = stall.tier().keeper().map(at -> new Rebuild.Stand(StallSpace.toWorld(stall.facing(), at.x, at.y, at.z), stall.facing())).orElse(null);
        if (rebuild != null) stand = rebuild.stand(stall.getLevel(), stand);
        Vec3 place = stand == null ? null : stand.place();
        boolean figure = place != null && distance <= ClientServices.CLIENT.stallFigureDistance();
        boolean sign = worker == null && distance <= ClientServices.CLIENT.stallNameDistance() && ClientServices.CLIENT.stallNameDistance() > 0 && Minecraft.renderNames();
        boolean sale = worker != null && place != null && distance <= SaleSign.distance() && ClientSales.isAtStall(stall.getBlockPos());
        if (!figure && !sign && !sale) return;
        Sight sight = sight(stall, eye, place);
        if (figure && sight.figure && worker != null) StallVillagers.draw(stall, worker, place, stand.facing(), partialTick, pose, buffers, lightAt(stall, place));
        else if (figure && sight.figure) figure(stall, data.owner().get(), stand, pose, buffers);
        if (sign && sight.sign) sign(stall, eye, pose, buffers, light);
        if (worker == null || !sight.figure) return;
        Vec3 from = eye.subtract(Vec3.atLowerCornerOf(stall.getBlockPos()));
        if (looksAt(stall, place)) name(stall, worker.title(), place, from, pose, buffers, light);
        else if (sale && SaleSign.isInFront(from, place, stand.facing().toYRot())) saleSign(stall, place, from, pose, buffers);
    }

    /** Standing as in the model file. */
    private void figure(StallEntity stall, ResolvableProfile owner, Rebuild.Stand stand, PoseStack pose, MultiBufferSource buffers) {
        Vec3 place = stand.place();
        pose.pushPose();
        pose.translate(place.x, place.y, place.z);
        pose.mulPose(Axis.YP.rotationDegrees(180 - stand.facing().toYRot()));
        this.owner.draw(owner, pose, buffers, lightAt(stall, place), -1);
        pose.popPose();
    }

    /** At the head. */
    private static int lightAt(StallEntity stall, Vec3 place) {
        return StallLight.atMost(LevelRenderer.getLightColor(stall.getLevel(), BlockPos.containing(Vec3.atLowerCornerOf(stall.getBlockPos()).add(place).add(0, 1.5, 0))));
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
        Sign above = seenSign(stall, eye);
        Vec3 bottom = corner.add(above == null ? Vec3.ZERO : above.place);
        double size = above == null ? 1 : above.size;
        Vec3 across = new Vec3(eye.z - bottom.z, 0, bottom.x - eye.x).normalize().scale(signWidth(stall) * 0.45 * size);
        boolean sign = false;
        if (above != null) for (int line = 0; line < signLines(stall).size(); line++) for (int end = -1; end <= 1; end++) sign = sign || free(stall.getLevel(), eye, bottom.add(across.scale(end)).add(0, (line + 0.5) * LINE * size, 0));
        Sight sight = new Sight(now + SIGHT_TICKS, figure, sign);
        sights.put(stall, sight);
        return sight;
    }

    private static boolean free(Level level, Vec3 eye, Vec3 point) {
        return level.clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    // ---------------------------------------------------------------- the name of a merchant

    /** The crosshair is on the villager, and near enough. */
    private static boolean looksAt(StallEntity stall, Vec3 place) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getCameraEntity() == null || !Minecraft.renderNames() || ClientServices.CLIENT.stallNameDistance() == 0) return false;
        Vec3 feet = StallVillagers.feet(stall, place), eye = minecraft.getCameraEntity().getEyePosition(1);
        if (eye.distanceTo(feet.add(0, 1.6, 0)) > NAME_DISTANCE) return false;
        if (minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = stall.getLevel().getBlockState(hit.getBlockPos());
            if (state.is(Stalls.block)) return Stalls.find(stall.getLevel(), hit.getBlockPos(), state) == stall && stall.isMeantAt(hit.getLocation());
        }
        return new AABB(feet.x - 0.35, feet.y + 0.9, feet.z - 0.35, feet.x + 0.35, feet.y + 2.1, feet.z + 0.35).clip(eye, eye.add(minecraft.getCameraEntity().getViewVector(1).scale(NAME_DISTANCE))).isPresent();
    }

    /**
     * Above its hat like at every villager, and as large. But it is drawn just in front of the stall and smaller by as much as it is nearer, otherwise lanterns and garlands hide
     * parts of it. Nothing of it shines through a wall.
     */
    private void name(StallEntity stall, Component name, Vec3 place, Vec3 eye, PoseStack pose, MultiBufferSource buffers, int light) {
        Vec3 above = place.add(0, 2.25, 0), at = inFront(stall, eye, above);
        float size = (float) (eye.distanceTo(at) / eye.distanceTo(above)) * LETTERS;
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        pose.scale(size, -size, -size); // the background lies behind the letters
        write(name.getVisualOrderText(), 0, pose, buffers, light);
        pose.popPose();
    }

    /**
     * White letters in the middle. Without shaders exactly like the names of the game, also as dark at night. A shader makes them grey and lets their ground nearly vanish, so nobody can
     * read them in front of the sky: there they have full light and a darker ground. What somebody has set for the ground of all texts always counts.
     */
    private void write(FormattedCharSequence line, float y, PoseStack pose, MultiBufferSource buffers, int light) {
        boolean shader = ShaderBlocks.isShaderOn();
        int background = (int) (Minecraft.getInstance().options.getBackgroundOpacity(shader ? 0.6F : 0.25F) * 255) << 24;
        font.drawInBatch(line, -font.width(line) / 2F, y, -1, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, background, shader ? LightTexture.FULL_BRIGHT : light);
    }

    /** On the way to the eye, just in front of everything that belongs to the stall. */
    private static Vec3 inFront(StallEntity stall, Vec3 eye, Vec3 above) {
        return room(stall).move(Vec3.atLowerCornerOf(stall.getBlockPos()).scale(-1)).inflate(0.1).clip(eye, above).orElseGet(() -> above.lerp(eye, 0.5));
    }

    /** The merchant has something on sale: at the same place as its name. */
    private static void saleSign(StallEntity stall, Vec3 place, Vec3 eye, PoseStack pose, MultiBufferSource buffers) {
        Vec3 above = place.add(0, 2.1, 0), at = inFront(stall, eye, above);
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        SaleSign.draw(pose, buffers, (float) (eye.distanceTo(at) / eye.distanceTo(above)));
        pose.popPose();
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

    /** The middle of its lower edge, above the roof or the head of the owner, seen from the corner of the main part. Null: there is no sign while a new stall is built. */
    @Nullable
    private static Vec3 signPlace(StallEntity stall) {
        Rebuild rebuild = StallBuilding.of(stall);
        if (rebuild != null && rebuild.isWhole()) return rebuild.top(2);
        StallGeometry geometry = StallGeometry.of(stall.look().data());
        return StallSpace.toWorld(stall.facing(), 0, Math.max(geometry == null ? 0 : geometry.top(stall.look().data()), 34) + 2, 0);
    }

    /** @param place the middle of its lower edge, seen from the corner of the main part, @param size 1: as large as the name of a player */
    private record Sign(Vec3 place, double size) {}

    /** As somebody sees it from here: in front of everything of its own stall, but as high and as large in the picture as ever. */
    @Nullable
    private static Sign seenSign(StallEntity stall, Vec3 eye) {
        Vec3 place = signPlace(stall);
        StallGeometry geometry = StallGeometry.of(stall.look().data());
        if (place == null || geometry == null) return place == null ? null : new Sign(place, 1);
        Vec3 from = eye.subtract(Vec3.atLowerCornerOf(stall.getBlockPos())), way = place.subtract(from);
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 to = Vec3.directionFromRotation(0, camera.getYRot()), looks = new Vec3(camera.getLookVector());
        double[] points = geometry.skyline(stall.facing()).clone();
        for (int i = 0; i < points.length; i += 3) {
            points[i] -= from.x;
            points[i + 1] -= from.y;
            points[i + 2] -= from.z;
        }
        double left = SignPlace.way(points, way.x, way.y - EDGE, way.z, to.x, to.z);
        if (left >= 1) return new Sign(place, 1);
        // Seen from below it is not as much nearer as the way over the ground is shorter
        Vec3 now = new Vec3(way.x * left, way.y, way.z * left);
        double deep = way.dot(looks);
        return new Sign(from.add(now), deep <= 0 ? left : Math.clamp(now.dot(looks) / deep, left, 1));
    }

    /** Looks like the name of a player, but nothing of it shines through a wall. */
    private void sign(StallEntity stall, Vec3 eye, PoseStack pose, MultiBufferSource buffers, int light) {
        List<FormattedCharSequence> lines = signLines(stall);
        Sign seen = seenSign(stall, eye);
        if (seen == null) return;
        Vec3 place = seen.place;
        float size = (float) seen.size;
        pose.pushPose();
        pose.translate(place.x, place.y + lines.size() * LINE * size, place.z);
        pose.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        pose.scale(LETTERS * size, -LETTERS * size, -LETTERS * size); // the background lies behind the letters
        for (int line = 0; line < lines.size(); line++) if (font.width(lines.get(line)) > 0) write(lines.get(line), line * 10 + 1, pose, buffers, light);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return NEAR;
    }

    /** What moves is there as long as the stall itself is: a dragon without wings looks broken from every distance. */
    @Override
    public boolean shouldRender(StallEntity stall, Vec3 eye) {
        double most = StallMotions.of(stall) == null ? NEAR : Math.max(NEAR, (Minecraft.getInstance().options.getEffectiveRenderDistance() + 3) * 16);
        return Vec3.atCenterOf(stall.getBlockPos()).closerThan(eye, most);
    }

    /**
     * The game leaves out what belongs to a section of the world nobody sees. The main part is at the bottom, but the dragon can be in the section above it. Asked on other threads
     * while a section is built.
     */
    @Override
    public boolean shouldRenderOffScreen(StallEntity stall) {
        return StallMotions.of(stall) != null;
    }

    /**
     * The loader asks for it, and mods that leave out what is hidden (Entity Culling): the whole stall with its sign, not only the block of the main part. If this were
     * smaller, the sign would be gone while only the counter is hidden.
     */
    public AABB getRenderBoundingBox(StallEntity stall) {
        AABB room = room(stall);
        MovingParts parts = StallMotions.of(stall);
        if (parts != null) room = room.minmax(parts.room(stall.facing()).move(stall.getBlockPos()));
        Rebuild rebuild = StallBuilding.of(stall);
        if (rebuild != null) room = room.minmax(rebuild.room());
        Vec3 above = stall.look().data().keeper() != StallData.Keeper.OWNER ? null : signPlace(stall);
        if (above == null) return room;
        Vec3 bottom = Vec3.atLowerCornerOf(stall.getBlockPos()).add(above);
        double half = signWidth(stall) / 2;
        return room.minmax(new AABB(bottom.x - half, bottom.y, bottom.z - half, bottom.x + half, bottom.y + signLines(stall).size() * LINE, bottom.z + half).inflate(TO_FRONT, 0, TO_FRONT));
    }

    private static AABB room(StallEntity stall) {
        // From the first part to the last one: they are opposite corners
        return new AABB(stall.getBlockPos().offset(StallSpace.offset(stall.facing(), 0))).minmax(new AABB(stall.getBlockPos().offset(StallSpace.offset(stall.facing(), StallSpace.PARTS - 1))));
    }
}
