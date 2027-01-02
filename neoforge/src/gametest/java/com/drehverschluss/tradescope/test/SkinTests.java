package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Market.done;
import static com.drehverschluss.tradescope.test.Market.line;
import static com.drehverschluss.tradescope.test.Market.refused;
import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.skin.Skin;
import com.drehverschluss.tradescope.skin.SkinUnlocks;
import com.drehverschluss.tradescope.skin.Skins;
import com.drehverschluss.tradescope.skin.Unlock.Way;
import com.drehverschluss.tradescope.network.stall.StallRequest.Action;
import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallProgress;
import com.drehverschluss.tradescope.stall.StallShop.Row;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Y: how the own stall looks. Everybody gets skins only in the ways their files allow, and a skin never changes anything but the picture. */
final class SkinTests {
    private static final ResourceLocation END = own("end"), NETHER = own("nether"), WITHER = own("wither"), BOTH = test("both"), ANY = test("one_of_them"), COMMAND = test("by_command"), MANY = test("vendor_or_luck"), SECRET = test("secret");

    private SkinTests() {}

    static ResourceLocation own(String name) {
        return ResourceLocation.fromNamespaceAndPath("tradescope", name);
    }

    static ResourceLocation test(String name) {
        return ResourceLocation.fromNamespaceAndPath(TestMod.ID, name);
    }

    static void register() {
        TestList.add("y1_files", SkinTests::files);
        TestList.add("y2_by_advancement", clean(SkinTests::advancements));
        TestList.add("y2_by_killing_the_wither", clean(SkinTests::wither));
        TestList.add("y2_old_advancements_one_line", clean(SkinTests::oldAdvancements));
        TestList.add("y2_message_can_be_turned_off", clean(SkinTests::quiet));
        TestList.add("y8_every_advancement_of_a_mod", clean(SkinTests::every));
        TestList.add("y8_old_world", clean(SkinTests::everyBefore));
        TestList.addWith("create", "y8_every_advancement_of_create", clean(SkinTests::create));
        TestList.add("y3_commands_and_offline", clean(SkinTests::commands));
        TestList.add("y3_saved_with_the_world", clean(SkinTests::saved));
        TestList.add("y4_forged_requests", clean(SkinTests::forged));
        TestList.add("y5_change_with_goods", clean(SkinTests::withGoods));
        TestList.add("y5_villager_in_and_out", clean(scene -> StallStaffTests.with(scene, SkinTests::villager)));
        TestList.add("y6_taken_down_and_placed_by_others", clean(SkinTests::placed));
        TestList.add("y6_missing_look_is_kept", clean(SkinTests::missing));
        TestList.add("y7_light", SkinTests::light);
        TestList.add("y7_fire_stops_nobody", SkinTests::fire);
    }

    /** Players of all tests have the same names, so nobody may remember what they have unlocked. */
    static Consumer<Scene> clean(Consumer<Scene> test) {
        return scene -> {
            forget(scene.level.getServer());
            try {
                test.accept(scene);
            } finally {
                forget(scene.level.getServer());
            }
        };
    }

    static Object unlocks(MinecraftServer server) {
        return Mods.call(SkinUnlocks.class, "of", server);
    }

    static void forget(MinecraftServer server) {
        ((Map<?, ?>) Mods.get(unlocks(server), "players")).clear();
        ((Map<?, ?>) Mods.get(unlocks(server), "helped")).clear();
        Mods.call(com.drehverschluss.tradescope.skin.Helpers.class, "clear");
    }

    static void award(Bot bot, String advancement) {
        var holder = bot.player().server.getAdvancements().get(ResourceLocation.parse(advancement));
        check(holder != null, "there is no advancement " + advancement);
        for (String criterion : bot.player().getAdvancements().getOrStartProgress(holder).getRemainingCriteria()) bot.player().getAdvancements().award(holder, criterion);
    }

    /** The end of the tick, then the client reads what has come. */
    static List<String> told(Bot bot) {
        SkinUnlocks.tick(bot.player().server);
        bot.read();
        List<String> lines = bot.client.chat.stream().filter(line -> line.contains("for your shop:")).toList();
        bot.client.chat.clear();
        check(bot.client.aboveHotbar.isEmpty(), "a text above the hotbar");
        return lines;
    }

    static boolean has(Bot bot, ResourceLocation skin) {
        return SkinUnlocks.has(bot.player().server, bot.player().getUUID(), skin);
    }

