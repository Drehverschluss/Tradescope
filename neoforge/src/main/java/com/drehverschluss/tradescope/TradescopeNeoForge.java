package com.drehverschluss.tradescope;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/**
 * NeoForge entry point for both sides. It also runs on a dedicated server, so it must never touch client classes;
 * everything client-side belongs in {@link TradescopeNeoForgeClient}.
 */
@Mod(Constants.MOD_ID)
public class TradescopeNeoForge {
    public TradescopeNeoForge(IEventBus modEventBus, ModContainer modContainer) {
    }
}
