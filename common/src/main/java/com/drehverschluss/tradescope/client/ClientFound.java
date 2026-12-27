package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.network.FoundValues;
import com.drehverschluss.tradescope.network.FoundValues.Wanted;
import com.drehverschluss.tradescope.network.FoundValues.Worth;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;

/** What the merchant of the open window pays for found items. Only the server knows what things are worth, it tells the client about the items of its own inventory. */
public final class ClientFound {
    /**
     * @param picture stands for all found items, empty: this merchant does not buy any
     * @param stacks  what was in the slots when the values arrived
     * @param worths  what each of them is worth
     * @param wanted  what the merchant pays more for today
     */
    public record Known(ItemStack picture, List<ItemStack> stacks, List<Worth> worths, Optional<Wanted> wanted) {
        static final Known NOTHING = new Known(ItemStack.EMPTY, List.of(), List.of(), Optional.empty());

        /** Null if the merchant does not buy it. By the item and not by its slot, so it is still right after something was moved. */
        @Nullable
        Worth worth(ItemStack stack) {
            if (!stack.isEmpty()) for (int i = 0; i < stacks.size(); i++) if (ItemStack.isSameItemSameComponents(stacks.get(i), stack)) return worths.get(i);
            return null;
        }
    }

    private static WeakReference<MerchantMenu> menu = new WeakReference<>(null);
    private static Known known = Known.NOTHING;

    private ClientFound() {}

    static void receive(FoundValues now) {
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.containerMenu instanceof MerchantMenu open) || open.containerId != now.containerId()) return;
        menu = new WeakReference<>(open);
        known = now.picture().isEmpty() ? Known.NOTHING : new Known(now.picture(), now.items().stream().map(worth -> player.getInventory().items.get(worth.slot()).copy()).toList(), now.items(), now.wanted());
    }

    public static Known of(MerchantMenu of) {
        return menu.get() == of ? known : Known.NOTHING;
    }
}
