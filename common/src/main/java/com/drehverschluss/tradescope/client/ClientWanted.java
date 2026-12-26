package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.network.WantedItems;
import com.drehverschluss.tradescope.network.WantedItems.Fitting;
import java.lang.ref.WeakReference;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;

/** Which items of the own inventory the merchant of the open window wants because of their properties. The server works it out, see {@link WantedItems}. */
public final class ClientWanted {
    /**
     * @param stacks what was in the slots when this arrived
     * @param items  what the server says about each of them
     */
    public record Known(List<ItemStack> stacks, List<Fitting> items) {
        static final Known NOTHING = new Known(List.of(), List.of());

        /** Null if it fits nowhere. By the item and not by its slot, so it is still right after something was moved. */
        @Nullable
        public Fitting find(ItemStack stack) {
            if (!stack.isEmpty()) for (int i = 0; i < stacks.size(); i++) if (ItemStack.isSameItemSameComponents(stacks.get(i), stack)) return items.get(i);
            return null;
        }
    }

    private static WeakReference<MerchantMenu> menu = new WeakReference<>(null);
    private static Known known = Known.NOTHING;

    private ClientWanted() {}

    static void receive(WantedItems now) {
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.containerMenu instanceof MerchantMenu open) || open.containerId != now.containerId()) return;
        menu = new WeakReference<>(open);
        known = new Known(now.items().stream().map(one -> player.getInventory().items.get(one.slot()).copy()).toList(), now.items());
    }

    public static Known of(MerchantMenu of) {
        return menu.get() == of ? known : Known.NOTHING;
    }
}
