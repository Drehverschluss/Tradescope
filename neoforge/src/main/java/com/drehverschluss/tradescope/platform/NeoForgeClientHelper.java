package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.platform.services.IClientHelper;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

public class NeoForgeClientHelper implements IClientHelper {
    @Override
    public boolean screenEnabled() {
        return ClientConfig.SCREEN_ENABLED.get();
    }

    @Override
    public void setScreenEnabled(boolean enabled) {
        ClientConfig.SCREEN_ENABLED.set(enabled);
        ClientConfig.SPEC.save();
    }

    @Override
    public Screen allSettings(Screen parent) {
        return new ConfigurationScreen(ModList.get().getModContainerById(Constants.MOD_ID).orElseThrow(), parent);
    }

    @Override
    public String style() {
        return ClientConfig.STYLE.get();
    }

    @Override
    public void setStyle(String id) {
        ClientConfig.STYLE.set(id);
        ClientConfig.SPEC.save();
    }
}
