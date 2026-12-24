package com.drehverschluss.tradescope.platform.services;

import java.nio.file.Path;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Facts about the loader and the installed mods. */
public interface IPlatformHelper {
    /** "NeoForge" or "Fabric". */
    String getPlatformName();

    /** Where mods keep their config files. */
    Path configFolder();

    /** Is a mod with this id installed (valid once mod loading has started). */
    boolean isModLoaded(String modId);

    /** A machine that only acts like a player. */
    boolean isMachine(Player player);

    /** Another mod has forbidden to place something, and the loader puts the old blocks back right now. */
    boolean isUndoing(Level level);

    /** Running in a development environment (Gradle run). */
    boolean isDevelopmentEnvironment();

    /** "development" or "production". */
    default String getEnvironmentName() {
        return isDevelopmentEnvironment() ? "development" : "production";
    }
}
