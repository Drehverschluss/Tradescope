package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.network.SaleSigns;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;

/** Which merchants nearby have something on sale for this player. The server says it again whenever that changes. */
public final class ClientSales {
    private static List<Integer> merchants = List.of();
    private static Set<BlockPos> stalls = Set.of();
    private static List<BlockPos> blocks = List.of();

    private ClientSales() {}

    static void receive(SaleSigns signs) {
        merchants = List.copyOf(signs.merchants());
        stalls = Set.copyOf(signs.stalls());
        blocks = List.copyOf(signs.blocks());
    }

    /** Another world. */
    public static void clear() {
        merchants = List.of();
        stalls = Set.of();
        blocks = List.of();
    }

    /** Numbers of the entities. */
    public static List<Integer> merchants() {
        return merchants;
    }

    /** @param stall its main part */
    public static boolean isAtStall(BlockPos stall) {
        return stalls.contains(stall);
    }

    /** Blocks of other mods with a merchant inside. */
    public static List<BlockPos> blocks() {
        return blocks;
    }
}
