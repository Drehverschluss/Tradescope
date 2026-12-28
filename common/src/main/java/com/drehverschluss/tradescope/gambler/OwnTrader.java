package com.drehverschluss.tradescope.gambler;

import com.drehverschluss.tradescope.platform.Services;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A trader somebody has made up, out of a file in {@code data/<namespace>/tradescope/custom_traders}. The gambler is one of them. What he sells stands in the trader file with the same
 * name.
 *
 * @param look    what everybody gets to know
 * @param shop    the form of the shop he works in. Any one, he only looks like that while he works there
 * @param appears how often he turns up in the world, null for never
 * @param stay    minutes until he moves on, null for the setting of the server
 */
public record OwnTrader(Look look, ResourceLocation shop, @Nullable Appears appears, @Nullable Integer stay) {
    /**
     * @param chance   with the first attempt after the last time, in percent
     * @param step     more with each one that has failed
     * @param most     never more
     * @param pause    minutes in which nobody comes at the beginning of a world, and after one has come; the first attempt is at the end of them. 0 for none
     * @param distance blocks around a shop with one of his kind, and around one who walks around, where no other one turns up. 0 for everywhere
     */
    public record Appears(int chance, int step, int most, int pause, int distance) {
        int after(int failures) {
            return (int) Math.min(Math.max(chance, most), chance + (long) failures * step);
        }
    }

    /**
     * How he looks. It is saved with him, so he stays the same when his file is gone.
     *
     * @param name       text or translation key
     * @param clothes    {@code mypack:hunter} is assets/mypack/textures/entity/trader/hunter.png, laid out like the clothes of a profession. They go over the villager of the game
     * @param profession whose clothes he wears without a picture of his own
     */
    public record Look(ResourceLocation kind, String name, Optional<ResourceLocation> clothes, ResourceLocation profession) {
        /** Nobody's: only the clothes of a village. */
        static final ResourceLocation NONE = ResourceLocation.withDefaultNamespace("none");
        public static final Look GAMBLER = new Look(Gambler.ID, "entity.tradescope.gambler", Optional.of(Gambler.ID), NONE);
        public static final Codec<Look> CODEC = RecordCodecBuilder.create(look -> look.group(
            ResourceLocation.CODEC.fieldOf("kind").forGetter(Look::kind), Codec.STRING.fieldOf("name").forGetter(Look::name), ResourceLocation.CODEC.optionalFieldOf("clothes").forGetter(Look::clothes),
            ResourceLocation.CODEC.optionalFieldOf("profession", NONE).forGetter(Look::profession)).apply(look, Look::new));

        public Component title() {
            return Component.translatable(name); // a text that is no key stays as it is
        }

        public boolean isGambler() {
            return kind.equals(Gambler.ID);
        }
    }

    /** How often he comes right now. For the gambler the settings of the server say it, for all others their file. */
    @Nullable
    Appears appearsNow() {
        if (!look.isGambler()) return appears;
        return Services.CONFIG.gamblerAppears() ? new Appears(Services.CONFIG.gamblerChance(), Services.CONFIG.gamblerChanceStep(), Services.CONFIG.gamblerMostChance(), Services.CONFIG.gamblerPause(), Services.CONFIG.gamblerDistance()) : null;
    }

    public int stayTicks() {
        return stay == null ? Services.CONFIG.gamblerStayTicks() : stay * 1200;
    }
}
