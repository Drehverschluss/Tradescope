package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelResource;

/**
 * What lies ready for one owner after a stall was cleared away, in a file of its own beside the world. It is written at once with every change, before or after the other files as
 * {@link Clearing} needs it. Server thread only.
 *
 * <p>Items and villagers stay as they were saved: what cannot be read right now, because a mod is missing, simply goes on waiting.
 */
final class KeptStalls {
    /** @param market its marketplace, empty if it stood somewhere else, @param money in the smallest coin */
    record Bundle(String market, List<CompoundTag> items, List<CompoundTag> villagers, long money) {
        Bundle {
            items = List.copyOf(items);
            villagers = List.copyOf(villagers);
        }

        boolean isEmpty() {
            return items.isEmpty() && villagers.isEmpty() && money == 0;
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("market", market);
            tag.put("items", list(items));
            tag.put("villagers", list(villagers));
            if (money > 0) tag.putLong("money", money);
            return tag;
        }

        private static Bundle load(CompoundTag tag) {
            return new Bundle(tag.getString("market"), tags(tag, "items"), tags(tag, "villagers"), Math.max(0, tag.getLong("money")));
        }
    }

    /** Items are on their way to the owner. If the player was saved with this number, they have arrived, and only this is left. */
    private record Moving(UUID number, List<Bundle> left) {}

    /** Every owner there is a file for, read when the first one is needed. */
    private static final Map<UUID, KeptStalls> ALL = new HashMap<>();
    @Nullable
    private static MinecraftServer from;

    final UUID owner;
    private final Path file;
    private List<Bundle> bundles = List.of();
    /** Stalls that were cleared away. If one of them comes back out of an old file of the world, it is not real any more. */
    private final Set<UUID> gone = new HashSet<>();
    /** Villagers that were let out with these numbers have not arrived for sure: they are still in here, whatever stands in the world. */
    private final Set<UUID> uncertain = new HashSet<>();
    @Nullable
    private Moving moving;

    private KeptStalls(UUID owner, Path file) {
        this.owner = owner;
        this.file = file;
    }

    // ---------------------------------------------------------------- finding

    static void clear() {
        ALL.clear();
        from = null;
    }

