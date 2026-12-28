package com.drehverschluss.tradescope.mystery;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** It does nothing itself: whatever lies in the inventory of a player is opened by {@link Reveals}. */
public final class MysteryItem extends Item {
    private static final int COLOR = 0xFFCE46;

    public MysteryItem(Properties properties) {
        super(properties);
    }

    /** In creative mode it opens its window, otherwise nothing happens. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isCreative()) return InteractionResultHolder.pass(stack);
        if (player instanceof ServerPlayer onServer) MysteryEditing.use(onServer, stack);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public Component getName(ItemStack stack) {
        MysteryData data = stack.get(Mystery.DATA);
        return (data == null ? Component.translatable("tradescope.mystery.new") : data.name().copy()).withStyle(style -> style.getColor() == null ? style.withColor(COLOR) : style);
    }

    /** Never how likely anything is, and never what the best finds are. */
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        MysteryData data = stack.get(Mystery.DATA);
        if (data == null) {
            lines.add(Component.translatable("tradescope.mystery.new.hint").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (data.text().isEmpty()) lines.add(Component.translatable("tradescope.mystery.text").withStyle(ChatFormatting.GRAY));
        else for (Component line : data.text()) lines.add(line.copy().withStyle(style -> style.getColor() == null ? style.withColor(ChatFormatting.GRAY) : style));
        lines.add(Component.translatable(data.price().isEmpty() ? "tradescope.mystery.when.inventory" : "tradescope.mystery.when.bought").withStyle(ChatFormatting.DARK_GRAY));
    }
}
