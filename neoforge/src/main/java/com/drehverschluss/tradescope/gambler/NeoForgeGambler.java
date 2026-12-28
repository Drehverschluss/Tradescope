package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.Constants;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Registers the gambler and his egg. Runs on both sides. */
public final class NeoForgeGambler {
    /** Purple cloth and gold, like his shop. */
    private static final int CLOTH = 0x42246E, GOLD = 0xE0B040;
    public static Item egg;

    private NeoForgeGambler() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(RegisterEvent.class, event -> {
            // As large as a villager, and he sits like one. MISC like villagers: nothing counts or clears him together with animals.
            event.register(Registries.ENTITY_TYPE, Gambler.ID, () -> Gambler.type = EntityType.Builder.of(Gambler::new, MobCategory.MISC).sized(0.6F, 1.95F).eyeHeight(1.62F)
                .clientTrackingRange(10).build(Gambler.ID.toString()));
            event.register(Registries.RECIPE_SERIALIZER, ShopRecipe.KIND, () -> ShopRecipe.serializer = new ShopRecipe.Kind());
            event.register(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "gambler_spawn_egg"), () -> GamblerCommand.egg = egg = new DeferredSpawnEggItem(() -> Gambler.type, CLOTH, GOLD, new Item.Properties()));
        });
        modEventBus.addListener(EntityAttributeCreationEvent.class, event -> event.put(Gambler.type, Mob.createMobAttributes().build()));
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, EntityJoinLevelEvent.class, event -> { if (event.getEntity() instanceof Gambler gambler && !event.getLevel().isClientSide()) gambler.joined(); });
        NeoForge.EVENT_BUS.addListener(EntityLeaveLevelEvent.class, event -> { if (event.getEntity() instanceof Gambler gambler) gambler.parted(); });
        // Monsters of the game ask whether they can see him as an enemy. Some others, and those of mods, just take whoever is near.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, LivingChangeTargetEvent.class, event -> {
            if (event.getNewAboutToBeSetTarget() instanceof Gambler && event.getEntity() instanceof Enemy) event.setCanceled(true);
        });
    }
}