    private static void files(Scene scene) {
        List<String> there = Skins.all().stream().map(skin -> skin.id().toString()).toList();
        boolean create = Mods.loaded("create");
        same(there.stream().filter(skin -> !skin.equals("tradescope:create") && !skin.equals("tradescope_tests:create_hidden")).toList(), List.of("tradescope:market", "tradescope:nether", "tradescope:end", "tradescope:wither", "tradescope_tests:both", "tradescope_tests:one_of_them", "tradescope_tests:by_command", "tradescope_tests:vendor_or_luck",
            "tradescope_tests:secret", "tradescope_tests:for_everybody", "tradescope_tests:with_mods", "tradescope_tests:levers", "tradescope_tests:every_shown", "tradescope_tests:every_hidden", "tradescope_tests:every_nothing", "tradescope_tests:counted", "tradescope_tests:no_such_name"), "skins that can be chosen, in their order");
        for (String off : new String[] {"missing_mod", "turned_off"}) check(Skins.get(test(off)) != null && !Skins.isThere(test(off)), off + " is there");
        // Without its mod nobody hears of a skin or a form, but a stall that has it keeps it
        same(Skins.isThere(own("create")), create, "the skin for Create");
        List<String> listed = ((List<?>) Mods.call(Skins.class, "listed")).stream().map(skin -> ((Skin) skin).id().toString()).toList();
        check(listed.contains("tradescope:create") == create && !listed.contains("tradescope_tests:missing_mod") && listed.contains("tradescope_tests:turned_off"), "what an operator can hear of: " + listed);
        var registries = scene.level.registryAccess();
        check(registries.registryOrThrow(StallForm.REGISTRY).containsKey(test("without_mod")), "the form was not read, this proves nothing");
        same(StallForm.known(registries, test("without_mod")), StallData.MARKET, "a form without its mod");
        check(!StallForm.all(registries).contains(test("without_mod")), "it can be given to merchants");
        same(StallForm.known(registries, own("create")), create ? own("create") : StallData.MARKET, "the form for Create");
        for (String wrong : new String[] {"broken", "wrong_way", "wrong_type", "empty_list", "unknown_word", "every_and_more", "hidden_alone", "wrong_count", "wrong_kind"}) check(Skins.get(test(wrong)) == null, wrong + " was read");
        same(Skins.get(test("for_everybody")).name().getString(), "for_everybody", "name of a file without one");
        for (Skin skin : Skins.all()) check(!skin.hint().getString().isEmpty(), "no hint for " + skin.id());
        for (ResourceLocation skin : new ResourceLocation[] {END, NETHER, WITHER, own("create"), test("levers")}) check(!StallForm.all(scene.level.registryAccess()).contains(skin), skin + " can be given to merchants");
        same(StallForm.all(scene.level.registryAccess()).size(), ProfessionTests.forms(), "forms for merchants");
        // Read again like after /reload: the same once more
        Skins.apply(scene.level.getServer());
        same(Skins.all().stream().map(skin -> skin.id().toString()).toList(), there, "after reading again");
    }

    // ---------------------------------------------------------------- unlocking

    private static void advancements(Scene scene) {
        Bot bot = scene.bot(), other = scene.bot();
        check(has(bot, StallData.MARKET) && !has(bot, END), "what everybody has at the beginning");
        same(bot.client.looks.open().contains(StallData.MARKET) && !bot.client.looks.open().contains(END), true, "what the client knows");
        award(bot, "minecraft:story/enter_the_nether");
        same(told(bot), List.of("New skin for your shop: Nether"), "the line in the chat");
        check(has(bot, NETHER) && !has(bot, END) && !has(other, NETHER), "only this one, and only for this player");
        check(bot.client.looks.open().contains(NETHER), "the client does not know it");
        award(bot, "minecraft:end/kill_dragon");
        same(told(bot), List.of("New skin for your shop: End"), "the next line");
        same(SkinUnlocks.way(bot.player().server, bot.player().getUUID(), END), Way.ADVANCEMENT, "the way it remembers");
        // All of them, or one
        award(bot, "tradescope_tests:first");
        same(told(bot), List.of("New skin for your shop: One of them"), "one of two advancements");
        award(bot, "tradescope_tests:second");
        same(told(bot), List.of("New skins for your shop: Both, Vendor or luck"), "two in the same moment");
        check(!has(bot, COMMAND), "only by command");
        // It stays, also if the advancement is taken away, and nothing is said twice
        var holder = bot.player().server.getAdvancements().get(ResourceLocation.parse("minecraft:end/kill_dragon"));
        for (String criterion : bot.player().getAdvancements().getOrStartProgress(holder).getCompletedCriteria()) bot.player().getAdvancements().revoke(holder, criterion);
        same(told(bot), List.of(), "after losing the advancement");
        check(has(bot, END), "it is gone with the advancement");
        // Taken away by an operator it stays away, whatever advancements say
        check(SkinUnlocks.lock(bot.player().server, bot.player().getUUID(), NETHER) && !has(bot, NETHER), "lock");
        same(told(bot), List.of(), "after locking");
        SkinUnlocks.joined(bot.player());
        check(!has(bot, NETHER) && !bot.client.looks.open().contains(NETHER), "the advancement brings it back");
        check(SkinUnlocks.unlock(bot.player().server, bot.player().getUUID(), NETHER, Way.COMMAND) && has(bot, NETHER), "an operator brings it back");
        same(told(bot), List.of(), "said once already");
        same(told(other), List.of(), "somebody else");
    }

