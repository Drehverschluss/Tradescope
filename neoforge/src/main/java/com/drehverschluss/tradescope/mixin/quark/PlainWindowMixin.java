package com.drehverschluss.tradescope.mixin.quark;

import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.violetmoon.quark.api.IQuarkButtonAllowed;

/** Quark puts its button for sorting only beside inventories it knows, and beside windows with this marker. The own inventory is the one of the game here. Only applied with Quark. */
@Mixin({TradeScreen.class, SwapScreen.class, StallScreen.class, EditorScreen.class, MysteryScreen.class})
abstract class PlainWindowMixin implements IQuarkButtonAllowed {}
