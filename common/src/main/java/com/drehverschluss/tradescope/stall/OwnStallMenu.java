package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.network.stall.StallNetwork;
import com.drehverschluss.tradescope.server.BoxWatch;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The owner looks after the stall. The only slots are those of the own inventory, so the client always knows what is in it. What lies in the stall is in no slot,
 * it only moves through {@link StallKeeping}.
 */
public final class OwnStallMenu extends AbstractContainerMenu {
    /** Set by the loader while it registers it. */
    public static MenuType<OwnStallMenu> type;

    @Nullable
    private StallEntity stall;
    private final Player player;
    /** As in {@link StallMenu#known}. */
    public final Map<Long, ItemStack> known = new HashMap<>();
    private int answered, sentVersion = -1;
    private final BoxWatch boxes = new BoxWatch();

    public OwnStallMenu(int containerId, Inventory inventory) {
        this(containerId, inventory, null);
    }

    OwnStallMenu(int containerId, Inventory inventory, @Nullable StallEntity stall) {
        super(type, containerId);
        this.stall = stall;
        player = inventory.player;
        for (int i = 9; i < 36; i++) addSlot(new Slot(inventory, i, 0, 0));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, 0, 0));
    }

    public StallEntity stall() {
        return stall;
    }

    /** The owner has turned it with this window, so this window goes on with the new one. */
    void follow(StallEntity turned) {
        stall = turned;
        sentVersion = -1;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return stall == null || Stalls.reason(player, stall) == TradeReason.OK && Stalls.mayKeep(player, stall);
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (stall == null || !(player instanceof ServerPlayer owner) || owner.containerMenu != this) return;
        boxes.update(owner, containerId);
        if (sentVersion != stall.version()) StallNetwork.update(owner, this);
    }

    /** Number of the last request that was dealt with. */
    public int answered() {
        return answered;
    }

    public void answer(int number) {
        answered = number;
    }

    public void sent() {
        sentVersion = stall.version();
    }
}
