package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.platform.services.IClientHelper;

/** Like {@link Services}, but for the client only: a dedicated server must never load this class. */
public final class ClientServices {
    public static final IClientHelper CLIENT = Services.load(IClientHelper.class);

    private ClientServices() {}
}
