package com.drehverschluss.tradescope.client.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher.RenderSection;
import net.minecraft.core.SectionPos;

/**
 * One section of the world, 16 blocks in each direction: does what can be seen of it know a change already? The game builds sections on other threads, and what they looked like
 * before stays until that is done, a few pictures or much longer. Only on the main thread.
 */
public abstract class SectionWatch {
    /** What the game itself does not count, see RenderSectionMixin. */
    public interface Counted {
        /** How often it was begun to be built. */
        int tradescope$begun();

        /** Which one of them can be seen. */
        int tradescope$shown();
    }

    final SectionPos pos;

    private SectionWatch(SectionPos pos) {
        this.pos = pos;
    }

    static SectionWatch of(SectionPos pos) {
        SectionWatch watch = Sodium.isUsed() ? Sodium.isKnown() ? new Sodium(pos) : new Clock(pos) : Minecraft.getInstance().levelRenderer.viewArea == null ? new Clock(pos) : new Game(pos);
        watch.begin();
        return watch;
    }

    /** From now on: whatever is built after this knows the change. */
    abstract void begin();

    /** Does it show the change? */
    abstract boolean isDone();

    /** Will it be built at all? Nobody builds what is not in the picture. */
    abstract boolean isSeen();

    /** After how many pictures without an answer it is asked again. */
    int patience() {
        return 30;
    }

    /** Once more, if a request was lost: the world is asked only while a section is not being built for the first time. */
    void ask() {
        Minecraft.getInstance().levelRenderer.setSectionDirty(pos.x(), pos.y(), pos.z());
    }

    /** The game. */
    private static final class Game extends SectionWatch {
        @Nullable
        private RenderSection section;
        private int number;

        private Game(SectionPos pos) {
            super(pos);
        }

        @Nullable
        private RenderSection find() {
            LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
            return renderer.viewArea == null ? null : renderer.viewArea.getRenderSectionAt(pos.origin());
        }

        @Override
        void begin() {
            section = find();
            number = section == null ? 0 : ((Counted) section).tradescope$begun();
        }

        @Override
        boolean isDone() {
            RenderSection now = find();
            if (now == null) return true;
            if (now != section) { // everything is built anew
                begin();
                super.ask();
            }
            return ((Counted) now).tradescope$shown() > number;
        }

        /** Nobody has begun with it, so it is not in the picture. It is built all the same, then nothing old is there when somebody looks at it. */
        @Override
        void ask() {
            LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
            RenderSection now = find();
            if (now == null || !now.isDirty() || renderer.getSectionRenderDispatcher() == null) return;
            now.rebuildSectionAsync(renderer.getSectionRenderDispatcher(), new RenderRegionCache());
            now.setNotDirty();
        }

        @Override
        int patience() {
            return 2;
        }

        @Override
        boolean isSeen() {
            return true;
        }
    }

    /** Sodium builds sections by itself. It knows for every one in which picture its last work was given out, asked by reflection, so it is not needed. */
    private static final class Sodium extends SectionWatch {
        private static final String PACKAGE = "net.caffeinemc.mods.sodium.client.render.";
        private static Method instance, find, sectionBuilt, sectionShown, sectionVisible;
        private static Field manager, sections, picture;
        private static boolean looked, known;
        @Nullable
        private Object section;
        private int number;

        private Sodium(SectionPos pos) {
            super(pos);
        }

        static boolean isUsed() {
            return Services.PLATFORM.isModLoaded("sodium");
        }

        static boolean isKnown() {
            if (looked) return known;
            looked = true;
            try {
                Class<?> world = Class.forName(PACKAGE + "SodiumWorldRenderer"), sectionManager = Class.forName(PACKAGE + "chunk.RenderSectionManager"), one = Class.forName(PACKAGE + "chunk.RenderSection");
                instance = world.getMethod("instanceNullable");
                manager = field(world, "renderSectionManager");
                sections = field(sectionManager, "sectionByPosition");
                picture = field(sectionManager, "frame");
                find = sections.getType().getMethod("get", long.class);
                sectionVisible = sectionManager.getMethod("isSectionVisible", int.class, int.class, int.class);
                sectionBuilt = one.getMethod("isBuilt");
                sectionShown = one.getMethod("getLastUploadFrame");
                known = true;
            } catch (ReflectiveOperationException | RuntimeException e) {
                failed(e);
            }
            return known;
        }

        private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }

        private static void failed(Exception e) {
            known = false;
            Constants.LOG.warn("This version of Sodium does not tell when it has built a part of the world. Stalls wait a moment longer before they are rebuilt. ({})", e.toString());
        }

        @Nullable
        private static Object manager() throws ReflectiveOperationException {
            Object world = instance.invoke(null);
            return world == null ? null : manager.get(world);
        }

        @Nullable
        private Object find(@Nullable Object manager) throws ReflectiveOperationException {
            return manager == null ? null : find.invoke(sections.get(manager), pos.asLong());
        }

        @Override
        void begin() {
            try {
                Object manager = manager();
                section = find(manager);
                number = manager == null ? 0 : picture.getInt(manager);
            } catch (ReflectiveOperationException | RuntimeException e) {
                failed(e);
            }
        }

        @Override
        boolean isDone() {
            if (!known) return true;
            try {
                Object now = find(manager());
                if (now == null) return true;
                if (now != section) { // made after the change
                    section = now;
                    number = -1;
                }
                return number < 0 ? (boolean) sectionBuilt.invoke(now) : (int) sectionShown.invoke(now) > number;
            } catch (ReflectiveOperationException | RuntimeException e) {
                failed(e);
                return true;
            }
        }

        @Override
        boolean isSeen() {
            if (!known) return true;
            try {
                Object manager = manager();
                return manager != null && (boolean) sectionVisible.invoke(manager, pos.x(), pos.y(), pos.z());
            } catch (ReflectiveOperationException | RuntimeException e) {
                failed(e);
                return true;
            }
        }
    }

    /** Nobody can be asked: long enough for almost every computer. */
    private static final class Clock extends SectionWatch {
        private static final long WAIT = 1000;
        private long since;

        private Clock(SectionPos pos) {
            super(pos);
        }

        @Override
        void begin() {
            since = Util.getMillis();
        }

        @Override
        boolean isDone() {
            return Util.getMillis() - since > WAIT;
        }

        @Override
        boolean isSeen() {
            return true;
        }
    }
}
