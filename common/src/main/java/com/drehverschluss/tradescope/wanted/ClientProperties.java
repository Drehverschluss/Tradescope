package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.network.PropertyList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;

/** What a client knows about the properties of items: whatever the server has told it when it opened a window in which something can be chosen. */
public final class ClientProperties {
    @Nullable
    private static PropertySet told;
    private static List<Template> templates = List.of();

    private ClientProperties() {}

    public static void receive(PropertyList list, HolderLookup.Provider registries) {
        Map<String, Property> all = new HashMap<>();
        list.properties().forEach(property -> all.put(property.key(), property));
        told = PropertySet.of(all, list.missing(), list.hidden(), registries);
    }

    /** The templates of the server, by name. */
    public static List<Template> templates() {
        return templates;
    }

    public static void receive(List<Template> list) {
        templates = List.copyOf(list);
    }

    public static void clear() {
        told = null;
        templates = List.of();
    }

    /** Before the server has said anything: those of a server on this computer, if there is one. */
    public static PropertySet current() {
        PropertySet set = told;
        return set == null ? PropertyFiles.current() : set;
    }
}
