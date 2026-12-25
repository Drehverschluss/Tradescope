package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.stall.StallLooks;
import com.drehverschluss.tradescope.look.Look;
import com.drehverschluss.tradescope.look.Looks;
import com.drehverschluss.tradescope.network.stall.LookList;
import com.drehverschluss.tradescope.stall.StallData;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** Which looks this player has. Only for showing it, the server decides. */
public final class ClientLooks {
    private static Set<ResourceLocation> open = Set.of();

    private ClientLooks() {}

    public static void receive(LookList list) {
        boolean others = !list.looks().equals(Looks.all()) || list.looks().stream().anyMatch(look -> !look.there());
        Looks.receive(list.looks());
        open = Set.copyOf(list.open());
        if (others) StallLooks.refresh(); // stalls that are shown already
    }

    public static void forget() {
        open = Set.of();
    }

    public static boolean has(ResourceLocation look) {
        return look.equals(StallData.MARKET) || open.contains(look);
    }

    /** Operators in creative mode can take every look, to build markets. */
    public static boolean mayTake(ResourceLocation look) {
        var player = Minecraft.getInstance().player;
        return has(look) || player != null && player.isCreative() && player.hasPermissions(2);
    }

    /** What the window shows: secret ones only once the player has them. */
    public static List<Look> shown() {
        return Looks.all().stream().filter(look -> !look.hidden() || mayTake(look.id())).toList();
    }

    /** As it would stand if this player places it: whoever does not have its look gets a market stall. */
    public static StallData placed(StallData data) {
        return data.look().isEmpty() || mayTake(data.look().get()) ? data : data.withLook(Optional.empty());
    }
}
