package com.drehverschluss.tradescope.mixin.mousetweaks;

import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.SwapScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import org.spongepowered.asm.mixin.Mixin;
import yalter.mousetweaks.api.MouseTweaksDisableWheelTweak;

/**
 * With the wheel Mouse Tweaks moves items into the other inventory of a window. There is none here, only the slots of the game for payment and crafting that nobody can see. Everything else it does
 * works. Only applied with Mouse Tweaks.
 */
@Mixin({TradeScreen.class, SwapScreen.class, StallScreen.class, EditorScreen.class, MysteryScreen.class})
@MouseTweaksDisableWheelTweak
abstract class PlainWindowMixin {}
