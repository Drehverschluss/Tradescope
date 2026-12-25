package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.market.Area;
import com.drehverschluss.tradescope.market.MarketRules;
import com.drehverschluss.tradescope.network.market.MarketView;
import com.drehverschluss.tradescope.network.market.PlaceAnswer;
import com.drehverschluss.tradescope.network.market.PlaceQuestion;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.stall.Stalls.Spot;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** What the server has told about the marketplaces around, and whether the stall in the hand may stand where it is shown. */
public final class ClientMarkets {
    /** Ticks between two questions, and until the same one is asked again. */
    private static final int PAUSE = 4, AGAIN = 30;
    private static MarketView view = MarketView.NOTHING;
    /** Counts every change. */
    private static int version;
    @Nullable
    private static Spot asked;
    private static int sinceAsked = AGAIN;
    private static Optional<Component> problem = Optional.empty();

    private ClientMarkets() {}

    public static MarketView view() {
        return view;
    }

    public static int version() {
        return version;
    }

    public static MarketRules.Known known(@Nullable ResourceKey<Level> dimension) {
        if (view.areas().isEmpty()) return MarketRules.Known.NONE;
        List<Area> areas = view.areas().stream().map(MarketView.Shown::area).filter(area -> area.dimension().equals(dimension)).toList();
        return new MarketRules.Known(areas, view.free());
    }

    static void receive(MarketView now) {
        view = now;
        version++;
    }

    static void receive(PlaceAnswer answer) {
        if (asked != null && asked.equals(new Spot(answer.main(), answer.facing()))) problem = answer.problem();
    }

    /** Another world. */
    public static void forget() {
        if (view != MarketView.NOTHING) receive(MarketView.NOTHING);
        forgetAnswer();
    }

    public static void forgetAnswer() {
        asked = null;
        problem = Optional.empty();
        sinceAsked = AGAIN;
    }

    /** Once a tick for the place the preview shows. Until the answer for a new place is there the last one counts: that is right almost every time, and nothing flickers. */
    public static Optional<Component> problemAt(Spot spot) {
        sinceAsked++;
        if (sinceAsked >= (spot.equals(asked) ? AGAIN : PAUSE)) {
            asked = spot;
            sinceAsked = 0;
            Services.NETWORK.sendToServer(new PlaceQuestion(spot.main(), spot.facing()));
        }
        return problem;
    }
}
