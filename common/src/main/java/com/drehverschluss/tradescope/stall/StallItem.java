package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.skin.Skin;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.server.ChatNotes;
import com.drehverschluss.tradescope.server.Land;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.gameevent.GameEvent;

/** The whole stall as one item, with everything it keeps. */
public class StallItem extends BlockItem {
    public StallItem(Block block, Properties properties) {
        super(block, properties);
    }

    public static StallData data(ItemStack stack) {
        return stack.getOrDefault(StallData.COMPONENT, StallData.NEW);
    }

    /** Nothing of it is worth keeping. Whose it was does not matter, whoever places it owns it. */
    public static boolean isNew(ItemStack stack) {
        StallData data = data(stack);
        return data.withKeeper(StallData.Keeper.NOBODY).equals(data.owner().map(owner -> StallData.NEW.withOwner(owner.gameProfile())).orElse(StallData.NEW)) && !stack.has(StallProgress.COMPONENT);
    }

    /** The server checks everything again. Whoever places a stall owns it, so it can be given away and never shows a wrong name. */
    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null || Services.PLATFORM.isMachine(player)) return InteractionResult.FAIL; // a stall needs an owner
        ItemStack stack = context.getItemInHand();
        StallData data = data(stack).withOwner(player.getGameProfile()).withKeeper(StallData.Keeper.NOBODY);
        // Whoever does not have its skin gets a market stall. Only the server knows for sure, the client shows it the same way.
        boolean mine = data.skin().isEmpty() || !(player instanceof ServerPlayer placing) || SkinUnlocks.has(placing.server, placing.getUUID(), data.skin().get()) || !Skins.isThere(data.skin().get());
        boolean granted = !mine && player.isCreative() && Stalls.isOperator(player);
        if (!mine && !granted) data = data.withSkin(Optional.empty());
        Stalls.Spot spot = Stalls.spot(context, Stalls.turns(player));
        // The client shows the reason below the crosshair all the time.
        if (Stalls.check(level, spot, data, player, null) != null) return InteractionResult.FAIL;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        StallTrouble refusal = player instanceof ServerPlayer placing ? Land.refusal(placing, spot, null) : null;
        if (refusal != null) {
            Component text = refusal.reason() == StallTrouble.Reason.FORBIDDEN ? Component.translatable("tradescope.shop.forbidden") : refusal.text();
            ChatNotes.tell((ServerPlayer) player, "shop " + refusal.reason(), text.copy().withStyle(ChatFormatting.YELLOW));
            return InteractionResult.FAIL; // it stays in the hand
        }
        StallEntity stall = Stalls.place(level, spot.main(), spot.facing(), data, stack.get(StallProgress.COMPONENT));
        if (granted) stall.chooseSkin(data.skin(), true);
        if (player instanceof ServerPlayer placing) CriteriaTriggers.PLACED_BLOCK.trigger(placing, spot.main(), stack);
        level.playSound(null, spot.main(), SoundType.WOOD.getPlaceSound(), SoundSource.BLOCKS, 1, 0.8F);
        level.gameEvent(player, GameEvent.BLOCK_PLACE, spot.main());
        stack.consume(1, player);
        return InteractionResult.SUCCESS;
    }

    /** "Mason's shop", like it says in the list of forms. The usual form is called Market there, like its skin, but the item is simply a shop. */
    @Override
    public Component getName(ItemStack stack) {
        StallData data = data(stack);
        return data.form().equals(StallData.MARKET) ? super.getName(stack) : formName(data);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        StallData data = data(stack);
        lines.add(Component.translatable("tradescope.shop.item.tier", data.tier(), Component.translatable("merchant.level." + data.tier())).withStyle(ChatFormatting.GRAY));
        Skin look = data.showsSkin() ? Skins.get(data.skin().get()) : null;
        if (look != null) lines.add(Component.translatable("tradescope.skin.item", look.name()).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tradescope.shop.item.light", Component.translatable("tradescope.shop.light." + data.light().getSerializedName())).withStyle(ChatFormatting.GRAY));
        if (data.owner().isPresent()) lines.add(Component.translatable("tradescope.shop.item.owner", data.ownerName()).withStyle(ChatFormatting.GRAY));
    }

    public static Component formName(StallData data) {
        return Component.translatableWithFallback(data.form().toLanguageKey("shop_form"), data.form().getPath());
    }
}
