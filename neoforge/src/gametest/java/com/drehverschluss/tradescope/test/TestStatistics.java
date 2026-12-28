package com.drehverschluss.tradescope.test;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.StatFormatter;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Plays another mod with statistics of its own: a kind for creatures somebody has petted, and a way on a broom. */
final class TestStatistics {
    static final ResourceLocation PETTED_ID = ResourceLocation.fromNamespaceAndPath(TestMod.ID, "petted"), BROOM = ResourceLocation.fromNamespaceAndPath(TestMod.ID, "broom_one_cm");
    static StatType<EntityType<?>> petted;

    private TestStatistics() {}

    static void register(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event -> {
            event.register(Registries.STAT_TYPE, PETTED_ID, () -> petted = new StatType<>(BuiltInRegistries.ENTITY_TYPE, Component.literal("Petted")));
            event.register(Registries.CUSTOM_STAT, BROOM, () -> BROOM);
        });
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> Stats.CUSTOM.get(BROOM, StatFormatter.DISTANCE)));
    }
}
