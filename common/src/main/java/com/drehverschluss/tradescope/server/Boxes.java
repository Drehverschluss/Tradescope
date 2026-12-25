package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.Services;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Items that hold other items: shulker boxes, bundles, backpacks. Between players only empty ones change hands, because nobody sees everything that is inside, and
 * backpacks keep their content somewhere else, where it can change without the item changing. Merchants still take everything.
 */
public final class Boxes {
    /** For items that cannot be checked. Never traded between players, neither full nor empty. */
    public static final TagKey<Item> NEVER = TagKey.create(Registries.ITEM, id("never_between_players"));
    /** Boxes a client cannot recognize by their data, for {@link #isBox}. */
    private static final TagKey<Item> BOXES = TagKey.create(Registries.ITEM, id("boxes"));
    /** Data components of other mods in which an item keeps other items. */
    public static final TagKey<DataComponentType<?>> HOLDS_ITEMS = TagKey.create(Registries.DATA_COMPONENT_TYPE, id("holds_items"));
    /** Sophisticated Backpacks and Storage: which content belongs to the item, and whether it shares that content with another one. */
    private static final ResourceLocation CONTENT_ID = ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "storage_uuid"), LINK = ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "linked_storage_endpoint");

    private static final List<ResourceLocation> COLORS = List.of(ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "main_color"), ResourceLocation.fromNamespaceAndPath("sophisticatedcore", "accent_color"));

    private Boxes() {}

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, name);
    }

    /** Null if it has none, or if that mod is not there. */
    @Nullable
    private static Object component(ItemStack stack, ResourceLocation id) {
        DataComponentType<?> type = BuiltInRegistries.DATA_COMPONENT_TYPE.get(id);
        return type == null ? null : stack.get(type);
    }

    private static boolean isLinked(ItemStack stack) {
        return component(stack, LINK) != null;
    }

    private static boolean isElsewhere(ItemStack stack) {
        return component(stack, CONTENT_ID) != null;
    }

    /** Something other mods open or use with a click in the inventory, full or empty. For both sides. */
    public static boolean isBox(ItemStack stack) {
        return stack.is(BOXES) || stack.has(DataComponents.CONTAINER) || stack.has(DataComponents.BUNDLE_CONTENTS) || isElsewhere(stack)
            || stack.getComponents().stream().anyMatch(component -> BuiltInRegistries.DATA_COMPONENT_TYPE.wrapAsHolder(component.type()).is(HOLDS_ITEMS));
    }

    /** Server only, it alone knows every content. True: this item does not go to another player as it is now. */
    public static boolean isLocked(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(NEVER) || !stack.getComponentsPatch().isEmpty() && (isLinked(stack) || isFull(stack)));
    }

    /** Why an item is locked, and what helps. For both sides, a client only learns from the server that it is. */
    public static Component why(ItemStack stack) {
        return Component.translatable("tradescope.box." + (stack.is(NEVER) ? "never" : isLinked(stack) ? "linked" : "full"));
    }

    private static boolean isFull(ItemStack stack) {
        if (component(stack, CONTENT_ID) instanceof UUID content && SophisticatedContents.isFull(content)) return true;
        var box = stack.get(DataComponents.CONTAINER);
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        Stream<ItemStack> visible = Stream.concat(box == null ? Stream.empty() : box.nonEmptyStream(), bundle == null ? Stream.empty() : bundle.itemCopyStream());
        // With the setting everything in it goes along, but not a full backpack inside of it.
        if (Services.CONFIG.tradesFullBoxes() ? visible.anyMatch(Boxes::isLocked) : visible.findAny().isPresent()) return true;
        if (stack.has(DataComponents.CONTAINER_LOOT)) return true; // nobody knows yet what will be in it
        var block = stack.get(DataComponents.BLOCK_ENTITY_DATA);
        if (block != null && hasItems(block.copyTag())) return true;
        for (TypedDataComponent<?> component : stack.getComponents()) if (BuiltInRegistries.DATA_COMPONENT_TYPE.wrapAsHolder(component.type()).is(HOLDS_ITEMS) && namesAnItem(saved(component))) return true;
        return box == null && bundle == null && !isElsewhere(stack) && Services.PLATFORM.holdsItems(stack);
    }

    /** Somewhere in saved data: a list "Items" with something in it, as every container writes it, or loot that is not rolled yet. */
    static boolean hasItems(CompoundTag tag) {
        for (String key : tag.getAllKeys()) {
            Tag value = tag.get(key);
            if (key.equals("Items") && value instanceof ListTag list && !list.isEmpty() || key.equals("LootTable")) return true;
            if (value instanceof CompoundTag inside && hasItems(inside)) return true;
        }
        return false;
    }

    private static Tag saved(TypedDataComponent<?> component) {
        return component.encodeValue(NbtOps.INSTANCE).result().orElseGet(CompoundTag::new);
    }

    private static boolean namesAnItem(Tag tag) {
        return switch (tag) {
            case CompoundTag data -> data.contains("id", Tag.TAG_STRING) && !data.getString("id").equals("minecraft:air") || data.getAllKeys().stream().anyMatch(key -> namesAnItem(data.get(key)));
            case ListTag list -> list.stream().anyMatch(Boxes::namesAnItem);
            default -> false;
        };
    }

    /**
     * As a pattern for a price or something wanted: a backpack that was used once has a number and other notes of its own, so no other one would ever fit. It means a new one
     * with the same colors instead.
     */
    public static ItemStack asPattern(ItemStack stack) {
        if (!isElsewhere(stack)) return stack;
        ItemStack pattern = new ItemStack(stack.getItem(), stack.getCount());
        for (ResourceLocation color : COLORS) copy(BuiltInRegistries.DATA_COMPONENT_TYPE.get(color), stack, pattern);
        return pattern;
    }

    private static <T> void copy(@Nullable DataComponentType<T> type, ItemStack from, ItemStack to) {
        if (type != null && from.has(type)) to.set(type, from.get(type));
    }
}
