package com.drehverschluss.tradescope.test;

import com.mojang.serialization.Codec;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Plays a mod Tradescope has never heard of: a number and a name players can see, a counter nobody sees, and a tooltip that only works with the values it knows. */
final class TestValues {
    static final DataComponentType<Integer> LEVEL = number(), HIDDEN = number(), ANGRY = number();
    static final DataComponentType<ResourceLocation> KIND = DataComponentType.<ResourceLocation>builder().persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC).build();
    /** How often a tooltip was asked for and how often that went wrong. */
    static int asked, wrong;

    private TestValues() {}

    private static DataComponentType<Integer> number() {
        return DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build();
    }

    static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(TestMod.ID, name);
    }

    static void register(IEventBus modBus) {
        modBus.addListener(RegisterEvent.class, event -> {
            event.register(Registries.DATA_COMPONENT_TYPE, id("shown_level"), () -> LEVEL);
            event.register(Registries.DATA_COMPONENT_TYPE, id("kinds"), () -> KIND);
            event.register(Registries.DATA_COMPONENT_TYPE, id("counter"), () -> HIDDEN);
            event.register(Registries.DATA_COMPONENT_TYPE, id("angry"), () -> ANGRY);
        });
        NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, event -> {
            ItemStack stack = event.getItemStack();
            if (!stack.has(ANGRY)) return;
            asked++;
            if (stack.getOrDefault(ANGRY, 0) != 1) {
                wrong++;
                throw new IllegalStateException("a value this mod does not know");
            }
            event.getToolTip().add(Component.literal("Strange Level: " + stack.getOrDefault(LEVEL, 0)));
            if (stack.has(KIND)) event.getToolTip().add(Component.literal("Element: ").append(Component.translatable("kind." + stack.get(KIND).toLanguageKey())));
        });
    }

    static ItemStack on(ItemStack stack) {
        stack.set(LEVEL, 7);
        stack.set(KIND, id("fire"));
        stack.set(HIDDEN, 3);
        stack.set(ANGRY, 1);
        return stack;
    }
}
