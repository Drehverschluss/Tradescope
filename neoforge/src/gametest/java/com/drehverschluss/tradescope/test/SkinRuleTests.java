package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;
import static com.drehverschluss.tradescope.test.SkinTests.has;
import static com.drehverschluss.tradescope.test.SkinTests.own;
import static com.drehverschluss.tradescope.test.SkinTests.progress;
import static com.drehverschluss.tradescope.test.SkinTests.run;
import static com.drehverschluss.tradescope.test.SkinTests.test;
import static com.drehverschluss.tradescope.test.SkinTests.told;

import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.skin.Unlock.Way;
import com.drehverschluss.tradescope.skin.model.SkinImport;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.google.gson.JsonParser;
import com.mojang.brigadier.suggestion.Suggestion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Y9 to Y13: skins for what the statistics of the game count, for helping to defeat something, set with a command, turned off in the config, and one pack for a server. */
final class SkinRuleTests {
    private static final ResourceLocation SKIN = test("by_command"), END = own("end"), WITHER = own("wither");
    private static final String NEW = "New skin for your market stall: By command";

    private SkinRuleTests() {}

    static void register() {
        add("y9_every_kind", SkinRuleTests::kinds);
        add("y9_tags_lists_numbers", SkinRuleTests::lists);
        add("y9_units_and_progress", SkinRuleTests::units);
        add("y9_words", SkinRuleTests::words);
        add("y9_old_statistics_and_restart", SkinRuleTests::old);
        add("y9_stays_when_it_sinks", SkinRuleTests::stays);
        add("y9_unknown_names", SkinRuleTests::unknown);
        TestList.addSlow("y9_seen_after_some_seconds", 200, SkinRuleTests::later);
        add("y10_helpers", SkinRuleTests::helpers);
        add("y10_helpers_with_arrows_and_wolves", SkinRuleTests::owners);
        add("y10_nobody_has_helped", SkinRuleTests::nobody);
        add("y10_helpers_are_saved", SkinRuleTests::saved);
        add("y10_bosses_of_the_game", SkinRuleTests::bosses);
        add("y10_gone_instead_of_dead", SkinRuleTests::gone);
        add("y10_farm", SkinRuleTests::farm);
        add("y11_condition_command", SkinRuleTests::commands);
        add("y11_condition_file", SkinRuleTests::file);
        add("y12_disabled_in_the_config", SkinRuleTests::disabled);
        add("y13_names_in_old_worlds", SkinRuleTests::oldWorld);
        add("y14_one_pack_for_a_server", SkinRuleTests::pack);
    }

    private static void add(String name, Consumer<Scene> test) {
        TestList.add(name, SkinTests.clean(scene -> {
            try {
                rules(scene.level.getServer(), null);
                test.accept(scene);
            } finally {
                rules(scene.level.getServer(), null);
            }
        }));
    }

    static Path rulesFile() {
        return Services.PLATFORM.configFolder().resolve("tradescope/skins.json");
    }

    /** What stands behind "unlock" for {@link #SKIN}. Null: only a command, as its file says. */
    private static void rules(MinecraftServer server, String unlock) {
        rulesAll(server, unlock == null ? null : "{\"" + SKIN + "\": " + unlock + "}");
    }

