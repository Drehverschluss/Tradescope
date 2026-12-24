package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.platform.services.IConfigHelper;
import java.util.List;

public class NeoForgeConfigHelper implements IConfigHelper {
    @Override
    public boolean rerollEnabled() {
        return ServerConfig.REROLL_ENABLED.get();
    }

    @Override
    public List<? extends String> rerollExcluded() {
        return ServerConfig.REROLL_EXCLUDED.get();
    }

    @Override
    public boolean editorOperatorsOnly() {
        return ServerConfig.EDITOR_OPERATORS_ONLY.get();
    }
}