    private static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(Constants.MOD_ID + "_kept_stalls");
    }

    private static Map<UUID, KeptStalls> all(MinecraftServer server) {
        if (from == server) return ALL;
        ALL.clear();
        from = server;
        Path folder = folder(server);
        if (!Files.isDirectory(folder)) return ALL;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".dat")).toList()) read(file);
        } catch (IOException e) {
            Constants.LOG.error("The shops that were cleared away cannot be read from {}", folder, e);
        }
        return ALL;
    }

    private static void read(Path file) {
        String name = file.getFileName().toString();
        try {
            KeptStalls kept = new KeptStalls(UUID.fromString(name.substring(0, name.length() - 4)), file);
            kept.load(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
            ALL.put(kept.owner, kept);
        } catch (IOException | RuntimeException e) {
            Constants.LOG.error("{} cannot be read. It is left as it is, nothing more is written to it", file, e);
        }
    }

    /** Null if nothing was ever kept for this player. */
    @Nullable
    static KeptStalls find(MinecraftServer server, UUID owner) {
        return all(server).get(owner);
    }

    /** Null if there is a file that cannot be read: it must not be replaced. */
    @Nullable
    static KeptStalls findOrCreate(MinecraftServer server, UUID owner) {
        KeptStalls known = find(server, owner);
        Path file = folder(server).resolve(owner + ".dat");
        if (known != null || Files.exists(file)) return known;
        KeptStalls kept = new KeptStalls(owner, file);
        ALL.put(owner, kept);
        return kept;
    }

    /** How many players have something to collect. */
    static int waiting(MinecraftServer server) {
        return (int) all(server).values().stream().filter(kept -> !kept.isEmpty()).count();
    }

    static boolean isGone(MinecraftServer server, UUID owner, UUID stall) {
        KeptStalls kept = find(server, owner);
        return kept != null && kept.gone.contains(stall);
    }

    /** Out of a file of the world, but this villager lies in here. */
    static boolean holds(MinecraftServer server, UUID villager, @Nullable Handed.Mark mark) {
        for (KeptStalls kept : all(server).values()) {
            if (mark != null && kept.owner.equals(mark.owner()) && kept.uncertain.contains(mark.number())) return true;
            for (Bundle bundle : kept.bundles) for (CompoundTag one : bundle.villagers) if (one.hasUUID(Entity.UUID_TAG) && one.getUUID(Entity.UUID_TAG).equals(villager)) return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- changing, each of them writes at once

    List<Bundle> bundles() {
        return bundles;
    }

    boolean isEmpty() {
        return bundles.isEmpty();
    }

    /** A stall comes in. False if it could not be written, then nothing has changed. */
    boolean add(UUID stall, Bundle bundle) {
        List<Bundle> before = bundles;
        Moving beforeMoving = moving;
        bundles = with(bundles, bundle);
        // The owner has not been here since a crash: whatever comes out of that, this is there as well.
        if (moving != null) moving = new Moving(moving.number, with(moving.left, bundle));
        gone.add(stall);
        if (write()) return true;
        bundles = before;
        moving = beforeMoving;
        gone.remove(stall);
        return false;
    }

    private static List<Bundle> with(List<Bundle> bundles, Bundle more) {
        List<Bundle> now = new ArrayList<>(bundles);
        now.add(more);
        return List.copyOf(now);
    }

    /** The owner is here: did the items of the last time arrive before the server has crashed? */
    void settle(@Nullable Handed.Mark mark) {
        if (moving == null) return;
        if (mark != null && mark.number().equals(moving.number)) bundles = moving.left;
        moving = null;
    }

    /**
     * Before the owner gets anything: from now on the file knows both answers. False if it could not be written.
     *
     * @param number     the owner is saved with it together with the items
     * @param left       without these items
     * @param villagers  numbers of the villagers that are let out
     */
    boolean begin(UUID number, List<Bundle> left, Set<UUID> villagers) {
        moving = new Moving(number, List.copyOf(left));
        uncertain.addAll(villagers);
        if (write()) return true;
        moving = null;
        uncertain.removeAll(villagers);
        return false;
    }

    /** Nothing has come of it. */
    void cancel(Set<UUID> villagers) {
        moving = null;
        uncertain.removeAll(villagers);
        write();
    }

    /** Everything is where it should be, and saved there. If this cannot be written, the file still knows both answers. */
    void finish(List<Bundle> left, Set<UUID> villagers) {
        bundles = left.stream().filter(bundle -> !bundle.isEmpty()).toList();
        moving = null;
        uncertain.removeAll(villagers);
        write();
    }

    // ---------------------------------------------------------------- the file

    private static ListTag list(List<CompoundTag> tags) {
        ListTag list = new ListTag();
        tags.forEach(tag -> list.add(tag.copy()));
        return list;
    }

    private static List<CompoundTag> tags(CompoundTag from, String key) {
        return from.getList(key, Tag.TAG_COMPOUND).stream().map(tag -> (CompoundTag) tag).toList();
    }

    private static ListTag numbers(Set<UUID> numbers) {
        ListTag list = new ListTag();
        numbers.forEach(number -> list.add(NbtUtils.createUUID(number)));
        return list;
    }

    private void load(CompoundTag tag) {
        bundles = tags(tag, "bundles").stream().map(Bundle::load).toList();
        for (Tag number : tag.getList("gone", Tag.TAG_INT_ARRAY)) gone.add(NbtUtils.loadUUID(number));
        for (Tag number : tag.getList("uncertain", Tag.TAG_INT_ARRAY)) uncertain.add(NbtUtils.loadUUID(number));
        if (tag.hasUUID("moving")) moving = new Moving(tag.getUUID("moving"), tags(tag, "left").stream().map(Bundle::load).toList());
    }

    /** Completely or not at all, and really on the disk when this returns. */
    private boolean write() {
        CompoundTag tag = NbtUtils.addCurrentDataVersion(new CompoundTag());
        tag.put("bundles", list(bundles.stream().map(Bundle::save).toList()));
        tag.put("gone", numbers(gone));
        tag.put("uncertain", numbers(uncertain));
        if (moving != null) {
            tag.putUUID("moving", moving.number);
            tag.put("left", list(moving.left.stream().map(Bundle::save).toList()));
        }
        Path draft = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(tag, draft);
            try (FileChannel channel = FileChannel.open(draft, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(draft, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException e) {
            Constants.LOG.error("{} cannot be written", file, e);
            return false;
        }
    }
}