    static void rulesAll(MinecraftServer server, String content) {
        try {
            if (content == null) Files.deleteIfExists(rulesFile());
            else {
                Files.createDirectories(rulesFile().getParent());
                Files.writeString(rulesFile(), content);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Skins.apply(server);
        SkinUnlocks.applied(server);
    }

    /** Players of all tests have the same names, and the game remembers what they have done. */
    static Bot fresh(Scene scene) {
        Bot bot = scene.bot();
        ((Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear();
        return bot;
    }

    static void count(Bot bot, Stat<?> stat, int times) {
        bot.player().awardStat(stat, times);
        Mods.call(SkinUnlocks.class, "changed", bot.player());
    }

    private static String hint() {
        return Skins.get(SKIN).hint().getString();
    }

    // ---------------------------------------------------------------- statistics

    private static void kinds(Scene scene) {
        Bot bot = fresh(scene), other = fresh(scene);
        MinecraftServer server = scene.level.getServer();
        Map<String, Stat<?>> all = new java.util.LinkedHashMap<>();
        all.put("\"killed\": \"minecraft:zombie\"", Stats.ENTITY_KILLED.get(EntityType.ZOMBIE));
        all.put("\"kill\": \"minecraft:skeleton\"", Stats.ENTITY_KILLED.get(EntityType.SKELETON));
        all.put("\"killed_by\": \"minecraft:creeper\"", Stats.ENTITY_KILLED_BY.get(EntityType.CREEPER));
        all.put("\"mined\": \"minecraft:diamond_ore\"", Stats.BLOCK_MINED.get(Blocks.DIAMOND_ORE));
        all.put("\"crafted\": \"minecraft:cake\"", Stats.ITEM_CRAFTED.get(Items.CAKE));
        all.put("\"used\": \"minecraft:bread\"", Stats.ITEM_USED.get(Items.BREAD));
        all.put("\"broken\": \"minecraft:iron_pickaxe\"", Stats.ITEM_BROKEN.get(Items.IRON_PICKAXE));
        all.put("\"picked_up\": \"minecraft:stick\"", Stats.ITEM_PICKED_UP.get(Items.STICK));
        all.put("\"dropped\": \"minecraft:dirt\"", Stats.ITEM_DROPPED.get(Items.DIRT));
        all.put("\"custom\": \"minecraft:traded_with_villager\"", Stats.CUSTOM.get(Stats.TRADED_WITH_VILLAGER));
        all.put("\"minecraft:custom\": \"minecraft:jump\"", Stats.CUSTOM.get(Stats.JUMP));
        all.put("\"tradescope_tests:petted\": \"minecraft:cat\"", TestStatistics.petted.get(EntityType.CAT));
        same(net.minecraft.core.registries.BuiltInRegistries.STAT_TYPE.keySet().stream().filter(id -> id.getNamespace().equals("minecraft")).count(), 9L, "kinds of the game, is one new?");
        all.forEach((unlock, stat) -> {
            SkinTests.forget(server);
            rules(server, "{" + unlock + ", \"count\": 3}");
            told(bot);
            count(bot, stat, 2);
            same(told(bot), List.of(), unlock + ": two of three");
            check(!has(bot, SKIN), unlock + ": too early");
            same(progress(bot, SKIN), "2 / 3", unlock);
            count(bot, stat, 1);
            same(told(bot), List.of(NEW), unlock + ": three");
            same(SkinUnlocks.way(server, bot.player().getUUID(), SKIN), Way.STATISTIC, "the way it remembers");
            check(!has(other, SKIN) && progress(bot, SKIN) == null, unlock + ": somebody else, or still a number");
        });
        // Without a number one is enough, and there is nothing to show
        SkinTests.forget(server);
        rules(server, "{\"mined\": \"minecraft:stone\"}");
        check(progress(bot, SKIN) == null, "a number for a single one");
        count(bot, Stats.BLOCK_MINED.get(Blocks.STONE), 1);
        check(told(bot).size() == 1, "one is enough");
        // Together with the other ways
        SkinTests.forget(server);
        rules(server, "[\"command\", {\"advancement\": \"minecraft:end/kill_dragon\"}, {\"mined\": \"minecraft:dirt\", \"count\": 2}]");
        count(bot, Stats.BLOCK_MINED.get(Blocks.DIRT), 2);
        check(told(bot).size() == 1, "one of several ways");
        // Taken away by an operator it stays away
        SkinUnlocks.lock(server, bot.player().getUUID(), SKIN);
        count(bot, Stats.BLOCK_MINED.get(Blocks.DIRT), 2);
        told(bot);
        check(!has(bot, SKIN), "the statistic brings it back");
    }

    private static void lists(Scene scene) {
        Bot bot = fresh(scene);
        MinecraftServer server = scene.level.getServer();
        Stat<?> zombie = Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), skeleton = Stats.ENTITY_KILLED.get(EntityType.SKELETON), cow = Stats.ENTITY_KILLED.get(EntityType.COW);
        rules(server, "{\"killed\": \"#minecraft:undead\", \"count\": 10}");
        count(bot, zombie, 6);
        count(bot, cow, 50);
        count(bot, skeleton, 3);
        same(told(bot).size() + " " + progress(bot, SKIN), "0 9 / 10", "a tag counts all of them together");
        count(bot, skeleton, 1);
        same(told(bot), List.of(NEW), "a tag");
        rules(server, "{\"mined\": \"#c:ores\", \"count\": 2}");
        same(hint() + ", " + progress(fresh(scene), SKIN), "Mine: Ores (2), 0 / 2", "a tag of blocks");
        // All of a list, or one
        SkinTests.forget(server);
        ((Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear();
        rules(server, "{\"killed\": [\"minecraft:zombie\", \"minecraft:skeleton\"], \"count\": 4}");
        count(bot, zombie, 9);
        same(told(bot).size() + " " + progress(bot, SKIN), "0 4 / 8", "one of two, and too many of one do not count for the other");
        count(bot, skeleton, 4);
        same(told(bot), List.of(NEW), "both");
        SkinTests.forget(server);
        ((Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear();
        rules(server, "{\"killed\": [\"minecraft:zombie\", \"minecraft:skeleton\", \"missing_mod:thing\"], \"count\": 4, \"any\": true}");
        count(bot, zombie, 1);
        count(bot, skeleton, 3);
        same(told(bot).size() + " " + progress(bot, SKIN), "0 3 / 4", "with any the one that is the furthest");
        count(bot, skeleton, 1);
        same(told(bot), List.of(NEW), "one is enough");
        // A number for each
        SkinTests.forget(server);
        ((Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear();
        rules(server, "{\"killed\": {\"minecraft:zombie\": 10000, \"minecraft:skeleton\": 5000}}");
        count(bot, zombie, 3512);
        same(progress(bot, SKIN), "3,512 / 15,000", "large numbers");
        count(bot, zombie, 6488);
        check(told(bot).isEmpty(), "only the zombies");
        count(bot, skeleton, 5000);
        same(told(bot), List.of(NEW), "both numbers");
        // Two kinds at once
        SkinTests.forget(server);
        rules(server, "{\"killed\": {\"minecraft:cow\": 1}, \"crafted\": {\"minecraft:cake\": 2}}");
        count(bot, cow, 1);
        check(told(bot).isEmpty(), "only one kind");
        count(bot, Stats.ITEM_CRAFTED.get(Items.CAKE), 2);
        same(told(bot), List.of(NEW), "two kinds");
        // All monsters
        SkinTests.forget(server);
        ((Map<?, ?>) Mods.get(bot.player().getStats(), "stats")).clear();
        rules(server, "{\"killed\": \"monsters\", \"count\": 3}");
        count(bot, cow, 5);
        count(bot, zombie, 1);
        count(bot, Stats.ENTITY_KILLED.get(EntityType.ENDERMAN), 1);
        same(told(bot).size() + " " + progress(bot, SKIN), "0 2 / 3", "a cow is no monster");
        count(bot, Stats.ENTITY_KILLED.get(EntityType.GHAST), 1);
        same(told(bot), List.of(NEW), "monsters");
    }

    private static void units(Scene scene) {
        Bot bot = fresh(scene);
        MinecraftServer server = scene.level.getServer();
        Stat<?> time = Stats.CUSTOM.get(Stats.PLAY_TIME), horse = Stats.CUSTOM.get(Stats.HORSE_ONE_CM), damage = Stats.CUSTOM.get(Stats.DAMAGE_DEALT);
        rules(server, "{\"custom\": \"minecraft:play_time\", \"count\": \"10h\"}");
        count(bot, time, 4 * 72_000);
        same(progress(bot, SKIN) + ", " + hint(), "4 / 10 h, Time Played (10 h)", "hours");
        count(bot, time, 6 * 72_000 - 1);
        same(told(bot).size() + " " + progress(bot, SKIN), "0 9.9 / 10 h", "a tick is missing, and nothing is rounded up");
        count(bot, time, 1);
        same(told(bot), List.of(NEW), "ten hours");
        SkinTests.forget(server);
        rules(server, "{\"custom\": \"minecraft:horse_one_cm\", \"count\": \"5km\"}");
        count(bot, horse, 320_000);
        same(progress(bot, SKIN), "3.2 / 5 km", "a way");
        String[][] written = {{"horse_one_cm", "\"200m\"", "200 m"}, {"horse_one_cm", "\"2.5 km\"", "2.5 km"}, {"horse_one_cm", "50000", "500 m"}, {"play_time", "\"30min\"", "30 min"}, {"play_time", "\"45s\"", "45 s"}, {"play_time", "72000", "1 h"}, {"jump", "\"1500000\"", "1,500,000"}, {"damage_dealt", "1000", "100"}};
        for (String[] one : written) {
            rules(server, "{\"custom\": \"minecraft:" + one[0] + "\", \"count\": " + one[1] + "}");
            check(hint().endsWith("(" + one[2] + ")"), one[1] + " became " + hint());
        }
        rules(server, "{\"custom\": \"tradescope_tests:broom_one_cm\", \"count\": \"1km\"}");
        count(bot, Stats.CUSTOM.get(TestStatistics.BROOM), 100_000);
        same(told(bot), List.of(NEW), "a way another mod counts");
        // What is wrong gives the skin to nobody
        for (String wrong : new String[] {"\"5km\"", "\"10x\"", "0", "-3", "1.5", "\"99999999999999\"", "true", "[1]", "\"\""}) {
            rules(server, "{\"custom\": \"minecraft:jump\", \"count\": " + wrong + "}");
            same(hint(), "Not unlocked yet", "count " + wrong);
        }
        count(bot, damage, 5);
    }

    private static void words(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Map<String, String> all = new java.util.LinkedHashMap<>();
        all.put("{\"killed\": \"minecraft:wither\"}", "Defeat Wither");
        all.put("{\"killed\": \"minecraft:zombie\", \"count\": 10000}", "Defeat: Zombie (10,000)");
        all.put("{\"killed\": {\"minecraft:zombie\": 10000, \"minecraft:skeleton\": 5000}}", "Defeat: Zombie (10,000), Skeleton (5,000)");
        all.put("{\"killed\": [\"minecraft:zombie\", \"minecraft:skeleton\"], \"any\": true, \"count\": 5}", "Defeat: Zombie (5) / Skeleton (5)");
        all.put("{\"killed\": \"#minecraft:undead\", \"count\": 7}", "Defeat: Undead (7)");
        all.put("{\"killed\": \"#some_pack:big/fire_monsters\", \"count\": 7}", "Defeat: fire monsters (7)");
        all.put("{\"killed\": \"monsters\", \"count\": 1000}", "Defeat: Monsters (1,000)");
        all.put("{\"killed_by\": \"minecraft:creeper\", \"count\": 3}", "Be defeated by: Creeper (3)");
        all.put("{\"mined\": \"minecraft:diamond_ore\", \"count\": 1000}", "Mine: Diamond Ore (1,000)");
        all.put("{\"crafted\": \"minecraft:cake\", \"count\": 100}", "Craft: Cake (100)");
        all.put("{\"used\": \"minecraft:bread\", \"count\": 2}", "Use: Bread (2)");
        all.put("{\"broken\": \"minecraft:iron_pickaxe\", \"count\": 2}", "Wear out: Iron Pickaxe (2)");
        all.put("{\"picked_up\": \"minecraft:stick\", \"count\": 2}", "Pick up: Stick (2)");
        all.put("{\"dropped\": \"minecraft:stick\"}", "Drop: Stick");
        all.put("{\"custom\": \"minecraft:traded_with_villager\", \"count\": 500}", "Traded with Villagers (500)");
        all.put("{\"custom\": \"tradescope:stall_sales\", \"count\": 100}", "Sales at Own Market Stalls (100)");
        all.put("{\"tradescope_tests:petted\": \"minecraft:cat\", \"count\": 5}", "Petted: Cat (5)");
        all.put("{\"killed\": {\"minecraft:cow\": 1}, \"crafted\": {\"minecraft:cake\": 2}}", "Defeat: Cow; Craft: Cake (2)");
        all.put("[{\"mined\": \"minecraft:stone\", \"count\": 5}, {\"advancement\": \"minecraft:end/kill_dragon\"}]", "Needs the advancement \"Free the End\" / Mine: Stone (5)");
        all.forEach((unlock, text) -> {
            rules(server, unlock);
            same(hint(), text, unlock);
        });
        same(Skins.get(test("counted")).hint().getString(), "Defeat: Stray (10,000), Bogged (5,000)", "a skin with the condition in its own file");
    }

    private static void old(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = fresh(scene);
        count(bot, Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), 7);
        // The skin comes later: with /reload, or while the player is away
        rules(server, "{\"killed\": \"minecraft:zombie\", \"count\": 5}");
        same(told(bot), List.of(NEW), "what was counted before there was a skin");
        SkinTests.forget(server);
        rules(server, "{\"killed\": \"minecraft:zombie\", \"count\": 10}");
        bot.disconnect(); // that writes the statistics
        Bot again = new Bot(scene.level, bot.player().getScoreboardName(), bot.player().position(), true);
        try {
            check(told(again).isEmpty() && progress(again, SKIN).equals("7 / 10"), "after coming back: " + progress(again, SKIN));
            count(again, Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), 3);
            again.disconnect();
            SkinTests.forget(server);
            again.join();
            same(told(again), List.of(NEW), "when joining");
        } finally {
            again.disconnect();
            bot.join();
        }
    }

    private static void stays(Scene scene) {
        Bot bot = fresh(scene);
        MinecraftServer server = scene.level.getServer();
        Stat<?> since = Stats.CUSTOM.get(Stats.TIME_SINCE_DEATH);
        rules(server, "{\"custom\": \"minecraft:time_since_death\", \"count\": \"1h\"}");
        count(bot, since, 72_000);
        same(told(bot), List.of(NEW), "an hour");
        bot.player().resetStat(since);
        SkinUnlocks.applied(server);
        check(has(bot, SKIN) && told(bot).isEmpty(), "it is gone with the number");
        rules(server, "{\"killed\": \"minecraft:wither\", \"count\": 99}");
        check(has(bot, SKIN), "another condition has taken it away");
    }

    private static void unknown(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = fresh(scene);
        check(Skins.isThere(test("no_such_name")) && Skins.get(test("no_such_name")).hint().getString().equals("Defeat: missing_mod:dragon (5)"), "a skin with a name nobody knows: " + Skins.get(test("no_such_name")));
        for (String unlock : new String[] {"{\"killed\": \"minecraft:zombi\"}", "{\"mined\": \"#c:no_ores\"}", "{\"missing_mod:drunk\": \"minecraft:potion\"}", "{\"killed\": [\"minecraft:zombie\", \"missing_mod:dragon\"]}", "{\"mined\": \"minecraft:nonsense\", \"count\": 1}"}) {
            rules(server, unlock);
            for (Stat<?> stat : new Stat<?>[] {Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), Stats.ENTITY_KILLED.get(EntityType.PIG), Stats.BLOCK_MINED.get(Blocks.AIR)}) count(bot, stat, 5);
            check(told(bot).isEmpty() && !has(bot, SKIN) && Skins.isThere(SKIN), unlock + " gives it to somebody, or the skin is gone");
        }
    }

    /** The game says nothing when a number changes: it is looked at now and then, without anybody doing something. */
    private static void later(net.minecraft.gametest.framework.GameTestHelper helper) {
        Scene scene = new Scene(helper);
        MinecraftServer server = scene.level.getServer();
        SkinTests.forget(server);
        rules(server, "{\"custom\": \"minecraft:jump\", \"count\": 5}");
        Bot bot = fresh(scene);
        bot.player().awardStat(Stats.CUSTOM.get(Stats.JUMP), 5);
        check(!has(bot, SKIN), "at once");
        helper.runAfterDelay(70, () -> {
            try {
                check(has(bot, SKIN), "still not seen after more than three seconds");
                TestMod.LOG.info("[OK] y9_seen_after_some_seconds");
                helper.succeed();
            } finally {
                rules(server, null);
                SkinTests.forget(server);
                scene.close();
            }
        });
    }

    // ---------------------------------------------------------------- helping

    private static <T extends Mob> T mob(Scene scene, EntityType<T> type) {
        T mob = type.create(scene.level);
        mob.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(scene.origin).add(0, 3, 0));
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        scene.level.addFreshEntity(mob);
        return mob;
    }

    private static void hit(LivingEntity victim, Bot bot, float damage) {
        victim.invulnerableTime = 0;
        victim.hurt(victim.level().damageSources().playerAttack(bot.player()), damage);
    }

    private static int killed(Bot bot, EntityType<?> type) {
        return bot.player().getStats().getValue(Stats.ENTITY_KILLED.get(type));
    }

    static int helped(Bot bot, EntityType<?> type) {
        Map<?, ?> own = (Map<?, ?>) ((Map<?, ?>) Mods.get(SkinTests.unlocks(bot.player().server), "helped")).get(bot.player().getUUID());
        return own == null || !own.containsKey(EntityType.getKey(type)) ? 0 : (int) own.get(EntityType.getKey(type));
    }

    /** "killed + helped". */
    private static String both(Bot bot, EntityType<?> type) {
        return killed(bot, type) + " + " + helped(bot, type);
    }

    private static void helpers(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot a = fresh(scene), b = fresh(scene), beside = fresh(scene);
        rules(server, "{\"killed\": \"minecraft:zombie\", \"count\": 1}");
        Mob zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 3);
        hit(zombie, a, 1);
        hit(zombie, b, 100);
        check(zombie.isDeadOrDying(), "it lives");
        same(told(a) + " " + told(b) + " " + told(beside), List.of(NEW) + " " + List.of(NEW) + " []", "both have hurt it, the third one only stood there");
        same(both(a, EntityType.ZOMBIE) + ", " + both(b, EntityType.ZOMBIE) + ", " + both(beside, EntityType.ZOMBIE), "0 + 1, 1 + 0, 0 + 0", "never both for the same one");
        zombie.discard();
        told(a);
        same(both(a, EntityType.ZOMBIE), "0 + 1", "it counts again when it is gone");
        // Several in one tick
        List<Mob> many = new ArrayList<>();
        for (int i = 0; i < 6; i++) many.add(mob(scene, EntityType.ZOMBIE));
        for (int i = 0; i < 6; i++) {
            hit(many.get(i), a, 2);
            hit(many.get(i), b, 2);
            hit(many.get(i), i < 2 ? a : b, 100);
        }
        told(a);
        same(both(a, EntityType.ZOMBIE) + ", " + both(b, EntityType.ZOMBIE), "2 + 5, 5 + 2", "six in one tick");
        many.forEach(Entity::discard);
        // Not for what no skin asks for, and not for somebody who has left
        Mob cow = mob(scene, EntityType.COW);
        hit(cow, a, 1);
        check(!Services.PLATFORM.persistentData(cow).contains("tradescope_fought"), "something is written to a cow");
        hit(cow, b, 100);
        told(a);
        same(both(a, EntityType.COW), "0 + 0", "a cow");
        cow.discard();
        zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        a.disconnect();
        hit(zombie, b, 100);
        SkinUnlocks.tick(server);
        zombie.discard();
        a.join();
        same(helped(a, EntityType.ZOMBIE), 5, "somebody who was not there when it died");
    }

    private static void owners(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot a = fresh(scene), b = fresh(scene);
        rules(server, "{\"killed\": \"minecraft:skeleton\", \"count\": 1000}");
        var sources = scene.level.damageSources();
        Mob skeleton = mob(scene, EntityType.SKELETON);
        Arrow arrow = new Arrow(scene.level, a.player(), new ItemStack(Items.ARROW), null);
        skeleton.hurt(sources.arrow(arrow, a.player()), 2);
        hit(skeleton, b, 100);
        told(a);
        same(both(a, EntityType.SKELETON) + ", " + both(b, EntityType.SKELETON), "0 + 1, 1 + 0", "an arrow");
        skeleton.discard();
        // The wolf strikes last: the game counts it for nobody
        skeleton = mob(scene, EntityType.SKELETON);
        Wolf wolf = mob(scene, EntityType.WOLF);
        wolf.tame(a.player());
        skeleton.hurt(sources.mobAttack(wolf), 100);
        check(skeleton.isDeadOrDying(), "it lives");
        told(a);
        same(both(a, EntityType.SKELETON), "0 + 2", "the own wolf");
        skeleton.discard();
        // Magic, once with somebody behind it and once with something that belongs to somebody
        skeleton = mob(scene, EntityType.SKELETON);
        skeleton.hurt(sources.indirectMagic(arrow, null), 2);
        skeleton.invulnerableTime = 0;
        skeleton.hurt(sources.indirectMagic(b.player(), b.player()), 100);
        told(a);
        same(both(a, EntityType.SKELETON) + ", " + both(b, EntityType.SKELETON), "0 + 3, 2 + 0", "a spell and what was thrown");
        skeleton.discard();
        wolf.discard();
        arrow.discard();
    }

    private static void nobody(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot a = fresh(scene);
        rules(server, "{\"killed\": \"minecraft:zombie\", \"count\": 1}");
        var sources = scene.level.damageSources();
        for (var source : List.of(sources.genericKill(), sources.fellOutOfWorld(), sources.lava(), sources.fall())) {
            Mob zombie = mob(scene, EntityType.ZOMBIE);
            zombie.hurt(source, Float.MAX_VALUE);
            check(zombie.isDeadOrDying(), source.getMsgId() + ": it lives");
            zombie.discard();
        }
        Mob zombie = mob(scene, EntityType.ZOMBIE);
        run(server, 2, new ArrayList<>(), "kill " + zombie.getUUID());
        check(zombie.isDeadOrDying(), "/kill");
        zombie.discard();
        // Hit, but not hurt; and one that only leaves
        zombie = mob(scene, EntityType.ZOMBIE);
        zombie.setInvulnerable(true);
        hit(zombie, a, 5);
        zombie.setInvulnerable(false);
        zombie.kill();
        zombie.discard();
        zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        zombie.discard();
        check(told(a).isEmpty(), "somebody gets it");
        same(both(a, EntityType.ZOMBIE), "0 + 0", "nobody has done anything");
        // Hurt by a player first: that has helped, whatever has ended it
        zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        zombie.invulnerableTime = 0;
        zombie.hurt(sources.lava(), 100);
        told(a);
        same(both(a, EntityType.ZOMBIE), "0 + 1", "hurt first, then lava");
        zombie.discard();
    }

    private static void saved(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot a = fresh(scene), b = fresh(scene);
        rules(server, "{\"killed\": [\"minecraft:zombie\", \"minecraft:drowned\"], \"count\": 3}");
        Mob zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        CompoundTag tag = new CompoundTag();
        zombie.save(tag);
        zombie.discard();
        Mob again = (Mob) EntityType.create(tag, scene.level).orElseThrow();
        scene.level.addFreshEntity(again);
        hit(again, b, 100);
        told(a);
        same(both(a, EntityType.ZOMBIE), "0 + 1", "after its chunk was unloaded or the server has started again");
        again.discard();
        // It drowns in between
        zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        Mob drowned = zombie.convertTo(EntityType.DROWNED, true);
        net.neoforged.neoforge.event.EventHooks.onLivingConvert(zombie, drowned);
        hit(drowned, b, 100);
        told(a);
        same(both(a, EntityType.DROWNED), "0 + 1", "another creature by now");
        drowned.discard();
        // The counter itself, with a creature of a mod that is not there
        CompoundTag written = ((SkinUnlocks) SkinTests.unlocks(server)).save(new CompoundTag(), server.registryAccess());
        written.getCompound("helped").getCompound(a.player().getStringUUID()).putInt("missing_mod:dragon", 4);
        Object loaded = Mods.call(SkinUnlocks.class, "load", written, server.registryAccess());
        same(((Map<?, ?>) ((Map<?, ?>) Mods.get(loaded, "helped")).get(a.player().getUUID())).toString().contains("missing_mod:dragon=4"), true, "after a restart");
        same(((SkinUnlocks) loaded).save(new CompoundTag(), server.registryAccess()).getCompound("helped"), written.getCompound("helped"), "saved again");
    }

    /** With the real ways they die in. */
    private static void bosses(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        rules(server, "{\"killed\": [\"minecraft:ender_dragon\", \"minecraft:wither\", \"minecraft:warden\", \"minecraft:elder_guardian\"], \"count\": 1}");
        for (EntityType<? extends Mob> type : List.of(EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN, EntityType.ELDER_GUARDIAN)) {
            Bot a = fresh(scene), b = fresh(scene);
            Mob boss = mob(scene, type);
            if (boss instanceof net.minecraft.world.entity.boss.wither.WitherBoss wither) wither.setInvulnerableTicks(0);
            strike(boss, a, 5);
            for (int i = 0; i < 40 && !boss.isRemoved() && !(boolean) Mods.get(boss, "dead"); i++) strike(boss, b, 1000);
            for (int i = 0; i < 400 && !boss.isRemoved(); i++) boss.tick();
            check(boss.isRemoved(), type + " is still there");
            told(a);
            same(both(a, type) + ", " + both(b, type), "0 + 1, 1 + 0", EntityType.getKey(type).toString());
        }
        scene.clearGround();
    }

    private static void strike(Mob boss, Bot bot, float damage) {
        boss.invulnerableTime = 0;
        if (boss instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon dragon) dragon.hurt(dragon.head, dragon.level().damageSources().playerAttack(bot.player()), damage);
        else hit(boss, bot, damage);
    }

    /** What some creatures of mods do: they never die for the game, or the game counts first and they fall apart much later. */
    private static void gone(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot a = fresh(scene), b = fresh(scene);
        rules(server, "{\"killed\": \"minecraft:zombie\", \"count\": 100}");
        Mob zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        hit(zombie, b, 2);
        zombie.setHealth(0);
        zombie.remove(Entity.RemovalReason.KILLED);
        told(a);
        same(both(a, EntityType.ZOMBIE) + ", " + both(b, EntityType.ZOMBIE), "0 + 1, 0 + 1", "gone without dying");
        zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        hit(zombie, b, 2);
        b.player().killedEntity(scene.level, zombie);
        told(a);
        for (int i = 0; i < 3; i++) SkinUnlocks.tick(server);
        zombie.remove(Entity.RemovalReason.KILLED);
        told(a);
        same(both(a, EntityType.ZOMBIE) + ", " + both(b, EntityType.ZOMBIE), "0 + 2, 1 + 1", "counted by the game first");
        zombie = mob(scene, EntityType.ZOMBIE);
        hit(zombie, a, 2);
        zombie.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        told(a);
        same(helped(a, EntityType.ZOMBIE), 2, "its chunk is unloaded");
    }

    /** 500 creatures, two players, ten hits each: what it costs beside what the game does anyway. */
    private static void farm(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot a = fresh(scene), b = fresh(scene);
        double[] took = new double[2];
        for (int round = 0; round < 6; round++) {
            boolean on = round % 2 == 1;
            rules(server, on ? "{\"killed\": \"monsters\", \"count\": 1000000}" : null);
            List<Mob> all = new ArrayList<>();
            for (int i = 0; i < 500; i++) all.add(mob(scene, EntityType.HUSK)); // no skin of the tests asks for them
            long start = System.nanoTime();
            for (int hit = 0; hit < 10; hit++) for (Mob zombie : all) hit(zombie, hit % 2 == 0 ? a : b, hit == 9 ? 100 : 0.5F);
            SkinUnlocks.tick(server);
            if (round > 1) took[on ? 1 : 0] += (System.nanoTime() - start) / 2e6;
            all.forEach(Entity::discard);
            scene.clearGround();
        }
        same(helped(a, EntityType.HUSK), 1500, "helped with 500 in three rounds");
        TestMod.LOG.info("[INFO] y10_farm: 500 creatures with 10 hits each and all of them dying in one tick: {} ms without, {} ms with a skin for monsters", Math.round(took[0] * 10) / 10.0, Math.round(took[1] * 10) / 10.0);
    }

    // ---------------------------------------------------------------- the command

    private static List<String> suggested(MinecraftServer server, String typed) {
        var dispatcher = server.getCommands().getDispatcher();
        return dispatcher.getCompletionSuggestions(dispatcher.parse(typed, server.createCommandSourceStack())).join().getList().stream().map(Suggestion::getText).toList();
    }

    private static void commands(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = fresh(scene);
        List<String> said = new ArrayList<>();
        String start = "tradescope skin condition ";
        String before = Skins.get(WITHER).hint().getString(), done = Skins.get(WITHER).done().getString();
        check(run(server, 1, said, start + "wither always") <= 0 && !has(bot, WITHER), "without the rights of an operator");
        said.clear();
        same(run(server, 2, said, start + "wither kill minecraft:zombie 10000"), 1, "a statistic: " + said);
        same(said, List.of("How to get the skin \"Wither\" now: Defeat: Zombie (10,000)"), "what it says");
        same(Skins.get(WITHER).hint().getString() + " " + Skins.get(WITHER).done().getString(), "Defeat: Zombie (10,000) Defeat: Zombie (10,000)", "the texts of the file do not fit any more");
        bot.read();
        same(bot.client.looks.skins().stream().filter(skin -> skin.id().equals(WITHER)).findFirst().orElseThrow().hint().getString(), "Defeat: Zombie (10,000)", "the client knows it at once");
        SkinTests.award(bot, "tradescope:looks/wither");
        check(told(bot).isEmpty() && !has(bot, WITHER), "the condition of the file still counts");
        count(bot, Stats.ENTITY_KILLED.get(EntityType.ZOMBIE), 10_000);
        check(told(bot).size() == 1 && has(bot, WITHER), "the new one does not count");
        // What somebody has stays, whatever happens to the condition
        same(run(server, 2, said, start + "wither command"), 1, "command");
        check(has(bot, WITHER), "gone with the condition");
        SkinTests.forget(server);
        same(run(server, 2, said, start + "wither always"), 1, "always");
        check(has(bot, WITHER), "not for everybody");
        String[][] all = {{"mined minecraft:diamond_ore 1000", "Mine: Diamond Ore (1,000)"}, {"custom minecraft:play_time 10h", "Time Played (10 h)"}, {"custom minecraft:horse_one_cm 2.5km", "Distance by Horse (2.5 km)"}, {"killed #minecraft:undead 50", "Defeat: Undead (50)"}, {"killed monsters 7", "Defeat: Monsters (7)"},
            {"killed minecraft:warden", "Defeat Warden"}, {"tradescope_tests:petted minecraft:cat 5", "Petted: Cat (5)"}, {"advancement minecraft:end/kill_dragon", "Needs the advancement \"Free the End\""}, {"custom tradescope:stall_sales 100", "Sales at Own Market Stalls (100)"}, {"crafted cake 3", "Craft: Cake (3)"}};
        for (String[] one : all) {
            said.clear();
            same(run(server, 2, said, start + "wither " + one[0]), 1, one[0] + ": " + said);
            same(Skins.get(WITHER).hint().getString(), one[1], one[0]);
        }
        // Mistakes change nothing
        String now = read();
        for (String wrong : new String[] {"wither killed minecraft:zombi 5", "wither killed #minecraft:nonsense 5", "wither custom minecraft:jump 5km", "wither killed zombie 0", "wither killed zombie 99999999999", "wither advancement minecraft:nonsense", "nonsense always", "market command", "wither kiled zombie"}) {
            check(run(server, 2, said, start + wrong) <= 0, wrong + " was taken");
            same(read(), now, wrong);
        }
        // Back to the file
        same(run(server, 2, said, start + "wither reset"), 1, "reset");
        same(Skins.get(WITHER).hint().getString() + Skins.get(WITHER).done().getString(), before + done, "the texts of the file are back");
        same(read(), "{}\n", "the file");
        // The condition of the file itself: its texts fit
        run(server, 2, said, start + "end advancement minecraft:end/kill_dragon");
        same(Skins.get(END).hint().getString(), "Defeat the Ender Dragon", "the same condition as in the file");
        // While typing
        check(suggested(server, start).containsAll(List.of("tradescope:wither", "tradescope_tests:by_command")) && !suggested(server, start).contains("tradescope:market"), "skins: " + suggested(server, start));
        check(suggested(server, start + "wither ").containsAll(List.of("always", "command", "reset", "advancement", "kill", "killed", "mined", "custom", "tradescope_tests:petted")), "ways: " + suggested(server, start + "wither "));
        check(suggested(server, start + "wither kill ").containsAll(List.of("monsters", "#minecraft:undead", "minecraft:zombie")), "creatures");
        check(suggested(server, start + "wither custom minecraft:pl").contains("minecraft:play_time") && suggested(server, start + "wither mined #c:or").contains("#c:ores") && suggested(server, start + "wither advancement minecraft:end/ki").contains("minecraft:end/kill_dragon"), "names");
    }

    private static String read() {
        try {
            return Files.readString(rulesFile());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void file(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = fresh(scene);
        List<String> said = new ArrayList<>();
        // Written by hand: comments, a skin that does not exist, the market stall and a mistake
        rulesAll(server, "{\"_note\": \"mine\", \"missing:skin\": \"always\", \"tradescope:market\": \"command\", \"tradescope:end\": {\"nonsense\": 1}, \"" + SKIN + "\": \"always\"}");
        check(has(bot, SKIN) && has(bot, StallData.MARKET) && !has(bot, END) && Skins.isThere(END), "what counts");
        SkinTests.award(bot, "minecraft:end/kill_dragon");
        told(bot);
        check(!has(bot, END), "with a mistake somebody gets it by playing");
        same(run(server, 2, said, "tradescope skin condition nether command"), 1, "another one beside them");
        same(JsonParser.parseString(read()).getAsJsonObject().keySet().size(), 6, "what stood there is still there");
        // Not readable at all: nothing is written over it
        rulesAll(server, "{ this is no");
        check(Skins.isThere(END) && !has(bot, SKIN), "without the file everything is as in the packs");
        same(run(server, 2, said, "tradescope skin condition nether command"), 0, "changing it");
        same(read(), "{ this is no", "the file is still as somebody has written it");
        SkinUnlocks.applied(server);
        check(has(bot, END), "the condition of the pack");
    }

    // ---------------------------------------------------------------- turned off

    private static void disabled(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Market market = new Market(scene, 3);
        Bot owner = market.owner;
        List<String> said = new ArrayList<>();
        try {
            SkinUnlocks.unlock(server, owner.player().getUUID(), WITHER, Way.COMMAND);
            SkinUnlocks.unlock(server, owner.player().getUUID(), END, Way.COMMAND);
            Market.done(owner.chooseSkin(owner.containerId(), WITHER), "choosing");
            StallEntity stall = market.stall();
            same(stall.look().data().visible().form(), WITHER, "before");
            Skins.tick(server);
            // As if somebody has saved the file: the window is open all the time
            ServerConfig.DISABLED_SKINS.set(List.of("tradescope:wither", "tradescope:nonsense", "tradescope:market", "not an id!"));
            Skins.tick(server);
            owner.read();
            same(stall.look().data().visible().form(), StallData.MARKET, "its stall shows the market stall");
            same(stall.look().data().skin(), Optional.of(WITHER), "and remembers its skin");
            check(owner.client.looks.skins().stream().anyMatch(skin -> skin.id().equals(WITHER) && !skin.there()), "the client does not know it");
            check(Skins.isThere(StallData.MARKET) && Skins.isThere(END), "others are gone as well");
            refused(owner.chooseSkin(owner.containerId(), WITHER), "answer.skin_gone", "a forged request");
            refused(owner.chooseSkin(owner.containerId(), test("nonsense")), "answer.skin_gone", "a skin that does not exist");
            StallTests.op(owner);
            owner.player().setGameMode(GameType.CREATIVE);
            refused(owner.chooseSkin(owner.containerId(), WITHER), "answer.skin_gone", "an operator in creative mode");
            owner.player().setGameMode(GameType.SURVIVAL);
            StallTests.deop(owner);
            stall.checkSkin();
            same(stall.look().data().skin(), Optional.of(WITHER), "nobody has taken it away");
            check(has(owner, WITHER), "it is not unlocked any more");
            run(server, 2, said, "tradescope skin list");
            check(said.stream().anyMatch(line -> line.startsWith("Wither: tradescope:wither") && line.endsWith("(disabled)")), "the list: " + said);
            // The short name works too, and stalls of professions stay
            ServerConfig.DISABLED_SKINS.set(List.of("end", "minecraft:butcher"));
            Skins.tick(server);
            check(!Skins.isThere(END) && Skins.isThere(WITHER), "another list");
            same(stall.look().data().visible().form(), WITHER, "it is back by itself");
            check(StallForm.all(scene.level.registryAccess()).contains(own("butcher")), "the stall of a profession is gone");
            // After /reload it is still off
            Skins.apply(server);
            check(!Skins.isThere(END), "after /reload");
        } finally {
            StallTests.deop(owner);
            ServerConfig.DISABLED_SKINS.set(List.of());
            Skins.tick(server);
            market.end();
        }
        check(Skins.isThere(END) && Skins.isThere(WITHER), "back");
    }

    // ---------------------------------------------------------------- worlds from before the new name

    private static void oldWorld(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = fresh(scene);
        String player = NbtUtils.createUUID(bot.player().getUUID()).toString();
        // Written down from a world of phase 9c, not made with the code of today
        CompoundTag unlocks = parse("{players:[{player:" + player + ",looks:[{look:\"tradescope:end\",way:\"advancement\",open:1b,told:1b},{look:\"tradescope:nether\",way:\"command\",open:0b,told:1b}]}]}");
        Object loaded = Mods.call(SkinUnlocks.class, "load", unlocks, server.registryAccess());
        ((Map<Object, Object>) unchecked(Mods.get(SkinTests.unlocks(server), "players"))).putAll(unchecked(Mods.get(loaded, "players")));
        check(has(bot, END) && !has(bot, own("nether")), "what was unlocked");
        same(Mods.get(SkinUnlocks.class, "FILE"), "tradescope_looks", "the name of the file");
        var main = StallTests.floor(scene.level, scene.origin);
        try {
            StallEntity stall = com.drehverschluss.tradescope.stall.Stalls.place(scene.level, main, net.minecraft.core.Direction.NORTH, StallData.NEW.withTier(2).withOwner(bot.player().getGameProfile()).withKeeper(StallData.Keeper.OWNER));
            CompoundTag tag = CopyTests.saved(stall);
            tag.getCompound("stall").putString("look", "tradescope:end");
            tag.putBoolean("look_granted", true);
            StallEntity again = CopyTests.loaded(stall, tag);
            same(again.look().data().visible().form(), END, "a stall of an old world");
            check((boolean) Mods.get(again, "skinGranted"), "an operator has given it the skin");
            CompoundTag now = new CompoundTag();
            again.saveForWorld(now, server.registryAccess());
            same(now.getCompound("stall").getString("look") + now.getBoolean("look_granted"), "tradescope:endtrue", "saved again");
        } finally {
            StallTests.sweep(scene.level, main);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T unchecked(Object value) {
        return (T) value;
    }

    private static CompoundTag parse(String text) {
        try {
            return net.minecraft.nbt.TagParser.parseTag(text);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- one pack for a server

    private static void pack(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Path packs = SkinImport.packs(), zip = packs.resolveSibling("skin_packs.zip");
        List<String> said = new ArrayList<>();
        try {
            clear(packs, zip);
            same(run(server, 2, said, "tradescope skin pack"), 0, "without a folder");
            check(!Files.exists(zip) && said.getFirst().contains("config/tradescope/skin_packs"), "what it says: " + said);
            write(packs, "my_pack-ocean/data/my_pack/tradescope/stall_skins/ocean.json", "{}");
            write(packs, "my_pack-ocean/pack.mcmeta", "{}");
            write(packs, "my_pack-ocean/assets/my_pack/tradescope/stall_skins/ocean.json", "{\"cloth\": \"minecraft:block/cyan_wool\"}");
            write(packs, "my_pack-tower/assets/my_pack/tradescope/stalls/tower_1.json", "{}");
            write(packs, "my_pack-tower/assets/my_pack/textures/block/stall/tower/wood.png", "one picture");
            write(packs, "my_pack-castle/assets/my_pack/textures/block/stall/castle/wood.png", "another picture with the same name");
            write(packs, "some_mod-baker/assets/tradescope_tests/textures/block/stall/baker/wood.png", "a stall for a profession of a mod");
            write(packs, "some_mod-baker/assets/tradescope_tests/textures/block/theirs.png", "a picture of this mod");
            write(packs, "some_mod-baker/assets/minecraft/textures/block/stone.png", "a picture of the game");
            write(packs, "readme.txt", "no folder");
            said.clear();
            same(run(server, 2, said, "tradescope skin pack"), 4, "folders with something in them: " + said);
            List<String> inside = new ArrayList<>();
            try (ZipFile file = new ZipFile(zip.toFile())) {
                file.stream().forEach(entry -> inside.add(entry.getName()));
                same(new String(file.getInputStream(file.getEntry("assets/my_pack/textures/block/stall/castle/wood.png")).readAllBytes(), StandardCharsets.UTF_8), "another picture with the same name", "two pictures with the same name");
                try (InputStream meta = file.getInputStream(file.getEntry("pack.mcmeta"))) {
                    same(JsonParser.parseString(new String(meta.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("pack").get("pack_format").getAsInt(), net.minecraft.SharedConstants.getCurrentVersion().getPackVersion(net.minecraft.server.packs.PackType.CLIENT_RESOURCES), "made for this version");
                }
            }
            same(inside, List.of("assets/my_pack/textures/block/stall/castle/wood.png", "assets/my_pack/textures/block/stall/tower/wood.png", "assets/my_pack/tradescope/stall_skins/ocean.json", "assets/my_pack/tradescope/stalls/tower_1.json",
                "assets/tradescope_tests/textures/block/stall/baker/wood.png", "pack.mcmeta"), "what is in it, nothing of the game or of a mod");
            String sum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(zip)));
            check(said.stream().anyMatch(line -> line.equals("SHA-1: " + sum)) && said.stream().anyMatch(line -> line.contains("config/tradescope/skin_packs.zip")) && said.stream().anyMatch(line -> line.contains("2 files")), "what it says: " + said);
            // The same files at another time, in another order: the same number
            for (Path path : all(packs)) Files.setLastModifiedTime(path, java.nio.file.attribute.FileTime.fromMillis(1_000_000_000_000L));
            Files.delete(zip);
            said.clear();
            run(server, 2, said, "tradescope skin pack");
            check(said.contains("SHA-1: " + sum), "another number for the same files: " + said);
            write(packs, "my_pack-ocean/assets/my_pack/tradescope/stall_skins/ocean.json", "{\"cloth\": \"minecraft:block/red_wool\"}");
            said.clear();
            run(server, 2, said, "tradescope skin pack");
            check(!said.contains("SHA-1: " + sum), "the same number for other files");
            // Two folders with the same file: neither replaces the other
            byte[] last = Files.readAllBytes(zip);
            write(packs, "copy/assets/my_pack/tradescope/stall_skins/ocean.json", "{}");
            said.clear();
            same(run(server, 2, said, "tradescope skin pack"), 0, "two that do not fit");
            check(said.stream().anyMatch(line -> line.contains("ocean.json (copy, my_pack-ocean)")) && java.util.Arrays.equals(last, Files.readAllBytes(zip)), "it names both and leaves the file: " + said);
            check(run(server, 1, said, "tradescope skin pack") <= 0, "without rights");
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } finally {
            clear(packs, zip);
        }
    }

    private static List<Path> all(Path folder) throws IOException {
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(Files::isRegularFile).toList();
        }
    }

    private static void write(Path packs, String name, String content) throws IOException {
        Files.createDirectories(packs.resolve(name).getParent());
        Files.writeString(packs.resolve(name), content);
    }

    private static void clear(Path packs, Path zip) {
        try {
            Files.deleteIfExists(zip);
            if (!Files.exists(packs)) return;
            try (Stream<Path> files = Files.walk(packs)) {
                for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