    /** What the window of the own stall shows: "2 / 3", null for nothing. */
    static String progress(Bot bot, ResourceLocation skin) {
        SkinUnlocks.showProgress(bot.player());
        bot.read();
        return bot.client.progress.skins().stream().filter(one -> one.skin().equals(skin)).map(one -> one.text().getString()).findFirst().orElse(null);
    }

    private static final ResourceLocation SHOWN = test("every_shown"), HIDDEN = test("every_hidden"), NOTHING = test("every_nothing");

    private static void every(Scene scene) {
        Bot bot = scene.bot(), other = scene.bot();
        same(progress(bot, SHOWN) + ", " + progress(bot, HIDDEN), "0 / 3, 0 / 2", "at first");
        for (ResourceLocation none : new ResourceLocation[] {NOTHING, END, StallData.MARKET, test("one_of_them"), test("by_command")}) check(progress(bot, none) == null, "a number for " + none + ": " + progress(bot, none));
        same(progress(bot, test("both")), "0 / 2", "a skin that names two");
        for (String one : new String[] {"every_tests:one", "every_tests:secret_one", "every_tests:two"}) award(bot, one);
        same(told(bot), List.of(), "one of each is missing");
        same(progress(bot, SHOWN) + ", " + progress(bot, HIDDEN), "2 / 3, 1 / 2", "with two and one of them");
        award(bot, "every_tests:three");
        same(told(bot), List.of("New skin for your shop: Every shown"), "the last one, without the secret ones and without the recipe");
        check(has(bot, SHOWN) && !has(bot, HIDDEN) && !has(bot, NOTHING) && !has(other, SHOWN), "who has what");
        check(progress(bot, SHOWN) == null, "a number for something the player has");
        award(bot, "every_tests:secret_two");
        same(told(bot), List.of("New skin for your shop: Every hidden"), "the last secret one");
        for (String all : new String[] {"minecraft:story/root", "every_tests:recipes/stone"}) award(bot, all);
        same(told(bot), List.of(), "nothing in a list is never enough");
        check(!has(bot, NOTHING), "a mod without advancements gives its skin to everybody");
        // An operator takes it away: the advancements do not bring it back, only the command
        var server = bot.player().server;
        check(SkinUnlocks.lock(server, bot.player().getUUID(), SHOWN), "lock");
        award(bot, "tradescope_tests:first");
        told(bot);
        check(!has(bot, SHOWN), "it is back by itself");
        check(SkinUnlocks.unlock(server, bot.player().getUUID(), SHOWN, Way.COMMAND) && SkinUnlocks.unlock(server, bot.player().getUUID(), NOTHING, Way.COMMAND) && has(bot, SHOWN) && has(bot, NOTHING), "by command");
        // Later there are more of them than when it was unlocked
        var holder = server.getAdvancements().get(ResourceLocation.parse("every_tests:one"));
        for (String criterion : bot.player().getAdvancements().getOrStartProgress(holder).getCompletedCriteria()) bot.player().getAdvancements().revoke(holder, criterion);
        Skins.apply(server);
        SkinUnlocks.applied(server);
        check(has(bot, SHOWN), "a new version of the mod has taken it away");
        // What the window says never is a list, and nothing about the secret ones
        same(Skins.get(SHOWN).hint().getString(), "Complete every advancement of every_tests", "the hint");
        same(Skins.get(HIDDEN).hint().getString(), "Find every hidden advancement of every_tests", "the hint for the secret ones");
    }

    private static void everyBefore(Scene scene) {
        Bot bot = scene.bot();
        for (String one : new String[] {"every_tests:one", "every_tests:two", "every_tests:three"}) award(bot, one);
        told(bot);
        bot.disconnect();
        forget(scene.level.getServer()); // as if the skin was not there before
        Bot again = new Bot(scene.level, bot.player().getScoreboardName(), bot.player().position(), true);
        try {
            same(told(again), List.of("New skin for your shop: Every shown"), "one line when joining");
        } finally {
            again.disconnect();
            bot.join();
        }
    }

