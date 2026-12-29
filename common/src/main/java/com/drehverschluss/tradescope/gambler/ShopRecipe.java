package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.network.GamblerNews;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.StallItem;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

/**
 * Makes the shop of the gambler out of a usual one. An ordinary shaped recipe, but it only takes a shop that is as good as new: a level, a text or a skin would be gone otherwise.
 *
 * <p>The game reads recipes before it knows the settings of the server. So the recipe is always read, and as long as the gambler does not come it is taken out again before anybody hears
 * of it.
 */
public final class ShopRecipe extends ShapedRecipe {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "gambler_shop"), KIND = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "shaped_with_new_shop");
    private static final ResourceLocation UNLOCKED = ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "recipes/decorations/gambler_shop");
    /** Set by the loader while it registers it. */
    public static RecipeSerializer<ShopRecipe> serializer;
    /** As the data packs have it, null if they have none. */
    @Nullable
    private static RecipeHolder<?> known;
    private static boolean shown;

    /** The one of the class above can only be read there. */
    private final ShapedRecipePattern shape;
    private final ItemStack makes;

    private ShopRecipe(String group, CraftingBookCategory category, ShapedRecipePattern shape, ItemStack makes, boolean notifies) {
        super(group, category, shape, makes, notifies);
        this.shape = shape;
        this.makes = makes;
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return super.matches(input, level) && input.items().stream().allMatch(stack -> !(stack.getItem() instanceof StallItem) || StallItem.isNew(stack));
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return serializer;
    }

    public static final class Kind implements RecipeSerializer<ShopRecipe> {
        private static final MapCodec<ShopRecipe> CODEC = RecordCodecBuilder.mapCodec(recipe -> recipe.group(
            Codec.STRING.optionalFieldOf("group", "").forGetter(ShopRecipe::getGroup), CraftingBookCategory.CODEC.optionalFieldOf("category", CraftingBookCategory.MISC).forGetter(ShopRecipe::category),
            ShapedRecipePattern.MAP_CODEC.forGetter(one -> one.shape), ItemStack.STRICT_CODEC.fieldOf("result").forGetter(one -> one.makes),
            Codec.BOOL.optionalFieldOf("show_notification", true).forGetter(ShopRecipe::showNotification)).apply(recipe, ShopRecipe::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, ShopRecipe> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ShopRecipe::getGroup, CraftingBookCategory.STREAM_CODEC, ShopRecipe::category,
            ShapedRecipePattern.STREAM_CODEC, one -> one.shape, ItemStack.STREAM_CODEC, one -> one.makes, ByteBufCodecs.BOOL, ShopRecipe::showNotification, ShopRecipe::new);

        @Override
        public MapCodec<ShopRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, ShopRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }

    // ---------------------------------------------------------------- only if he comes

    /** All recipes were read, and the settings are there. Clients hear about them afterwards. */
    public static void reloaded(MinecraftServer server) {
        known = server.getRecipeManager().byKey(ID).orElse(null);
        show(server);
    }

    private static void show(MinecraftServer server) {
        shown = Services.CONFIG.gamblerAppears();
        RecipeManager recipes = server.getRecipeManager();
        if (known == null || recipes.byKey(ID).isPresent() == shown) return;
        List<RecipeHolder<?>> all = new ArrayList<>(recipes.getRecipes());
        if (shown) all.add(known);
        else all.removeIf(recipe -> recipe.id().equals(ID));
        recipes.replaceRecipes(all);
    }

    /** Somebody has changed the setting: everybody gets the recipes again, and whoever has unlocked it before has it in the book. */
    public static void tick(MinecraftServer server) {
        if (shown == Services.CONFIG.gamblerAppears()) return;
        show(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) Services.NETWORK.sendToPlayer(player, new GamblerNews(shown, known == null)); // before the recipes: with those the lists read everything again
        if (known == null) return;
        ClientboundUpdateTagsPacket tags = new ClientboundUpdateTagsPacket(TagNetworkSerialization.serializeTagsToNetwork(server.registries()));
        ClientboundUpdateRecipesPacket all = new ClientboundUpdateRecipesPacket(server.getRecipeManager().getOrderedRecipes());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!shown) player.getRecipeBook().removeRecipes(List.of(known), player);
            player.connection.send(tags); // lists of items only look again when both have come, like after /reload
            player.connection.send(all);
            player.getRecipeBook().sendInitialRecipeBook(player);
            unlock(player);
        }
    }

    /** Clients know nothing about him until they hear of him. */
    public static void joined(ServerPlayer player) {
        if (shown) Services.NETWORK.sendToPlayer(player, new GamblerNews(true, true));
        unlock(player);
    }

    /** The game takes a recipe out of the book of a player while it is not there. It comes back with the recipe. */
    private static void unlock(ServerPlayer player) {
        AdvancementHolder unlocked = !shown || known == null ? null : player.server.getAdvancements().get(UNLOCKED);
        if (unlocked != null && player.getAdvancements().getOrStartProgress(unlocked).isDone() && !player.getRecipeBook().contains(known)) player.awardRecipes(List.of(known));
    }

    public static void stopped() {
        known = null;
        shown = false;
    }
}
