package com.drehverschluss.tradescope.mystery;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.security.SecureRandom;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/** The secret of this world for the dice of all mystery goods. The seed of the world would not do: players can find it out. */
final class MysterySecret extends SavedData {
    private static final String FILE = Constants.MOD_ID + "_mystery";

    private final long secret;

    private MysterySecret(long secret) {
        this.secret = secret;
    }

    static long of(MinecraftServer server) {
        DimensionDataStorage storage = server.overworld().getDataStorage();
        Factory<MysterySecret> factory = new Factory<>(() -> new MysterySecret(new SecureRandom().nextLong()), (tag, registries) -> new MysterySecret(tag.getLong("secret")), DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
        MysterySecret known = storage.get(factory, FILE);
        if (known != null) return known.secret;
        MysterySecret fresh = storage.computeIfAbsent(factory, FILE);
        fresh.setDirty();
        storage.save(); // right now, and not some time later: after a crash another one would throw the dice again
        Services.PLATFORM.finishSaving();
        return fresh.secret;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("secret", secret);
        return tag;
    }
}