    private static void create(Scene scene) {
        Bot bot = scene.bot();
        var all = bot.player().server.getAdvancements().getAllAdvancements().stream().filter(one -> one.id().getNamespace().equals("create")).toList();
        List<String> shown = all.stream().filter(one -> one.value().display().filter(display -> !display.isHidden()).isPresent()).map(one -> one.id().toString()).toList(), secret = all.stream().filter(one -> one.value().display().filter(display -> display.isHidden()).isPresent()).map(one -> one.id().toString()).toList();
        TestMod.LOG.info("[INFO] y8: Create has {} advancements to see, {} secret ones and {} others", shown.size(), secret.size(), all.size() - shown.size() - secret.size());
        check(shown.size() > 50 && secret.size() > 10 && all.size() > 1000, "that are not the advancements of Create");
        same(progress(bot, own("create")) + ", " + progress(bot, test("create_hidden")), "0 / " + shown.size() + ", 0 / " + secret.size(), "at first");
        for (String one : shown.subList(1, shown.size())) award(bot, one);
        told(bot);
        check(!has(bot, own("create")), "one is missing");
        same(progress(bot, own("create")), shown.size() - 1 + " / " + shown.size(), "all but one");
        award(bot, shown.getFirst());
        same(told(bot), List.of("New skin for your shop: Create"), "the last one");
        check(!has(bot, test("create_hidden")), "the secret ones are another skin");
        for (String one : secret.subList(1, secret.size())) award(bot, one);
        told(bot);
        check(!has(bot, test("create_hidden")), "one secret one is missing");
        award(bot, secret.getFirst());
        check(told(bot).size() == 1 && has(bot, test("create_hidden")), "the last secret one");
    }

    private static void wither(Scene scene) {
        Bot bot = scene.bot(), other = scene.bot();
        WitherBoss wither = EntityType.WITHER.create(scene.level);
        wither.moveTo(bot.player().position().add(0, 10, 0));
        scene.level.addFreshEntity(wither);
        try {
            wither.setInvulnerableTicks(0);
            wither.setHealth(1);
            wither.hurt(scene.level.damageSources().playerAttack(bot.player()), 100);
            check(wither.isDeadOrDying(), "it lives");
        } finally {
            wither.discard();
        }
        same(told(bot), List.of("New skin for your shop: Wither"), "the line in the chat");
        check(has(bot, WITHER) && !has(other, WITHER), "who has it");
        var advancement = bot.player().server.getAdvancements().get(own("looks/wither"));
        check(advancement.value().display().isEmpty() && advancement.value().parent().isEmpty(), "the advancement can be seen");
        check(bot.client.chat.stream().noneMatch(line -> line.contains("advancement")), "the game announces it");
    }

    private static void oldAdvancements(Scene scene) {
        Bot bot = scene.bot();
        for (String old : new String[] {"minecraft:story/enter_the_nether", "minecraft:end/kill_dragon", "tradescope:looks/wither"}) award(bot, old);
        told(bot);
        bot.disconnect();
        forget(scene.level.getServer()); // as if Tradescope was not there before
        Bot again = new Bot(scene.level, bot.player().getScoreboardName(), bot.player().position(), true);
        try {
            same(told(again), List.of("New skins for your shop: Nether, End, Wither"), "one line for all");
            again.disconnect();
            again.join();
            same(told(again), List.of(), "the next time");
        } finally {
            again.disconnect();
            bot.join();
        }
    }

    private static void quiet(Scene scene) {
        Bot bot = scene.bot();
        com.drehverschluss.tradescope.config.ServerConfig.SKIN_MESSAGE.set(false);
        try {
            award(bot, "minecraft:end/kill_dragon");
            same(told(bot), List.of(), "turned off");
            check(has(bot, END) && bot.client.looks.open().contains(END), "unlocked all the same");
        } finally {
            com.drehverschluss.tradescope.config.ServerConfig.SKIN_MESSAGE.set(true);
        }
        SkinUnlocks.joined(bot.player());
        same(told(bot), List.of(), "turned on later");
    }

