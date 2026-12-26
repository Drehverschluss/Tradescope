package com.drehverschluss.tradescope.client;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;

/**
 * Names for the usual item tags of the game, which has none itself: "Swords" for #minecraft:swords. If the game, another mod or a resource pack names a tag in the chosen
 * language, that name counts. A text that is only there in English does not, or a German player would read "Swords" although Tradescope knows the German word.
 */
public final class TagNames extends SimplePreparableReloadListener<Set<String>> {
    private static final String TAG = "tag.item.minecraft.", OWN = "tradescope.";
    /** Names of tags somebody else has in the chosen language. */
    private static volatile Set<String> others = Set.of();

    @Override
    protected Set<String> prepare(ResourceManager resources, ProfilerFiller profiler) {
        Set<String> found = new HashSet<>();
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        for (String namespace : resources.getNamespaces()) {
            ResourceLocation file = ResourceLocation.tryBuild(namespace, "lang/" + language + ".json");
            if (file != null) for (Resource one : resources.getResourceStack(file)) {
                try (var in = one.open()) {
                    String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    if (text.contains('"' + TAG)) JsonParser.parseString(text).getAsJsonObject().keySet().stream().filter(key -> key.startsWith(TAG)).forEach(found::add);
                } catch (IOException | RuntimeException ignored) {
                    // the game itself reports broken language files
                }
            }
        }
        return found;
    }

    @Override
    protected void apply(Set<String> found, ResourceManager resources, ProfilerFiller profiler) {
        others = Set.copyOf(found);
    }

    /** The same text with the names of tags this client knows. They come from the server, which does not know the language of the player. */
    public static Component of(Component text) {
        if (!(text.getContents() instanceof TranslatableContents contents)) return text;
        if (contents.getKey().startsWith(TAG)) return !others.contains(contents.getKey()) && Language.getInstance().has(OWN + contents.getKey()) ? Component.translatable(OWN + contents.getKey()) : text;
        Object[] args = Arrays.stream(contents.getArgs()).map(arg -> arg instanceof Component one ? of(one) : arg).toArray();
        return args.length == 0 ? text : Component.translatableWithFallback(contents.getKey(), contents.getFallback(), args).withStyle(text.getStyle());
    }
}
