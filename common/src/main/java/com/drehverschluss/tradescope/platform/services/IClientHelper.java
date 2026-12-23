package com.drehverschluss.tradescope.platform.services;

/** The client config. Client only. */
public interface IClientHelper {
    /** Replace the vanilla trade window? */
    boolean screenEnabled();

    /** Id of the chosen style. */
    String style();
}