    /** Without a player, like a command block or the console. */
    static int run(MinecraftServer server, int permission, List<String> said, String command) {
        CommandSourceStack source = server.createCommandSourceStack().withPermission(permission).withSource(new CommandSource() {
            @Override
            public void sendSystemMessage(Component text) {
                said.add(text.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        });
        int[] result = {-1};
        server.getCommands().performPrefixedCommand(source.withCallback((success, value) -> result[0] = success ? value : 0), command);
        return result[0];
    }

    private static void commands(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = scene.bot();
        // The server for tests knows no names, a real one remembers everybody who was there
        net.minecraft.server.Services before = (net.minecraft.server.Services) Mods.get(server, "services");
        var names = new net.minecraft.server.players.GameProfileCache((wanted, answer) -> {}, new java.io.File("usercache_test.json"));
        names.add(bot.player().getGameProfile());
        Mods.set(server, MinecraftServer.class, "services", new net.minecraft.server.Services(before.sessionService(), before.servicesKeySet(), before.profileRepository(), names));
        try {
            commands(server, bot);
        } finally {
            Mods.set(server, MinecraftServer.class, "services", before);
        }
    }

    private static void commands(MinecraftServer server, Bot bot) {
        UUID id = bot.player().getUUID();
        String name = bot.player().getScoreboardName();
        List<String> said = new ArrayList<>();
        check(run(server, 1, said, "tradescope skin unlock " + name + " tradescope:end") <= 0 && !has(bot, END), "without the rights of an operator");
        same(run(server, 2, said, "tradescope skin unlock " + name + " tradescope:end"), 1, "unlock");
        same(told(bot), List.of("New skin for your shop: End"), "the player reads it");
        same(run(server, 2, said, "tradescope skin unlock " + name + " end"), 0, "a second time, with the short name");
        same(run(server, 2, said, "tradescope skin lock " + name + " end"), 1, "lock");
        check(!has(bot, END), "still unlocked");
        same(run(server, 2, said, "tradescope skin lock " + name + " end"), 0, "lock again");
        same(run(server, 2, said, "tradescope skin lock " + name + " market"), 0, "the market stall cannot be locked");
        check(has(bot, StallData.MARKET), "the market stall is locked");
        same(run(server, 2, said, "tradescope skin unlock " + name + " tradescope:nonsense"), 0, "a skin that does not exist");
        check(run(server, 2, said, "tradescope skin list") >= 11, "the list");
        // While the player is offline
        bot.disconnect();
        check(server.getPlayerList().getPlayer(id) == null, "still online");
        for (String skin : new String[] {"nether", "tradescope_tests:secret"}) same(run(server, 2, said, "tradescope skin unlock " + name + " " + skin), 1, "offline: " + skin);
        check(SkinUnlocks.has(server, id, NETHER) && SkinUnlocks.has(server, id, SECRET), "offline");
        same(run(server, 2, said, "tradescope skin list " + name), 4, "market, nether, for everybody and the secret one");
        bot.join();
        same(told(bot), List.of("New skins for your shop: Nether, Secret"), "read when joining");
    }

    private static void saved(Scene scene) {
        MinecraftServer server = scene.level.getServer();
        Bot bot = scene.bot();
        UUID id = bot.player().getUUID();
        SkinUnlocks.unlock(server, id, END, Way.COMMAND);
        SkinUnlocks.unlock(server, id, NETHER, Way.ADVANCEMENT);
        SkinUnlocks.unlock(server, id, MANY, Way.VENDOR);
        SkinUnlocks.unlock(server, id, test("not_there_any_more"), Way.LUCK);
        SkinUnlocks.lock(server, id, NETHER);
        told(bot);
        CompoundTag tag = ((SkinUnlocks) unlocks(server)).save(new CompoundTag(), server.registryAccess());
        Object loaded = Mods.call(SkinUnlocks.class, "load", tag, server.registryAccess());
        same(Mods.get(loaded, "players"), Mods.get(unlocks(server), "players"), "after a restart");
        same(((Map<?, ?>) ((Map<?, ?>) Mods.get(loaded, "players")).get(id)).size(), 4, "skins of this player");
        check(((net.minecraft.world.level.saveddata.SavedData) unlocks(server)).isDirty(), "it would not be saved");
    }

    // ---------------------------------------------------------------- choosing

    private static Component choose(Bot bot, ResourceLocation skin) {
        return bot.chooseSkin(bot.containerId(), skin);
    }

    private static void forged(Scene scene) {
        Market market = new Market(scene, 3);
        Bot owner = market.owner, stranger = scene.bot();
        MinecraftServer server = scene.level.getServer();
        try {
            StallData before = market.stall().look().data();
            refused(choose(owner, END), "answer.skin_locked", "a skin that is locked");
            refused(choose(owner, SECRET), "answer.skin_locked", "a secret one");
            refused(choose(owner, test("nonsense")), "answer.skin_gone", "one that does not exist");
            refused(choose(owner, test("turned_off")), "answer.skin_gone", "one that is turned off");
            same(market.stall().look().data(), before, "nothing has changed");
            // Not with somebody else's stall, whatever the client says
            SkinUnlocks.unlock(server, stranger.player().getUUID(), END, Way.COMMAND);
            stranger.openStall(market.stall());
            choose(stranger, END);
            stranger.chooseSkin(owner.containerId(), END);
            same(market.stall().look().data(), before, "a customer");
            stranger.player().setGameMode(GameType.CREATIVE);
            stranger.stall(Action.KEEP, 0, -1, 0);
            choose(stranger, END);
            same(market.stall().look().data(), before, "somebody in creative mode without rights");
            // An operator without creative mode is nobody special for a skin
            StallTests.op(owner);
            refused(choose(owner, END), "answer.skin_locked", "an operator in survival mode");
            owner.player().setGameMode(GameType.CREATIVE);
            done(choose(owner, END), "an operator in creative mode");
            same(market.stall().look().data().visible().form(), END, "what it shows");
            market.stall().checkSkin();
            same(market.stall().look().data().visible().form(), END, "it stays");
            owner.player().setGameMode(GameType.SURVIVAL);
            StallTests.deop(owner);
            // Not without the window
            int window = owner.containerId();
            owner.close();
            owner.chooseSkin(window, StallData.MARKET);
            same(market.stall().look().data().visible().form(), END, "with a closed window");
        } finally {
            StallTests.deop(owner);
            market.end();
        }
    }

    private static void withGoods(Scene scene) {
        Market market = new Market(scene, 5);
        Bot owner = market.owner, customer = scene.bot();
        MinecraftServer server = scene.level.getServer();
        try {
            for (ResourceLocation skin : new ResourceLocation[] {END, NETHER, WITHER}) SkinUnlocks.unlock(server, owner.player().getUUID(), skin, Way.ADVANCEMENT);
            market.sell(new ItemStack(Items.BREAD, 20), 2, new ItemStack(Items.EMERALD));
            market.buy(new ItemStack(Items.STICK, 4), List.of(new ItemStack(Items.IRON_INGOT)), new ItemStack(Items.IRON_INGOT, 9));
            customer.set(9, new ItemStack(Items.EMERALD, 30));
            StallProgress reached = market.stall().progress();
            List<Row> rows = List.copyOf(market.shop().rows());
            StallEntity stall = market.stall();
            for (ResourceLocation skin : new ResourceLocation[] {END, NETHER, WITHER, StallData.MARKET, END}) {
                market.step("another skin: " + skin, () -> done(choose(owner, skin), "choosing " + skin));
                check(market.stall() == stall && market.shop().rows().equals(rows), skin + ": the goods are others");
                same(stall.progress(), reached, skin + ": level and experience");
                same(stall.look().data().tier(), 5, skin + ": the level it shows");
                same(stall.look().data().visible().form(), skin, skin + ": what it shows");
                same(stall.look().data().form(), StallData.MARKET, skin + ": it is still a market stall");
                StallTests.standing(scene.level, market.main, "" + skin);
            }
            customer.openStall(stall);
            same(customer.client.goods.skin(), Optional.of(END), "what the customer gets to know");
            same(market.trade(customer, line(market.row(0), 1)), TradeReason.OK, "buying");
            owner.close();
            owner.openStall(stall);
            SkinUnlocks.lock(server, owner.player().getUUID(), END);
            same(stall.look().data().skin(), Optional.empty(), "taken away: it is a market stall again");
            customer.player().containerMenu.broadcastChanges();
            customer.read();
            same(customer.client.goods.skin(), Optional.empty(), "the customer sees it");
        } finally {
            market.end();
        }
    }

    private static void villager(StallStaffTests.Stand stand) {
        SkinUnlocks.unlock(stand.level.getServer(), stand.owner.player().getUUID(), END, Way.ADVANCEMENT);
        stand.openPage(stand.owner);
        done(choose(stand.owner, END), "choosing");
        same(stand.stall().look().data().visible().form(), END, "empty stall");
        for (VillagerProfession profession : new VillagerProfession[] {VillagerProfession.MASON, VillagerProfession.LIBRARIAN}) {
            Villager villager = stand.villager(profession, 2);
            stand.takesIn(villager);
            same(stand.stall().look().data().visible().form(), own(profession.name()), "with a merchant");
            check(!stand.stall().look().data().showsSkin(), "it shows the skin with a merchant");
            stand.openPage(stand.owner);
            refused(choose(stand.owner, StallData.MARKET), "answer.skin_only_own", "another skin while a merchant is there");
            StallStaffTests.restart(stand);
            stand.dismisses().discard();
            same(stand.stall().look().data().visible().form(), END, "the skin is back");
        }
        stand.openPage(stand.owner);
        done(stand.owner.stall(Action.SELL_MYSELF, 0, -1, 0), "selling");
        same(stand.stall().look().data().visible().form(), END, "selling with it");
    }

    private static void placed(Scene scene) {
        Bot owner = scene.bot(), other = scene.bot(), operator = scene.bot();
        MinecraftServer server = scene.level.getServer();
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        StallTests.op(operator);
        try {
            SkinUnlocks.unlock(server, owner.player().getUUID(), NETHER, Way.ADVANCEMENT);
            StallTests.place(owner, main, Stalls.toItem(StallData.NEW.withTier(4).withSkin(Optional.of(NETHER))));
            StallEntity stall = (StallEntity) scene.level.getBlockEntity(main);
            same(stall.look().data().visible().form(), NETHER, "placed by its owner");
            owner.player().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            check(Stalls.takeDown(owner.player(), stall) == null, "taking down");
            ItemStack item = owner.player().getInventory().items.stream().filter(stack -> stack.is(Stalls.item)).findFirst().orElseThrow();
            same(item.get(StallData.COMPONENT).skin(), Optional.of(NETHER), "the skin in the item");
            StallTests.place(other, main, item.copy());
            stall = (StallEntity) scene.level.getBlockEntity(main);
            same(stall.look().data().visible().form(), StallData.MARKET, "placed by somebody who does not have it");
            same(stall.look().data().tier(), 4, "its level");
            StallTests.sweep(scene.level, main);
            StallTests.floor(scene.level, scene.origin);
            operator.player().setGameMode(GameType.CREATIVE);
            StallTests.place(operator, main, item.copy());
            stall = (StallEntity) scene.level.getBlockEntity(main);
            same(stall.look().data().visible().form(), NETHER, "placed by an operator in creative mode");
            CompoundTag tag = CopyTests.saved(stall);
            StallEntity again = CopyTests.loaded(stall, tag);
            check(again.look().data().equals(stall.look().data()) && (boolean) Mods.get(again, "skinGranted"), "saved and loaded");
            stall.checkSkin();
            same(stall.look().data().visible().form(), NETHER, "it stays there");
            // A stall of 6g has no skin at all
            tag.getCompound("stall").remove("look");
            tag.remove("look_granted");
            same(CopyTests.loaded(stall, tag).look().data().skin(), Optional.empty(), "an old stall");
        } finally {
            StallTests.deop(operator);
            StallTests.sweep(scene.level, main);
        }
    }

    private static void missing(Scene scene) {
        Bot owner = scene.bot();
        MinecraftServer server = scene.level.getServer();
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        try {
            SkinUnlocks.unlock(server, owner.player().getUUID(), END, Way.ADVANCEMENT);
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withTier(5).withOwner(owner.player().getGameProfile()).withKeeper(StallData.Keeper.OWNER).withSkin(Optional.of(END)));
            int[] with = lights(scene, main);
            Skins.receive(Skins.all().stream().filter(skin -> !skin.id().equals(END)).toList()); // its pack is gone
            same(stall.look().data().visible().form(), StallData.MARKET, "what it shows without the files");
            stall.checkSkin();
            same(stall.look().data().skin(), Optional.of(END), "the name it keeps");
            Mods.set(stall, StallEntity.class, "skins", -1);
            Mods.call(stall, "refreshSkin");
            check(!java.util.Arrays.equals(lights(scene, main), with), "the light is still the one of the skin");
            check(SkinUnlocks.has(server, owner.player().getUUID(), END), "it is not unlocked any more");
            Skins.apply(server);
            same(stall.look().data().visible().form(), END, "it is back");
            Mods.call(stall, "refreshSkin");
            check(java.util.Arrays.equals(lights(scene, main), with), "the light is not back");
        } finally {
            Skins.apply(server);
            StallTests.sweep(scene.level, main);
        }
    }

    // ---------------------------------------------------------------- light and fire

    private static int[] lights(Scene scene, BlockPos main) {
        int[] light = new int[StallSpace.PARTS];
        for (int part = 0; part < light.length; part++) light[part] = scene.level.getBlockState(main.offset(StallSpace.offset(Direction.NORTH, part))).getValue(StallBlock.LIGHT);
        return light;
    }

    /** As bright as the blocks of the game, the brightest thing counts, and everything goes out with the button. */
    private static void light(Scene scene) {
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        try {
            Map<ResourceLocation, List<Integer>> levels = Map.of(NETHER, List.of(3, 11, 15), END, List.of(12, 14), WITHER, List.of(10, 15));
            for (ResourceLocation skin : levels.keySet()) for (int tier = 1; tier <= StallData.TIERS; tier++) {
                StallData data = StallData.NEW.withTier(tier).withSkin(Optional.of(skin));
                StallForm.Tier size = StallForm.tier(scene.level.registryAccess(), data);
                check(!size.lights().isEmpty(), skin + " " + tier + " has no light of its own");
                for (StallForm.Light one : size.lights()) check(levels.get(skin).contains(one.level()), skin + " " + tier + ": " + one);
                StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, data);
                int[] light = lights(scene, main);
                for (StallForm.Light one : size.lights()) check(light[one.part()] >= one.level(), skin + " " + tier + ": too dark at " + one + ", " + light[one.part()]);
                stall.setData(data.withLight(StallData.Light.OFF));
                same(java.util.Arrays.stream(lights(scene, main)).sum(), 0, skin + " " + tier + ": light that is turned off");
                StallTests.sweep(scene.level, main);
                StallTests.floor(scene.level, scene.origin);
            }
            check(StallForm.tier(scene.level.registryAccess(), StallData.NEW.withTier(5)).lights().isEmpty(), "the market stall glows");
            soulLanterns(scene, main);
        } finally {
            StallTests.sweep(scene.level, main);
        }
    }

