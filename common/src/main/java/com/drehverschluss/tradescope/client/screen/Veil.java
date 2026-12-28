package com.drehverschluss.tradescope.client.screen;

import com.drehverschluss.tradescope.Constants;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

/**
 * Items in violet with a golden question mark: nobody shall take the picture for the item itself. The game draws the item once, into a picture nobody sees, and that is dyed. So
 * it works for every item, also for three-dimensional ones and those of resource packs, and no dyed picture of the game comes along with Tradescope.
 */
public final class Veil {
    private static final int SIZE = 16, MOST = 64;
    /** From the darkest to the brightest spot of the item. */
    private static final int[] DARK = {58, 30, 98}, BRIGHT = {186, 138, 250};
    private static final int MARK = 0xFFFFCE46, EDGE = 0xFF1E0E30;
    private static final String[] QUESTION = {"###", "..#", ".##", "...", ".#."};

    /** @param marked with the question mark in the picture itself */
    private record Key(ItemStack stack, int scale, boolean marked) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && scale == key.scale && marked == key.marked && ItemStack.isSameItemSameComponents(stack, key.stack);
        }

        @Override
        public int hashCode() {
            return 31 * ItemStack.hashItemAndComponents(stack) + scale;
        }
    }

    /** The ones used last. */
    private static final Map<Key, ResourceLocation> PICTURES = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, ResourceLocation> eldest) {
            if (size() <= MOST) return false;
            Minecraft.getInstance().getTextureManager().release(eldest.getValue());
            return true;
        }
    };
    private static int number;

    private Veil() {}

    /** Another resource pack: the items look different now. */
    public static void clear() {
        PICTURES.values().forEach(Minecraft.getInstance().getTextureManager()::release);
        PICTURES.clear();
        WHOLE.values().forEach(picture -> Minecraft.getInstance().getTextureManager().release(picture.texture()));
        WHOLE.clear();
        WANTED.clear();
    }

    // ---------------------------------------------------------------- for closed mystery goods, which are drawn like any other item

    /** @param solid by row and column: is there anything to see in this sixteenth of the picture? */
    public record Whole(ResourceLocation texture, boolean[][] solid) {}

    /** Not thrown away before the resource packs change: a model holds on to them. There are only a few kinds of goods. */
    private static final Map<Key, Whole> WHOLE = new java.util.HashMap<>();
    private static final java.util.Set<Key> WANTED = new java.util.LinkedHashSet<>();

    /** The dyed picture with its question mark, null as long as it is not there yet: it cannot be made while something else is being drawn. */
    @javax.annotation.Nullable
    public static Whole whole(ItemStack stack) {
        ItemStack plain = stack.copyWithCount(1);
        plain.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false);
        Key key = new Key(plain, Math.max(1, (int) Math.ceil(Minecraft.getInstance().getWindow().getGuiScale())), true);
        Whole whole = WHOLE.get(key);
        if (whole == null) WANTED.add(key);
        return whole;
    }

    /** Before every frame. */
    public static void prepare() {
        if (WANTED.isEmpty() || Minecraft.getInstance().level == null) return;
        GuiGraphics graphics = new GuiGraphics(Minecraft.getInstance(), Minecraft.getInstance().renderBuffers().bufferSource());
        for (Key key : java.util.List.copyOf(WANTED)) {
            NativeImage image = picture(graphics, key);
            mark(image, key.scale);
            boolean[][] solid = new boolean[SIZE][SIZE];
            for (int row = 0; row < SIZE; row++) for (int column = 0; column < SIZE; column++) solid[row][column] = image.getPixelRGBA(column * key.scale + key.scale / 2, row * key.scale + key.scale / 2) >>> 24 > 25;
            WHOLE.put(key, new Whole(register(image), solid));
        }
        WANTED.clear();
    }

    private static void mark(NativeImage image, int scale) {
        for (int pass = 0; pass < 2; pass++) for (int row = 0; row < QUESTION.length; row++) for (int column = 0; column < 3; column++) {
            if (QUESTION[row].charAt(column) != '#') continue;
            int around = pass == 0 ? 1 : 0, color = pass == 0 ? EDGE : MARK;
            for (int y = Math.max(0, 1 + row - around) * scale; y < (2 + row + around) * scale; y++) for (int x = Math.max(0, 1 + column - around) * scale; x < (2 + column + around) * scale; x++)
                image.setPixelRGBA(x, y, color & 0xFF00FF00 | color >> 16 & 255 | (color & 255) << 16); // blue is on the left here
        }
    }

    /** In the place of the item, 16 x 16. */
    static void draw(GuiGraphics graphics, ItemStack stack, int x, int y) {
        if (stack.isEmpty()) return;
        ItemStack plain = stack.copyWithCount(1);
        plain.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false); // it moves, the picture does not
        Key key = new Key(plain, Math.max(1, (int) Math.ceil(Minecraft.getInstance().getWindow().getGuiScale())), false);
        ResourceLocation picture = PICTURES.get(key);
        if (picture == null) PICTURES.put(key, picture = dyed(graphics, key));
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 150); // like items of the game
        graphics.blit(picture, x, y, SIZE, SIZE, 0, 0, 1, 1, 1, 1);
        graphics.pose().translate(0, 0, 160);
        for (int pass = 0; pass < 2; pass++) for (int row = 0; row < QUESTION.length; row++) for (int column = 0; column < 3; column++) {
            if (QUESTION[row].charAt(column) != '#') continue;
            int left = x + 1 + column, top = y + 1 + row;
            if (pass == 0) graphics.fill(Math.max(x, left - 1), Math.max(y, top - 1), left + 2, top + 2, EDGE);
            else graphics.fill(left, top, left + 1, top + 1, MARK);
        }
        graphics.pose().popPose();
    }

    private static ResourceLocation dyed(GuiGraphics graphics, Key key) {
        return register(picture(graphics, key));
    }

    private static ResourceLocation register(NativeImage image) {
        ResourceLocation name = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "veil/" + number++);
        Minecraft.getInstance().getTextureManager().register(name, new DynamicTexture(image));
        return name;
    }

    private static NativeImage picture(GuiGraphics graphics, Key key) {
        graphics.flush();
        int size = SIZE * key.scale;
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget target = new TextureTarget(size, size, true, Minecraft.ON_OSX);
        NativeImage image = new NativeImage(size, size, false);
        Matrix4fStack view = RenderSystem.getModelViewStack();
        boolean cut = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST); // the list around it: it would also cut what is cleared here
        RenderSystem.backupProjectionMatrix();
        view.pushMatrix();
        try {
            if (cut) GL11.glDisable(GL11.GL_SCISSOR_TEST);
            target.setClearColor(0, 0, 0, 0);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, SIZE, SIZE, 0, 1000, 21000), VertexSorting.ORTHOGRAPHIC_Z);
            view.identity().translate(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            GuiGraphics own = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            own.renderItem(key.stack, 0, 0);
            own.flush();
            RenderSystem.bindTexture(target.getColorTextureId());
            image.downloadTexture(0, false);
            image.flipY();
        } catch (RuntimeException e) { // the model of another mod
            Constants.LOG.warn("Cannot draw {}: {}", key.stack, e.toString());
        } finally {
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            target.destroyBuffers();
            minecraft.getMainRenderTarget().bindWrite(true);
            if (cut) GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
        dye(image);
        return image;
    }

    private static void dye(NativeImage image) {
        float least = 255, most = 0;
        for (int pixel : image.getPixelsRGBA()) {
            if (pixel >>> 24 == 0) continue;
            float gray = gray(pixel);
            least = Math.min(least, gray);
            most = Math.max(most, gray);
        }
        float span = Math.max(1, most - least);
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int pixel = image.getPixelRGBA(x, y), alpha = pixel >>> 24;
            if (alpha == 0) continue;
            float share = (gray(pixel) - least) / span;
            int color = 0;
            for (int i = 2; i >= 0; i--) color = color << 8 | Math.round(DARK[i] + (BRIGHT[i] - DARK[i]) * share); // blue is on the left here
            image.setPixelRGBA(x, y, alpha << 24 | color);
        }
    }

    private static float gray(int pixel) {
        return ((pixel & 255) + (pixel >> 8 & 255) + (pixel >> 16 & 255)) / 3F;
    }
}
