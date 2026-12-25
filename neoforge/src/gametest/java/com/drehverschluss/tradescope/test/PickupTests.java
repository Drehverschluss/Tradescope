package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

/** B7: while a window of Tradescope is open, its player picks nothing up. Afterwards everything comes by itself, exactly once. */
final class PickupTests {
    private enum Window { MERCHANT, CUSTOMER, OWNER, PLAYERS }

    /** One player with an open window, and things that lie where the player stands. */
    private static final class Place {
        private final Scene scene;
        private final Window window;
        private final Bot bot, other;
        private BlockPos main;
        private ItemEntity item;
        private Arrow arrow;
        private ThrownTrident trident;

        private Place(Scene scene, Window window) {
            this.scene = scene;
            this.window = window;
            bot = scene.bot();
            other = scene.bot();
            if (window == Window.CUSTOMER || window == Window.OWNER) {
                main = StallTests.floor(scene.level, scene.origin);
                Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withOwner((window == Window.OWNER ? bot : other).player().getGameProfile()));
                Bot owner = window == Window.OWNER ? bot : other;
                owner.openStall(stall());
                owner.stall(Action.SELL_MYSELF, 0, -1, 0);
                if (window == Window.CUSTOMER) owner.close();
            }
        }

        private StallEntity stall() {
            return (StallEntity) scene.level.getBlockEntity(main);
        }

        private void open() {
            switch (window) {
                case MERCHANT -> check(bot.open(scene.merchants.isEmpty() ? scene.villager() : (Entity) scene.merchants.getFirst()), "the merchant does not open");
                case CUSTOMER, OWNER -> bot.openStall(stall());
                case PLAYERS -> {
                    bot.settings(true, true);
                    other.settings(true, true);
                    com.drehverschluss.tradescope.swap.Swaps.clear();
                    bot.settings(true, true);
                    other.settings(true, true);
                    SwapTests.open(scene, bot, other);
                }
            }
        }

        private void close() {
            if (window == Window.PLAYERS) bot.leave();
            else bot.close();
        }

        /** Where the player with the window stands. */
        private void drop() {
            var at = bot.player().position();
            item = new ItemEntity(scene.level, at.x, at.y, at.z, new ItemStack(Items.IRON_INGOT, 5));
            item.setNoPickUpDelay();
            arrow = new Arrow(scene.level, at.x, at.y, at.z, new ItemStack(Items.ARROW), null);
            trident = new ThrownTrident(scene.level, at.x, at.y, at.z, new ItemStack(Items.TRIDENT));
            for (AbstractArrow one : new AbstractArrow[] {arrow, trident}) {
                one.pickup = AbstractArrow.Pickup.ALLOWED;
                Mods.set(one, AbstractArrow.class, "inGround", true);
            }
            for (Entity entity : new Entity[] {item, arrow, trident}) scene.level.addFreshEntity(entity);
        }