    /** They go on and off like candles, all other lanterns always burn. */
    private static void soulLanterns(Scene scene, BlockPos main) {
        Level nether = scene.level.getServer().getLevel(Level.NETHER);
        int souls = 0, lanterns = 0;
        for (ResourceLocation skin : List.of(StallData.MARKET, NETHER, END, WITHER)) for (int tier = 1; tier <= StallData.TIERS; tier++) {
            StallData data = StallData.NEW.withTier(tier).withSkin(Optional.of(skin));
            StallForm.Tier size = StallForm.tier(scene.level.registryAccess(), data);
            StallEntity.Look day = new StallEntity.Look(data, false), night = new StallEntity.Look(data, true);
            StallEntity.Look on = new StallEntity.Look(data.withLight(StallData.Light.ON), false), off = new StallEntity.Look(data.withLight(StallData.Light.OFF), true);
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, data);
            int[] now = lights(scene, main), dark = (int[]) Mods.call(StallEntity.class, "light", nether, data);
            for (StallForm.Lamp lamp : size.lamps()) {
                boolean soul = lamp.block().is(Blocks.SOUL_LANTERN), lantern = lamp.block().is(Blocks.LANTERN);
                String what = skin + " " + tier + ", " + lamp.block();
                if (soul) souls++;
                if (lantern) lanterns++;
                same(day.burns(lamp), lantern, what + " by day");
                check(night.burns(lamp) && on.burns(lamp), what + " does not burn at night or when it is turned on");
                check(!off.burns(lamp), what + " burns although the light is off");
                check(dark[lamp.part()] >= lamp.shown(true).getLightEmission(), what + " is dark in the Nether");
                if (soul && !stall.look().candles() && size.lights().stream().noneMatch(one -> one.part() == lamp.part()) && size.lamps().stream().noneMatch(one -> one.part() == lamp.part() && !one.switches()))
                    same(now[lamp.part()], 0, what + ": light by day");
            }
            StallTests.sweep(scene.level, main);
            StallTests.floor(scene.level, scene.origin);
        }
        check(souls == 8 && lanterns >= 8, souls + " soul lanterns and " + lanterns + " others");
    }

    /** It is only a picture: somebody walks through it, clicks through it, and nothing burns. */
    private static void fire(Scene scene) {
        for (ResourceLocation skin : new ResourceLocation[] {NETHER, WITHER}) for (int tier = 1; tier <= StallData.TIERS; tier++) {
            StallData data = StallData.NEW.withTier(tier).withSkin(Optional.of(skin));
            StallForm.Tier size = StallForm.tier(scene.level.registryAccess(), data);
            int fires = 0;
            for (StallForm.Spark spark : size.sparks()) {
                if (spark.kind() != StallForm.Spark.Kind.FLAME && spark.kind() != StallForm.Spark.Kind.SOUL_FLAME) continue;
                fires++;
                var point = StallSpace.toWorld(Direction.NORTH, spark.at().x, spark.at().y, spark.at().z);
                var part = StallSpace.offset(Direction.NORTH, StallSpace.partAt(spark.at().x, spark.at().y, spark.at().z));
                var inside = point.subtract(part.getX(), part.getY(), part.getZ());
                for (boolean aim : new boolean[] {true, false}) check(size.shape(data, Direction.NORTH, StallSpace.partAt(spark.at().x, spark.at().y, spark.at().z), aim).toAabbs().stream().noneMatch(box -> box.deflate(0.01).contains(inside)), skin + " " + tier + ": something is in the fire at " + spark.at());
            }
            check(fires > 0, skin + " " + tier + " has no fire");
        }
        check(!Stalls.block.defaultBlockState().is(net.minecraft.tags.BlockTags.FIRE), "it is a fire for the game");
    }
}
