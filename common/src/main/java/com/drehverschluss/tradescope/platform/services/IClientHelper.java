package com.drehverschluss.tradescope.platform.services;

/** The client config. Client only. */
public interface IClientHelper {
    /** Replace the vanilla trade window? */
    boolean screenEnabled();

    /** Saves it as well. */
    void setScreenEnabled(boolean enabled);

    /** Id of the chosen style. */
    String style();

    /** Saves it as well. */
    void setStyle(String id);
}
