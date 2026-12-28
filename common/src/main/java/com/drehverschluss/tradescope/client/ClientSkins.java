package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.stall.StallLooks;
import com.drehverschluss.tradescope.skin.Skin;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.network.stall.SkinList;
import com.drehverschluss.tradescope.network.stall.SkinProgress;
import com.drehverschluss.tradescope.stall.StallData;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/** Which skins this player has. Only for showing it, the server decides. */
public final class ClientSkins {
    private static Set<ResourceLocation> open = Set.of();
    private static List<SkinProgress.One> progress = List.of();
    /** What the server has sent the last time. In singleplayer the list itself is changed before this client hears of it. */
    private static List<Skin> last = List.of();

    private ClientSkins() {}

    public static void receive(SkinList list) {
        boolean others = !list.skins().equals(last);
        last = list.skins();
        Skins.receive(list.skins());
        open = Set.copyOf(list.open());
        if (others) StallLooks.refresh(); // stalls that are shown already
    }

    public static void receive(SkinProgress now) {
        progress = now.skins();
    }

    /** Null: this skin does not need several advancements, or this player has it. */
    @Nullable
    public static SkinProgress.One progress(ResourceLocation skin) {
        return has(skin) ? null : progress.stream().filter(one -> one.skin().equals(skin)).findFirst().orElse(null);
    }

    public static void forget() {
        open = Set.of();
        progress = List.of();
        last = List.of();
    }

    public static boolean has(ResourceLocation skin) {
        return skin.equals(StallData.MARKET) || open.contains(skin);
    }

    /** Operators in creative mode can take every skin, to build markets. */
    public static boolean mayTake(ResourceLocation skin) {
        var player = Minecraft.getInstance().player;
        return has(skin) || player != null && player.isCreative() && player.hasPermissions(2);
    }

    /** What the window shows: secret ones only once the player has them. */
    public static List<Skin> shown() {
        return Skins.all().stream().filter(skin -> !skin.hidden() || mayTake(skin.id())).toList();
    }

    /** As it would stand if this player places it: whoever does not have its skin gets a market stall. */
    public static StallData placed(StallData data) {
        return data.skin().isEmpty() || mayTake(data.skin().get()) ? data : data.withSkin(Optional.empty());
    }
}
