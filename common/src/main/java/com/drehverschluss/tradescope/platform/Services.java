package com.drehverschluss.tradescope.platform;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.platform.services.IConfigHelper;
import com.drehverschluss.tradescope.platform.services.INetworkHelper;
import com.drehverschluss.tradescope.platform.services.IPlatformHelper;
import java.util.ServiceLoader;

/**
 * The loader specific parts of Tradescope, behind small interfaces (MultiLoader template pattern). Every loader module
 * ships one implementation per interface and lists it in {@code META-INF/services/<interface>}; Java's
 * {@link ServiceLoader} finds it. Common code only talks to these fields, never to NeoForge or Fabric classes.
 */
public final class Services {
    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);
    public static final INetworkHelper NETWORK = load(INetworkHelper.class);
    public static final IConfigHelper CONFIG = load(IConfigHelper.class);

    private Services() {}

    /** Loads the one implementation of a service the current loader module provides. */
    public static <T> T load(Class<T> clazz) {
        T service = ServiceLoader.load(clazz)
                .findFirst()
                .orElseThrow(() -> new NullPointerException("Failed to load service for " + clazz.getName()));
        Constants.LOG.debug("Loaded {} for service {}", service, clazz);
        return service;
    }
}
