package com.drehverschluss.tradescope.platform.services;

import net.minecraft.client.gui.screens.Screen;

/** The client config. Client only. */
public interface IClientHelper {
    /** Replace the vanilla trade window? */
    boolean screenEnabled();

    /** Saves it as well. */
    void setScreenEnabled(boolean enabled);

    /** The screen of the loader with every client and server setting. */
    Screen allSettings(Screen parent);

    /** Id of the chosen style. */
    String style();

    /** Saves it as well. */
    void setStyle(String id);
}
