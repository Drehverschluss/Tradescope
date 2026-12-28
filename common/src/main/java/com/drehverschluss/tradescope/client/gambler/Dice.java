package com.drehverschluss.tradescope.client.gambler;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.client.ClientServices;
import com.drehverschluss.tradescope.gambler.Gambler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/** The gambler rolls his dice now and then, quietly, but somebody who walks by hears that he is around. Only on this client. How far it carries stands in sounds.json. */
public final class Dice {
    /** As far as in sounds.json. */
    private static final int HEARD = 24;
    /** On average once in this many ticks. */
    private static final int CHANCE = 200;
    private static final SoundEvent SOUND = SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(Constants.MOD_ID, "gambler.dice"));

    private Dice() {}

    /** Every tick of one in the world. */
    public static void tick(Gambler gambler) {
        var player = Minecraft.getInstance().player;
        if (player != null && gambler.look().isGambler() && gambler.isAlive() && !gambler.isSilent() && gambler.getRandom().nextInt(CHANCE) == 0 && gambler.position().closerThan(player.position(), HEARD)) roll(gambler.position().add(0, 1, 0), gambler.getRandom());
    }

    /** A few short knocks that get faster and higher, like dice on a table. */
    public static void roll(Vec3 at, RandomSource random) {
        if (!ClientServices.CLIENT.mysterySound()) return;
        int knocks = 4 + random.nextInt(3), delay = 0;
        for (int i = 0; i < knocks; i++) {
            float volume = 1 - 0.12F * i, pitch = 1.3F + 0.12F * i + 0.15F * random.nextFloat();
            SimpleSoundInstance knock = new SimpleSoundInstance(SOUND, SoundSource.NEUTRAL, volume, pitch, RandomSource.create(random.nextLong()), at.x, at.y, at.z);
            if (delay == 0) Minecraft.getInstance().getSoundManager().play(knock);
            else Minecraft.getInstance().getSoundManager().playDelayed(knock, delay);
            delay += i < 2 ? 3 : 2;
        }
    }
}
