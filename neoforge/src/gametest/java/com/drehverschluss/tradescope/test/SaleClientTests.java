package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.ClientTests.step;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientFound;
import com.drehverschluss.tradescope.client.ClientSales;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.client.style.StyleColor;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.config.ServerConfig.Extra;
import com.drehverschluss.tradescope.limit.PriceRules;
import com.drehverschluss.tradescope.limit.TradeDay;
import com.drehverschluss.tradescope.limit.Village;
import com.drehverschluss.tradescope.limit.Villages;
import com.drehverschluss.tradescope.sale.SaleState;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.value.Resale;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Sales in the real client: golden signs and the days of a regular customer in the window, and the sign above the merchant in the world. */
final class SaleClientTests {
    private static final int CAKE = 0, BREAD = 1, CLOCK = 2, G = -60;
    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118}, BOUGHT = () -> new int[] {125, 79};
    private static Script s;
    private static Mob merchant; // on the server

    private SaleClientTests() {}

    // ---------------------------------------------------------------- helpers

    /** Everything as in the preset, but a sale every day. The village is there since yesterday. */
    private static void on(ServerPlayer player, boolean sale, boolean demand) {
        FoundTests.on(player.server, "{'values': {'minecraft:netherite_sword': 4, 'minecraft:mace': 4}, " + FoundTests.RARE + "}");
        SaleTests.off();
        ServerConfig.SALE_CHANCE.set(sale ? 100.0 : 0.0);
        ServerConfig.SALE_GOODS.set(1);
        ServerConfig.DEMAND_CHANCE.set(demand ? 100.0 : 0.0);
        PriceRules.update();
        ServerLevel level = player.server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, player.server);
        level.setDayTime(24_000L * 30 + 6000);
        TradeDay day = TradeDay.of(player.server);
        Mods.set(day, TradeDay.class, "awake", 6000.0);
        day.resetAll();
        @SuppressWarnings("unchecked") Map<Integer, Village> villages = (Map<Integer, Village>) Mods.get(Villages.of(player.server), "all");
        villages.clear();
        villages.put(1, new Village(1, level.dimension(), player.blockPosition(), 0));
        Mods.set(Villages.of(player.server), Villages.class, "last", 1);
        LimitTests.boughtBy(player).load(new CompoundTag());
        TradeDay.tick(player.server);
        Resale.tick(player.server);
        Sales.tick(player.server);
    }

    private static void off(ServerPlayer player) {
        LimitTests.off(null);
        FoundTests.off();
        player.server.overworld().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
    }

    private static MerchantOffer costs(int emeralds, Item item, int count) {
        return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), Optional.empty(), new ItemStack(item, count), 0, 12, 2, 0.05F);
    }

    /** Only the cake can be on sale. */
    private static MerchantOffers goods() {
        return Deals.of(costs(3, Items.CAKE, 1), costs(1, Items.BREAD, 6), costs(1, Items.CLOCK, 1), Deals.offer(Items.WHEAT, 20, new ItemStack(Items.EMERALD)));
    }

    private static void things(ServerPlayer player) {
        player.getInventory().clearContent();
        player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 40));
        player.getInventory().setItem(10, new ItemStack(Items.WHEAT, 64));
        ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
        sword.set(DataComponents.REPAIR_COST, 4);
        player.getInventory().setItem(11, sword);
        ItemStack mace = new ItemStack(Items.MACE);
        mace.set(DataComponents.REPAIR_COST, 3);
        player.getInventory().setItem(12, mace);
        player.getInventory().setItem(13, new ItemStack(Items.NETHERITE_SWORD));
        for (int slot = 0; slot < 3; slot++) player.getInventory().setItem(slot, new ItemStack(List.of(Items.STONE_PICKAXE, Items.TORCH, Items.APPLE).get(slot)));
    }

    private static Mob meet(ServerPlayer player, EntityType<? extends Mob> type, VillagerProfession job, int level, MerchantOffers offers) {
        player.serverLevel().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(20)).forEach(Mob::discard);
        Mob mob = type.create(player.serverLevel());
        if (mob instanceof Villager villager) {
            villager.setVillagerData(villager.getVillagerData().setProfession(job).setLevel(level));
            villager.setVillagerXp(level == 4 ? 180 : 0);
        }
        mob.setNoAi(true);
        mob.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(mob);
        // Only now: some mods give a wandering trader more goods when it comes into the world.
        ((net.minecraft.world.item.trading.Merchant) mob).getOffers().clear();
        ((net.minecraft.world.item.trading.Merchant) mob).getOffers().addAll(offers);
        return merchant = mob;
    }

    private static void close() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static void talk() {
        onServer("open", player -> player.interactOn(merchant, InteractionHand.MAIN_HAND));
        waitFor("window", ClientTests::ready);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(3);
    }

    private static void farmer(int level, boolean sale, Consumer<ServerPlayer> more) {
        close();
        onServer("a farmer", player -> { on(player, sale, false); things(player); more.accept(player); meet(player, EntityType.VILLAGER, VillagerProfession.FARMER, level, goods()); });
        talk();
    }

    /** So many days as a regular customer, at the farmers of this village. */
    private static Consumer<ServerPlayer> regular(int days, boolean yesterday) {
        return player -> {
            var bought = LimitTests.boughtBy(player);
            int today = TradeDay.of(player.server).number();
            if (days > 0) Mods.call(Mods.call(bought, "regularFrom", "1/minecraft:farmer", today), "set", days, today - (yesterday ? 2 : 0));
        };
    }

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    @SuppressWarnings("unchecked")
    private static String offerHint(int offer) {
        return PriceTagClientTests.tag(offer, (com.drehverschluss.tradescope.client.TradeTable.Attempt) Mods.get(MC.screen, "hoverAttempt"), (java.util.Set<com.drehverschluss.tradescope.trade.PriceReason>) Mods.call(MC.screen, "priceReasons"));
    }

    private static Object header() {
        return Mods.call(MC.screen, "header");
    }

    private static int[] dots() {
        return new int[] {(int) Mods.call(header(), "days") + (int) Mods.call(header(), "width") / 2, 11};
    }

    private static Object row(int offer) {
        return Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.OfferRow"), "of", table(), offer);
    }

    /** The text of a row and not its item. */
    private static Supplier<int[]> text(int offer) {
        return () -> new int[] {55, offer(offer)[1]};
    }

    // ---------------------------------------------------------------- the window

    static void window(Script script) {
        s = script;
        sale();
        days();
        demand();
        visitor();
        names();
        pictures();
        close();
        onServer("off", SaleClientTests::off);
    }

    private static void sale() {
        farmer(4, true, player -> {});
        at(text(CAKE));
        s.act("on sale", () -> {
            s.check("the sign is golden", (boolean) Mods.call(row(CAKE), "sale") && !(boolean) Mods.call(row(BREAD), "sale"));
            s.same("what it says", Mods.call(row(CAKE), "percent"), -33);
            s.same("the hint", offerHint(CAKE), "Cake | [cake] 1 for 2 emerald ~3 emerald~ (sale -33%) | Sale: 33% less | Until sunrise | Left today: 48 of 48 | Click: 1× · Shift: max");
            s.check("no sign at the settlement yet", !table().hasSale());
        });
        clickAt(() -> offer(CAKE), 0);
        s.act("on the table", () -> {
            s.check("golden behind Buying", table().hasSale());
            s.same("the settlement", table().plan().bought() + " instead of " + table().usual().bought(), "2 instead of 3");
            s.same("its hint", Mods.call(MC.screen, "tagAt", BOUGHT.get()[0], BOUGHT.get()[1]).toString(), "Buying | 2 minecraft:emerald ~3 minecraft:emerald~ (sale -33%) | Includes goods on sale");
        });
        clickAt(TRADE, 0);
        waitFor("answer", ClientTests::ready);
        agree("bought on sale");
        s.act("paid", () -> s.same("38 emeralds left", MC.player.getInventory().countItem(Items.EMERALD), 38));
        step(10);
        s.act("selling", () -> s.check("never golden when selling", !table().hasSale()));
        // A new day with the cake on the table: another price, and the table is empty.
        clickAt(() -> offer(CAKE), 0);
        onServer("no sale from now on", player -> { ServerConfig.SALE_CHANCE.set(0.0); Sales.changed(); });
        waitFor("the window knows it", () -> table().info(CAKE).sale().isEmpty());
        s.act("over", () -> { s.same("the usual price", table().offers().get(CAKE).getCostA().getCount(), 3); s.check("nothing is on the table", table().isEmpty()); s.check("and the window says why", Mods.get(MC.screen, "refusal") != null); });
    }

    /** The hint of goods on sale as a price tag, for the sheet of pictures. */
    static void tag(Script script, String style) {
        s = script;
        PriceTagClientTests.use(script);
        boolean coins = !style.equals("vanilla");
        ClientTests.style(style);
        farmer(4, true, player -> {
            if (coins) CoinTests.on(player.server);
            ServerConfig.SALE_GOODS.set(100); // with coins a price of one emerald can be lower as well, so any of them could be drawn
            Resale.tick(player.server);
            Sales.tick(player.server);
        });
        s.act("on sale", () -> {
            String hint = PriceTagClientTests.tag(CAKE);
            s.check(hint, hint.matches("Cake \\| \\[cake\\] 1 for " + (coins ? "\\d silver_coin( \\d bronze_coin)? ~3 silver_coin~" : "2 emerald ~3 emerald~") + " \\(sale -\\d+%\\) \\| Sale: \\d+% less \\| Until sunrise \\| Left today: .*"));
        });
        for (String language : new String[] {"en_us", "de_de"}) {
            PriceTagClientTests.language(language);
            PriceTagClientTests.show("tag_" + style + "_" + language.substring(0, 2) + "_17_sale", text(CAKE));
        }
        PriceTagClientTests.language("");
        close();
        onServer("off", player -> { CoinTests.off(player.server); off(player); });
        ClientTests.style("vanilla");
    }

    private static void days() {
        Object[][] cases = {
            {0, false, 0, "COUNTING", "Regular customer: 0 of 5 days | Trade on 5 more days to get your own sale here."},
            {3, true, 3, "COUNTING", "Regular customer: 3 of 5 days | Trade on 2 more days to get your own sale here."},
            {4, false, 4, "COUNTING", "Regular customer: 4 of 5 days | Trade on 1 more day to get your own sale here. | Today already counts."},
            {5, false, 5, "TOMORROW", "Regular customer: 5 of 5 days | You get your own sale here tomorrow."},
            {5, true, 5, "SALE", "Regular customer: 5 of 5 days | You have your own sale here today."}};
        for (Object[] one : cases) for (int level : new int[] {4, 5}) {
            farmer(level, false, regular((int) one[0], (boolean) one[1]));
            at(SaleClientTests::dots);
            s.act("dots", () -> {
                SaleState.Regular regular = table().sales().regular().orElseThrow();
                s.same("days at level " + level, regular.days() + " " + regular.phase(), one[2] + " " + one[3]);
                s.same("the hint", FundsClientTests.hint(SaleClientTests::dots), one[4]);
                s.check("five dots behind the bar", (boolean) Mods.call(header(), "dots") && (int) Mods.call(header(), "days") == 211);
            });
        }
        s.act("the own sale", () -> {
            s.check("on the cake", table().info(CAKE).sale().orElseThrow().regular());
        });
        at(text(CAKE));
        s.act("hint", () -> s.check("whose it is: " + offerHint(CAKE), offerHint(CAKE).startsWith("Cake | [cake] 1 for 2 emerald ~3 emerald~ (sale -33%) | Your own sale: 33% less | Until sunrise")));
        farmer(1, false, regular(5, true));
        at(SaleClientTests::dots);
        s.act("a novice", () -> s.check("it waits: " + FundsClientTests.hint(SaleClientTests::dots), FundsClientTests.hint(SaleClientTests::dots).contains("Your own sale is waiting at another trader")));
        // The first trade of a day, right in the window.
        farmer(4, false, regular(2, true));
        clickAt(() -> offer(BREAD), 0);
        clickAt(TRADE, 0);
        waitFor("one more", () -> table().sales().regular().orElseThrow().days() == 3);
        s.act("counted", () -> s.check("today counts", table().sales().regular().orElseThrow().today()));
    }

    private static void smith(Consumer<ServerPlayer> more) {
        close();
        onServer("a smith", player -> { on(player, false, true); things(player); more.accept(player); meet(player, EntityType.VILLAGER, VillagerProfession.WEAPONSMITH, 5, goods()); swords(player); });
        talk();
    }

    /** Another secret until swords are what it looks for. */
    private static void swords(ServerPlayer player) {
        var events = com.drehverschluss.tradescope.sale.SaleEvents.of(player.server);
        for (long secret = 0; secret < 200 && (Sales.demand((Villager) merchant) == null || !Sales.demand((Villager) merchant).kind().getPath().equals("demand/swords")); secret++) Mods.set(events, events.getClass(), "secret", secret);
    }

    private static void demand() {
        smith(player -> {});
        waitFor("what is in demand", () -> table().foundWanted() != null);
        at(() -> offer(TradeTable.FOUND));
        s.act("in demand", () -> {
            s.same("swords", table().foundWanted().kind().toString() + " " + table().foundWanted().percent(), "tradescope:demand/swords 50");
            @SuppressWarnings("unchecked") List<Component> lines = (List<Component>) Mods.call(Mods.type("com.drehverschluss.tradescope.client.screen.Hints"), "wantedToday", table().foundWanted());
            s.same("the hint", String.join(" | ", lines.stream().map(Component::getString).toList()), "In demand today: Swords | 50% more for rarity | Until sunrise");
            var known = ClientFound.of(((TradeScreen) MC.screen).getMenu());
            s.same("golden values", known.worths().stream().map(worth -> worth.slot() + " " + worth.thousandths() + " " + worth.more()).toList(), List.of("11 19000 true", "12 9000 false", "13 " + known.worths().getLast().thousandths() + " false"));
        });
        step(11);
        clickAt(TRADE, 0);
        s.pause(2);
        waitFor("asked or done", () -> ready());
        s.step("sure", () -> {}, () -> (int) Mods.get(MC.screen, "askedTicks") > 8);
        s.act("again if it asks", () -> { if ((boolean) Mods.call(MC.screen, "isAsked")) { move(229, 80); click(0); } });
        waitFor("sold", () -> MC.player.getInventory().countItem(Items.EMERALD) == 59);
        agree("sold for 19");
    }

    private static int onSale() {
        for (int offer = 0; offer < table().offers().size(); offer++) if (table().info(offer).sale().isPresent()) return offer;
        return -1;
    }

    private static void visitor() {
        close();
        onServer("a wandering trader", player -> { on(player, true, false); things(player); meet(player, EntityType.WANDERING_TRADER, null, 0, goods()); });
        talk();
        // Some mods put more goods in front of these when the window opens, then any of them can be the one on sale.
        waitFor("the sale is there", () -> onSale() >= 0);
        at(() -> text(onSale()).get());
        s.act("a trader that leaves again", () -> {
            String hint = offerHint(onSale());
            s.check("until it goes: " + hint, hint.matches(".* \\(sale -\\d+%\\) \\| Sale: \\d+% less \\| As long as this trader is here.*") && (table().offers().size() > goods().size() || hint.startsWith("Cake | [cake] 1 for 2 emerald ~3 emerald~ (sale -33%) | Sale: 33% less |")));
            s.check("no dots", (int) Mods.call(header(), "width") == 0);
        });
    }

    /** Every profession on every level, in both languages, with no, one, two and three buttons: nothing lies on anything else, and no name is cut that was not before. */
    private static void names() {
        farmer(4, false, regular(3, true));
        Language[] before = new Language[1];
        Object[] title = new Object[1];
        s.act("remember", () -> { before[0] = Language.getInstance(); title[0] = MC.screen.getTitle(); });
        for (String language : List.of("en_us", "de_de")) s.act("names " + language, () -> {
            Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false));
            @SuppressWarnings("unchecked") List<Object> places = (List<Object>) Mods.get(MC.screen, "places");
            List<Object> usual = List.copyOf(places);
            Object[] buttons = Mods.type("com.drehverschluss.tradescope.client.screen.TradeScreen$HeaderButton").getEnumConstants();
            int looked = 0, small = 0, cut = 0, shorter = 0;
            for (VillagerProfession profession : Traders.professions()) for (int level = 1; level <= 5; level++) for (int count = 0; count <= buttons.length; count++) {
                ResourceLocation id = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
                Mods.set(MC.screen, Screen.class, "title", Component.translatable("entity.minecraft.villager." + (id.getNamespace().equals("minecraft") ? "" : id.getNamespace() + ".") + id.getPath()));
                ((TradeScreen) MC.screen).getMenu().setMerchantLevel(level);
                places.clear();
                for (int i = 0; i < count; i++) places.add(buttons[i]);
                Object header = header();
                int days = (int) Mods.call(header, "days"), width = (int) Mods.call(header, "width"), bar = (int) Mods.call(header, "experience"), end = 272 - count * 17, name = MC.font.width((Component) Mods.call(MC.screen, "name"));
                boolean dots = (boolean) Mods.call(header, "dots");
                String what = language + " " + id + " " + level + " with " + count + " buttons";
                if (days + width > end) s.check(what + ": the days end at " + (days + width) + ", there is room until " + end, false);
                int length = (int) Mods.call(header, "bar");
                if (level < 5 && length < 102) shorter = Math.max(shorter, 102 - length);
                if (level < 5 && (bar < 104 || bar + length > days - 2)) s.check(what + ": the bar " + bar + " and the days " + days, false);
                // Without the days the bar could have stood this far to the right.
                int most = level < 5 ? Math.max(104, Math.min(152, end - 1 - 102)) - 4 - 8 : Math.min(254, end - 1) - 8, now = level < 5 ? bar - 4 - 8 : days - 4 - 8;
                if (name > now && name <= most) { cut++; TestMod.LOG.info("[INFO] {}: the name needs {} and has {}, without the days {}", what, name, now, most); }
                looked++;
                if (!dots) small++;
            }
            places.clear();
            places.addAll(usual);
            Mods.set(MC.screen, Screen.class, "title", title[0]);
            ((TradeScreen) MC.screen).getMenu().setMerchantLevel(4);
            s.same(language + ": names that are cut because of the days, of " + looked + ", " + small + " of them with small digits, the bar up to " + shorter + " shorter", cut, 0);
            for (StyleColor color : new StyleColor[] {StyleColor.BADGE_SALE, StyleColor.BADGE_SALE_TEXT, StyleColor.REGULAR, StyleColor.REGULAR_OPEN}) s.check("a color for " + color, Styles.active().color(color) >>> 24 == 255);
        });
        s.act("usual language", () -> Language.inject(before[0]));
    }

    private static void pictures() {
        Language[] before = new Language[1];
        boolean[] hotbar = new boolean[1];
        s.act("small", () -> { before[0] = Language.getInstance(); hotbar[0] = ClientConfig.HOTBAR_SHOWN.get(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        for (String style : List.of("vanilla", "ashen", "hudscope")) for (String language : List.of("de_de", "en_us")) {
            String name = style + "_" + language;
            style(style);
            s.act("language", () -> { ClientConfig.HOTBAR_SHOWN.set(language.equals("de_de")); Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)); });
            farmer(4, true, regular(3, true));
            clickAt(() -> offer(CAKE), 0);
            at(text(CAKE));
            shot("sale_" + name);
            at(BOUGHT);
            shot("sale_sum_" + name);
            at(SaleClientTests::dots);
            shot("sale_dots3_" + name);
            farmer(5, false, regular(0, false));
            at(SaleClientTests::dots);
            shot("sale_dots0_" + name);
            farmer(4, false, regular(5, false));
            at(SaleClientTests::dots);
            shot("sale_dots5_" + name);
            farmer(5, false, regular(5, true));
            at(text(CAKE));
            shot("sale_own_" + name);
            farmer(1, false, regular(5, true));
            at(SaleClientTests::dots);
            shot("sale_elsewhere_" + name);
            close();
            onServer("a hero", player -> {
                on(player, true, false);
                things(player);
                player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 200, 2));
                meet(player, EntityType.VILLAGER, VillagerProfession.FARMER, 4, Deals.of(costs(20, Items.CAKE, 1), costs(1, Items.BREAD, 6), Deals.offer(Items.WHEAT, 20, new ItemStack(Items.EMERALD))));
            });
            talk();
            at(text(0));
            shot("sale_hero_" + name);
            onServer("no hero", player -> player.removeAllEffects());
            smith(player -> {});
            waitFor("what is in demand", () -> table().foundWanted() != null);
            clickAt(() -> new int[] {55, offer(TradeTable.FOUND)[1]}, 0);
            shot("sale_demand_" + name);
            at(AWAY);
            shot("sale_demand_values_" + name);
        }
        // The one with the most buttons and a long name.
        style("vanilla");
        s.act("German", () -> { ClientConfig.HOTBAR_SHOWN.set(true); Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", "de_de"), false)); });
        close();
        onServer("creative", player -> {
            on(player, true, false);
            things(player);
            player.setGameMode(GameType.CREATIVE);
            LimitTests.boughtBy(player).regularFrom("1/minecraft:cartographer", TradeDay.of(player.server).number());
            meet(player, EntityType.VILLAGER, VillagerProfession.CARTOGRAPHER, 4, goods());
        });
        talk();
        at(AWAY);
        shot("sale_long_name");
        onServer("survival", player -> player.setGameMode(GameType.SURVIVAL));
        s.act("usual language", () -> { ClientConfig.HOTBAR_SHOWN.set(hotbar[0]); Language.inject(before[0]); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        s.pause(20);
    }

    // ---------------------------------------------------------------- the sign in the world

    /** Pixels of exactly this gold, in the middle of the picture. */
    private static int gold() {
        int found = 0;
        try (NativeImage picture = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            int width = picture.getWidth(), height = picture.getHeight();
            for (int x = width / 4; x < width * 3 / 4; x++) for (int y = height / 10; y < height * 3 / 4; y++) {
                int color = picture.getPixelRGBA(x, y), red = color & 255, green = color >> 8 & 255, blue = color >> 16 & 255;
                if (red > 238 && Math.abs(green - 196) < 16 && blue < 70) found++;
            }
        }
        return found;
    }

    private static Vec3 place;

    /** The player stands so far in front of the merchant and looks at its head, or somewhere above it. */
    private static void stand(double distance, double up) {
        onServer("stand", player -> {
            Vec3 at = place.add(0, 0, -distance);
            double eye = player.getEyeHeight();
            player.teleportTo(player.serverLevel(), at.x, at.y, at.z, 0, (float) -Math.toDegrees(Math.atan2(up - eye, distance)));
        });
        waitFor("arrived", () -> MC.player.position().distanceTo(place.add(0, 0, -distance)) < 0.01 && Mods.get(MC.getConnection(), "level") != null);
        s.step("a moment", () -> since = System.currentTimeMillis(), () -> System.currentTimeMillis() - since > 700);
    }

    private static long since;

    private static void sees(String what, boolean sign) {
        s.pause(4);
        s.act(what, () -> { int gold = gold(); s.check(what + ": " + gold + " golden pixels", sign ? gold > 12 : gold == 0); });
    }

    /** Some stalls are golden themselves: only what is there because of the sign. */
    private static void seesAtStall(String what, boolean sign) {
        int[] with = new int[1];
        s.pause(4);
        s.act("with signs", () -> { with[0] = gold(); ClientConfig.SALE_SIGN_DISTANCE.set(0); });
        s.pause(4);
        s.act(what, () -> { int only = with[0] - gold(); ClientConfig.SALE_SIGN_DISTANCE.set(24); s.check(what + ": " + only + " golden pixels", sign ? only > 12 : Math.abs(only) < 6); });
    }

    private static void wait(int millis) {
        s.step("wait", 30_000, () -> since = System.currentTimeMillis(), () -> System.currentTimeMillis() - since > millis);
    }

    private static Villager villager(ServerLevel level, Vec3 at, String job, int tier, MerchantOffers offers) {
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.withDefaultNamespace(job)), tier));
        villager.setOffers(offers);
        villager.setNoAi(true);
        villager.moveTo(at.x, at.y, at.z, 180, 0);
        villager.setYHeadRot(180);
        villager.setYBodyRot(180);
        level.addFreshEntity(villager);
        return villager;
    }

    static StallEntity stall(ServerLevel level, BlockPos main, String job, int tier, MerchantOffers offers) {
        StallEntity stall = Stalls.place(level, main, Direction.NORTH, StallData.NEW.withLight(StallData.Light.AUTO));
        Villager villager = EntityType.VILLAGER.create(level);
        villager.setVillagerData(new VillagerData(VillagerType.PLAINS, BuiltInRegistries.VILLAGER_PROFESSION.get(ResourceLocation.withDefaultNamespace(job)), tier));
        villager.setOffers(offers);
        Mods.call(stall, "employ", Mods.create("com.drehverschluss.tradescope.stall.StallWorker", stall, villager.saveWithoutId(new CompoundTag()), StallData.MARKET, false));
        return stall;
    }

    static void world(Script script) {
        s = script;
        close();
        s.act("options", () -> { MC.options.renderDistance().set(6); MC.options.bobView().set(false); });
        onServer("a farmer with a sale", player -> {
            on(player, true, false);
            player.serverLevel().getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, player.server);
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
            player.serverLevel().getEntitiesOfClass(Mob.class, new AABB(player.blockPosition()).inflate(60)).forEach(Mob::discard);
            place = new Vec3(0.5, G, 40.5);
            merchant = villager(player.serverLevel(), place, "farmer", 4, goods());
        });
        stand(12, 2.2);
        waitFor("the client knows it", () -> !ClientSales.merchants().isEmpty());
        sees("from 12 blocks", true);
        stand(4, 2.6);
        sees("from near, without looking at the villager", true);
        shot("sign_near");
        stand(4, 1.4);
        sees("a villager without a name of its own has none above it", !Mods.loaded("healthbars")); // in the whole pack there is a name above everything somebody looks at
        shot("sign_looked_at");
        onServer("a name", player -> merchant.setCustomName(Component.literal("Bob")));
        wait(400);
        sees("the name is there instead of it", false);
        stand(4, 3.2);
        sees("not looked at, so there is no name", true);
        onServer("always a name", player -> merchant.setCustomNameVisible(true));
        wait(400);
        sees("a name that is always there", false);
        onServer("no name", player -> { merchant.setCustomName(null); merchant.setCustomNameVisible(false); });
        stand(23, 2.2);
        sees("from 23 blocks", true);
        stand(26, 2.2);
        sees("from 26 blocks", false);
        s.act("further", () -> ClientConfig.SALE_SIGN_DISTANCE.set(40));
        sees("from 26 blocks if somebody wants it", true);
        s.act("none", () -> ClientConfig.SALE_SIGN_DISTANCE.set(0));
        stand(8, 2.2);
        sees("turned off", false);
        s.act("usual", () -> ClientConfig.SALE_SIGN_DISTANCE.set(24));
        sees("on again", true);
        s.act("F1", () -> MC.options.hideGui = true);
        sees("without the screen", false);
        s.act("F1 again", () -> MC.options.hideGui = false);
        onServer("invisible", player -> merchant.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 2000, 0)));
        wait(400);
        sees("invisible", false);
        onServer("visible", player -> { merchant.removeAllEffects(); merchant.setInvisible(false); });
        wait(400);
        sees("visible again", true);
        onServer("a wall", player -> { for (BlockPos pos : BlockPos.betweenClosed(-4, G, 37, 5, G + 6, 37)) player.serverLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()); });
        wait(700);
        sees("behind a wall", false);
        onServer("no wall", player -> { for (BlockPos pos : BlockPos.betweenClosed(-4, G, 37, 5, G + 6, 37)) player.serverLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState()); });
        wait(700);
        onServer("night", player -> player.server.overworld().setDayTime(24_000L * 30 + 18_000));
        wait(400);
        sees("at night as bright as by day", true);
        onServer("no sale any more", player -> { player.server.overworld().setDayTime(24_000L * 30 + 6000); ServerConfig.SALE_CHANCE.set(0.0); });
        waitFor("gone", () -> ClientSales.merchants().isEmpty());
        sees("no sale", false);
        onServer("a sale only for me", player -> regular(5, true).accept(player));
        waitFor("the own sale", () -> !ClientSales.merchants().isEmpty());
        sees("the sign for a regular customer", true);
        stalls();
        onServer("off", player -> { player.setGameMode(GameType.SURVIVAL); off(player); });
    }

    private static final String[] DEEP = {"fisherman", "librarian", "cleric", "butcher"};

    /** Behind the counter: roofs and lanterns never hide it, and from behind there is none. */
    private static void stalls() {
        for (String job : DEEP) {
            onServer(job, player -> {
                ServerLevel level = player.serverLevel();
                ServerConfig.SALE_CHANCE.set(100.0);
                for (BlockPos pos : BlockPos.betweenClosed(-2, G, 39, 2, G + 5, 42)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                level.getEntitiesOfClass(Mob.class, new AABB(new BlockPos(0, G, 40)).inflate(60)).forEach(Mob::discard); // also the one who has just come out of the last stall
                stall(level, new BlockPos(0, G, 40), job, 5, goods());
                Sales.changed();
            });
            waitFor("the client knows it", () -> ClientSales.isAtStall(new BlockPos(0, G, 40)) && MC.level.getBlockEntity(new BlockPos(0, G, 40)) instanceof StallEntity);
            wait(2500); // it builds itself up
            stand(12, 2.2);
            seesAtStall(job + " at a stall, from 12 blocks", true);
            stand(7, 2.2);
            seesAtStall(job + " from 7 blocks", true);
            shot("sign_stall_" + job);
            onServer("look at it", player -> {
                Vec3 head = ((StallEntity) player.serverLevel().getBlockEntity(new BlockPos(0, G, 40))).worker().villager().position().add(0, 1.6, 0);
                player.teleportTo(player.serverLevel(), head.x, G, head.z - 4, 0, (float) -Math.toDegrees(Math.atan2(head.y - G - player.getEyeHeight(), 4)));
            });
            wait(900);
            seesAtStall(job + " with its name", false);
            onServer("behind", player -> player.teleportTo(player.serverLevel(), 0.5, G, 48.5, 180, 0));
            wait(900);
            seesAtStall(job + " from behind", false);
            onServer("beside", player -> player.teleportTo(player.serverLevel(), 9.5, G, 40.0, 90, 0));
            wait(900);
            seesAtStall(job + " from the side", false);
        }
        onServer("nobody there", player -> { for (BlockPos pos : BlockPos.betweenClosed(-2, G, 39, 2, G + 5, 42)) player.serverLevel().setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS); });
        waitFor("gone", () -> !ClientSales.isAtStall(new BlockPos(0, G, 40)));
    }
}
