package com.drehverschluss.tradescope.config;

import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/** tradescope-server.toml. NeoForge sends it to the clients. */
public final class ServerConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue REROLL_ENABLED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> REROLL_EXCLUDED;
    public static final ModConfigSpec.BooleanValue EDITOR_OPERATORS_ONLY;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        builder.comment("Rolling new offers for a villager nobody has traded with yet").push("reroll");
        REROLL_ENABLED = builder
            .comment("Players can roll new offers as long as the villager has no experience and none of its offers was used.")
            .define("rerollEnabled", true);
        REROLL_EXCLUDED = builder
            .comment("Merchants that keep their offers: ids of professions or entity types, for example [\"minecraft:librarian\", \"minecraft:villager\"].")
            .defineListAllowEmpty("rerollExcluded", List.of(), () -> "minecraft:librarian", o -> o instanceof String id && id.contains(":") && ResourceLocation.tryParse(id) != null);
        builder.pop();
        builder.comment("The editor for merchants in the trade window").push("editor");
        EDITOR_OPERATORS_ONLY = builder
            .comment("Only operators can use the editor. Off: everyone in creative mode.")
            .define("editorOperatorsOnly", false);
        builder.pop();
        SPEC = builder.build();
    }

    private ServerConfig() {}
}
