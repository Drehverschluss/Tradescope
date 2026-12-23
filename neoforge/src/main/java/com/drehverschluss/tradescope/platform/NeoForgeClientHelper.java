package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.platform.services.IClientHelper;

public class NeoForgeClientHelper implements IClientHelper {
    @Override
    public boolean screenEnabled() {
        return ClientConfig.SCREEN_ENABLED.get();
    }

    @Override
    public String style() {
        return ClientConfig.STYLE.get();
    }
}
