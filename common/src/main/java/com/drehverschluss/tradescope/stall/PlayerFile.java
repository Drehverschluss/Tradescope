package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.coin.Purse;
import com.drehverschluss.tradescope.mixin.MinecraftServerAccessor;
import com.drehverschluss.tradescope.mixin.PlayerListAccessor;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

/** Saves one player right now. Server thread only. */
public final class PlayerFile {
    /** Milliseconds. Usually the file is there at the first look, a mod that writes later takes a few of them. */
    private static final int PATIENCE = 1000, PAUSE = 2;

    private PlayerFile() {}

    /**
     * What the player has now is in the file afterwards, before anything else is saved that depends on it. Some mods (Fast Async World Save) hand the writing over to a thread of
     * their own and come back at once, so the file itself is asked.
     */
    public static void save(ServerPlayer player) {
        try {
            MinecraftServer server = player.server;
            ((PlayerListAccessor) server.getPlayerList()).tradescope$save(player);
            Path world = server.getWorldPath(LevelResource.ROOT);
            // In singleplayer the game reads the own player from the file of the world instead.
            boolean own = server.isSingleplayerOwner(player.getGameProfile());
            if (own) ((MinecraftServerAccessor) server).tradescope$storage().saveDataTag(server.registryAccess(), server.getWorldData(), server.getPlayerList().getSingleplayerData());
            waitFor(player, server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat"), false);
            if (own) waitFor(player, world.resolve(LevelResource.LEVEL_DATA_FILE.getId()), true);
        } catch (RuntimeException | LinkageError e) {
            Constants.LOG.warn("{} is only saved later, after a crash items could be back or missing", player.getScoreboardName(), e);
        }
    }

    private static void waitFor(ServerPlayer player, Path file, boolean world) {
        Tag items = player.getInventory().save(new ListTag());
        CompoundTag mark = new CompoundTag(), purse = new CompoundTag();
        Handed.Mark.save(((Handed) player).tradescope$handed(), mark);
        ((Purse.Holder) player).tradescope$purse().write(purse);
        long end = System.nanoTime() + PATIENCE * 1_000_000L;
        while (!says(file, world, items, mark, purse)) {
            if (System.nanoTime() > end) {
                Constants.LOG.warn("The file of {} is still not written, after a crash items could be back or missing", player.getScoreboardName());
                return;
            }
            try {
                Thread.sleep(PAUSE);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static boolean says(Path file, boolean world, Tag items, CompoundTag mark, CompoundTag purse) {
        try {
            CompoundTag saved = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            if (world) saved = saved.getCompound("Data").getCompound("Player");
            CompoundTag savedMark = new CompoundTag();
            Handed.Mark.save(Handed.Mark.load(saved), savedMark);
            return items.equals(saved.get("Inventory")) && mark.equals(savedMark) && purse.getLong(Purse.KEY) == saved.getLong(Purse.KEY);
        } catch (IOException | RuntimeException e) { // it is being replaced at this very moment
            return false;
        }
    }
}
