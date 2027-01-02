package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.Stalls;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Tells shaders which block a face belongs to while it is drawn outside of the chunk. Without that they take every face for something that shines by itself: without shades, and a
 * real lantern does not glow. Only with Iris, asked by reflection, so it is not needed.
 */
final class ShaderBlocks {
    /** Any block without anything special, and one the shader knows nothing of, so it shines if it has full light. */
    static final int PLAIN = 1, SHINING = -1;
    @Nullable
    private static Class<?> builder;
    private static MethodHandle begin, settings, ids, apart, helpers, appearance, shadows, used;
    /** Asked for a lamp here, every stall says it has one: so it is known whether Iris asks at all. Not all versions do. */
    static final BlockPos NOWHERE = new BlockPos(0, -100_000, 0);
    @Nullable
    private static Boolean asks;
    /** Where Iris listens which block a face of the chunk belongs to. */
    private enum Listener { NONE, /** Since 1.8.13. */ RENDERER, /** Before that. */ BUFFERS }

    /** With anything but none the chunks take the light of stalls from {@link StallLight}, and every lamp there is the block it is. */
    private static Listener listener = Listener.NONE;

    static {
        if (Services.PLATFORM.isModLoaded("iris")) try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> all = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
            settings = lookup.findStaticGetter(all, "INSTANCE", all).asType(MethodType.methodType(Object.class));
            ids = lookup.unreflect(all.getMethod("getBlockStateIds")).asType(MethodType.methodType(Object.class, Object.class));
            apart = lookup.unreflect(all.getMethod("shouldUseSeparateAo")).asType(MethodType.methodType(boolean.class, Object.class));
            Class<?> platform = Class.forName("net.irisshaders.iris.platform.IrisPlatformHelpers");
            helpers = lookup.unreflect(platform.getMethod("getInstance")).asType(MethodType.methodType(Object.class));
            appearance = lookup.unreflect(platform.getMethod("getBlockAppearance", BlockAndTintGetter.class, BlockState.class, Direction.class, BlockPos.class));
            appearance = appearance.asType(MethodType.methodType(BlockState.class, Object.class, BlockAndTintGetter.class, BlockState.class, Direction.class, BlockPos.class));
            Class<?> found = Class.forName("net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder");
            begin = lookup.findVirtual(found, "beginBlock", MethodType.methodType(void.class, int.class, byte.class, byte.class, int.class, int.class, int.class))
                .asType(MethodType.methodType(void.class, Object.class, int.class, byte.class, byte.class, int.class, int.class, int.class));
            builder = found;
            listener = findListener();
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            used = lookup.unreflect(api.getMethod("isShaderPackInUse")).bindTo(api.getMethod("getInstance").invoke(null)).asType(MethodType.methodType(boolean.class));
            shadows = lookup.unreflect(api.getMethod("isRenderingShadowPass")).bindTo(api.getMethod("getInstance").invoke(null)).asType(MethodType.methodType(boolean.class));
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed(e);
        }
    }

    /** Iris draws the layers of a figure in the order they came only within a group, and it opens one for every entity of the world but for no block. */
    @Nullable
    private static Class<?> groups;
    private static MethodHandle startGroup, endGroup;

    static {
        if (Services.PLATFORM.isModLoaded("iris")) try {
            Class<?> found = Class.forName("net.irisshaders.batchedentityrendering.impl.Groupable");
            startGroup = MethodHandles.publicLookup().findVirtual(found, "maybeStartGroup", MethodType.methodType(boolean.class)).asType(MethodType.methodType(boolean.class, Object.class));
            endGroup = MethodHandles.publicLookup().findVirtual(found, "endGroup", MethodType.methodType(void.class)).asType(MethodType.methodType(void.class, Object.class));
            groups = found;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Constants.LOG.warn("This version of Iris cannot be told what belongs together. With shaders traders at a shop may be without parts of their clothes. ({})", e.toString());
        }
    }

    private ShaderBlocks() {}

    /** Everything drawn in here is one figure: what comes later lies above what came before. */
    static void asOne(MultiBufferSource buffers, Runnable figure) {
        boolean started = false;
        if (groups != null && groups.isInstance(buffers)) try {
            started = (boolean) startGroup.invokeExact((Object) buffers);
        } catch (Throwable e) {
            groups = null;
        }
        try {
            figure.run();
        } finally {
            if (started) try {
                endGroup.invokeExact((Object) buffers);
            } catch (Throwable e) {
                groups = null;
            }
        }
    }

    /** Asked once. Versions of Iris and Sodium nobody has seen yet may have none of this, then everything is as the game and Iris make it. */
    private static Listener findListener() {
        try {
            Class<?> renderer = Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer");
            if (!StallLight.Chunks.class.isAssignableFrom(renderer)) return Listener.NONE;
            if (listens(renderer, "net.irisshaders.iris.vertices.sodium.terrain.VertexEncoderInterface")) return Listener.RENDERER;
            if (listens(Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildBuffers"), "net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder")) return Listener.BUFFERS;
        } catch (ClassNotFoundException | LinkageError e) {
            return Listener.NONE;
        }
        return Listener.NONE;
    }

    /** Is the class really one of these, and can it be told everything? Before 1.8.13 the first of the two is there but has other methods. */
    private static boolean listens(Class<?> what, String name) {
        try {
            Class<?> wanted = Class.forName(name);
            wanted.getMethod("beginBlock", int.class, byte.class, byte.class, int.class, int.class, int.class);
            wanted.getMethod("restoreBlock");
            return wanted.isAssignableFrom(what);
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    private static void failed(Throwable e) {
        builder = null;
        Constants.LOG.warn("This version of Iris cannot be told which block is drawn. A shop may be a little brighter with shaders while it is rebuilt. ({})", e.toString());
    }

    static boolean areUsed() {
        return builder != null;
    }

    /** Has somebody chosen a shader pack? Not only the mod for it. */
    static boolean isShaderOn() {
        if (used == null) return false;
        try {
            return (boolean) used.invokeExact();
        } catch (Throwable e) {
            used = null;
            return false;
        }
    }

    /** Otherwise the light of the game is as good as it can be. */
    static boolean isLightOurs() {
        return listener != Listener.NONE && builder != null && isShaderOn();
    }

    static boolean doBuffersListen() {
        return listener == Listener.BUFFERS;
    }

    /** Is this picture taken from where the light is, or can nobody tell? */
    static boolean mayBeShadow() {
        if (!Services.PLATFORM.isModLoaded("iris")) return false;
        try {
            return shadows == null || (boolean) shadows.invokeExact();
        } catch (Throwable e) {
            shadows = null;
            return true;
        }
    }

    /** What the shader pack calls this lamp, if the lamps in the chunk are real ones for it as well. */
    static int of(BlockState state, BlockAndTintGetter level) {
        if (builder == null) return SHINING;
        try {
            if (listener != Listener.NONE) return id(state);
            if (asks == null) asks = ((BlockState) appearance.invokeExact((Object) helpers.invokeExact(), level, Stalls.block.defaultBlockState(), Direction.UP, NOWHERE)).is(Blocks.LANTERN);
            return asks ? id(state) : SHINING;
        } catch (Throwable e) {
            failed(e);
            return SHINING;
        }
    }

    /** Does the shader want the shade of a face beside its color (as its alpha) and not in it? */
    static boolean isShadeApart() {
        try {
            return isLightOurs() && (boolean) apart.invokeExact((Object) settings.invokeExact());
        } catch (Throwable e) {
            failed(e);
            return false;
        }
    }

    /** What the shader pack calls this block. */
    static int id(BlockState state) {
        try {
            return (Object) ids.invokeExact((Object) settings.invokeExact()) instanceof Object2IntMap<?> known ? known.getOrDefault((Object) state, SHINING) : SHINING;
        } catch (Throwable e) {
            failed(e);
            return SHINING;
        }
    }

    /** For everything that comes into this buffer from now on. @param x the block it lies in, counted like its corners */
    static void begin(VertexConsumer buffer, int block, int x, int y, int z) {
        if (builder == null || !builder.isInstance(buffer)) return;
        try {
            begin.invokeExact((Object) buffer, block, (byte) 0, (byte) 0, x, y, z);
        } catch (Throwable e) {
            failed(e);
        }
    }
}
