package com.drehverschluss.tradescope.compat.gearscope;

import com.drehverschluss.tradescope.Constants;
import javax.annotation.Nullable;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;

/**
 * Which style the player has chosen in Gearscope. Only reads its client config the way NeoForge has loaded it, without any class of Gearscope: if the mod is not there or has
 * another setting one day, there is simply no answer.
 */
public final class GearscopeStyle {
    private static final String MOD = "gearscope", SETTING = "style.style";
    private static boolean reported;

    private GearscopeStyle() {}

    @Nullable
    public static String chosen() {
        try {
            for (ModConfig config : ModConfigs.getModConfigs(MOD)) {
                IConfigSpec.ILoadedConfig loaded = config.getType() == ModConfig.Type.CLIENT ? config.getLoadedConfig() : null;
                if (loaded != null && loaded.config().get(SETTING) instanceof String style) return style;
            }
        } catch (RuntimeException | LinkageError e) {
            if (!reported) Constants.LOG.debug("The style of Gearscope cannot be read", e);
            reported = true;
        }
        return null;
    }
}