        private void clean() {
            for (Entity entity : new Entity[] {item, arrow, trident}) if (entity != null) entity.discard();
            if (main != null) StallTests.sweep(scene.level, main);
        }
    }

    private PickupTests() {}

    static void register() {
        for (Window window : Window.values()) {
            String name = window.name().toLowerCase(java.util.Locale.ROOT);
            add("b7_stays_on_the_ground_" + name, window, PickupTests::stays);
            add("b7_two_players_one_item_" + name, window, PickupTests::twoPlayers);
            add("b7_disconnected_" + name, window, PickupTests::disconnected);
            add("b7_died_" + name, window, PickupTests::died);
            add("b7_turned_off_" + name, window, PickupTests::turnedOff);
        }
    }

    private static void add(String name, Window window, Consumer<Place> test) {
        TestList.add(name, scene -> {
            Place place = new Place(scene, window);
            try {
                test.accept(place);
            } finally {
                place.clean();
            }
        });
    }

    /** What the server does with everything around a player every tick, and what some mods do directly. */
    private static void walk(Place place, Bot bot) {
        bot.player().aiStep();
        for (Entity entity : new Entity[] {place.item, place.arrow, place.trident}) if (entity != null && !entity.isRemoved()) entity.playerTouch(bot.player());
    }

    private static String owned(Bot bot) {
        StringBuilder text = new StringBuilder();
        for (Item item : new Item[] {Items.IRON_INGOT, Items.ARROW, Items.TRIDENT}) text.append(bot.player().getInventory().countItem(item)).append(' ');
        return text.toString().trim();
    }

    private static void lying(Place place, String what) {
        check(!place.item.isRemoved() && place.item.getItem().getCount() == 5 && !place.arrow.isRemoved() && !place.trident.isRemoved(), what + ": something is gone from the ground");
    }

    private static void gone(Place place, String what) {
        check(place.item.isRemoved() && place.arrow.isRemoved() && place.trident.isRemoved(), what + ": something still lies there");
    }

    private static void stays(Place place) {
        int[] asked = new int[1];
        Consumer<ItemEntityPickupEvent.Pre> listener = event -> { if (event.getPlayer() == place.bot.player()) asked[0]++; };
        NeoForge.EVENT_BUS.addListener(ItemEntityPickupEvent.Pre.class, listener);
        try {
            place.open();
            place.drop();
            for (int i = 0; i < 20; i++) walk(place, place.bot);
            same(owned(place.bot), "0 0 0", "with an open window");
            lying(place, "with an open window");
            same(asked[0], 0, "other mods hear about it"); // Sophisticated Backpacks would put it away, whatever the answer is
            // Experience comes as usual.
            var at = place.bot.player().position();
            int before = place.bot.player().totalExperience;
            ExperienceOrb orb = new ExperienceOrb(place.scene.level, at.x, at.y, at.z, 7);
            place.scene.level.addFreshEntity(orb);
            place.bot.player().takeXpDelay = 0;
            place.bot.player().aiStep();
            check(place.bot.player().totalExperience > before, "no experience");
            // Closed and picked up in the same tick, and only once.
            place.close();
            for (int i = 0; i < 5; i++) walk(place, place.bot);
            same(owned(place.bot), "5 1 1", "after closing");
            gone(place, "after closing");
            check(asked[0] > 0, "the event does not come any more at all");
            // And open again
            place.open();
            place.drop();
            walk(place, place.bot);
            same(owned(place.bot), "5 1 1", "with the next window");
        } finally {
            NeoForge.EVENT_BUS.unregister(listener);
        }
    }

    private static void twoPlayers(Place place) {
        Bot third = place.scene.bot();
        place.open();
        place.drop();
        var at = place.bot.player().position();
        third.player().teleportTo(place.scene.level, at.x, at.y, at.z, 0, 0);
        walk(place, place.bot);
        lying(place, "the one with the window");
        walk(place, third);
        walk(place, place.bot);
        same(owned(third), "5 1 1", "the other one");
        same(owned(place.bot), "0 0 0", "the one with the window");
        place.close();
        walk(place, place.bot);
        same(owned(place.bot), "0 0 0", "there is nothing left");
        // Both stand there, the window closes in the same tick.
        place.open();
        place.drop();
        third.player().getInventory().clearContent();
        walk(place, place.bot);
        place.close();
        walk(place, place.bot);
        walk(place, third);
        same(owned(place.bot), "5 1 1", "closed just in time");
        same(owned(third), "0 0 0", "too late");
    }

    private static void disconnected(Place place) {
        place.open();
        place.drop();
        walk(place, place.bot);
        place.bot.disconnect();
        lying(place, "disconnected");
        place.bot.join();
        same(owned(place.bot), "0 0 0", "after joining again");
        var at = place.item.position();
        place.bot.player().teleportTo(place.scene.level, at.x, at.y, at.z, 0, 0);
        walk(place, place.bot);
        same(owned(place.bot), "5 1 1", "without a window");
        gone(place, "without a window");
    }

    private static void died(Place place) {
        var keep = place.scene.level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY);
        keep.set(true, null);
        place.open();
        place.drop();
        var at = place.item.position();
        walk(place, place.bot);
        place.bot.die();
        walk(place, place.bot);
        same(owned(place.bot), "0 0 0", "dead");
        lying(place, "dead");
        place.bot.respawn();
        place.scene.pass(5);
        place.bot.player().closeContainer();
        place.bot.player().teleportTo(place.scene.level, at.x, at.y, at.z, 0, 0);
        walk(place, place.bot);
        same(owned(place.bot), "5 1 1", "alive again");
        gone(place, "alive again");
    }

    private static void turnedOff(Place place) {
        ServerConfig.LEAVE_ITEMS_ON_GROUND.set(false);
        try {
            place.open();
            place.drop();
            walk(place, place.bot);
            same(owned(place.bot), "5 1 1", "with the setting off");
        } finally {
            ServerConfig.LEAVE_ITEMS_ON_GROUND.set(true);
        }
    }
}
