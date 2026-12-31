package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.client.TradeTable.Attempt;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.client.screen.StallScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.config.ServerConfig;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.trade.OfferInfo;
import com.drehverschluss.tradescope.trade.PriceReason;
import com.drehverschluss.tradescope.trade.WantedIcon;
import com.drehverschluss.tradescope.trade.WantedInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.phys.AABB;
import org.lwjgl.glfw.GLFW;

/** The hints that look like price tags: what stands on them, that they are always on the screen, and the cross behind own mystery goods in a list. */
final class PriceTagClientTests {
    private static final int LANTERN = 0, BOOK = 1, COMPASS = 2, SOLD_OUT = 3, SWORD = 4, NAMED = 5, LUCKY = 6, LOCKED = 7, BARTER = 8, PAPER = 9, CONDITIONS = 10;
    private static final String LONG = "Blazing Netherite Sword of the Endless Mountain and of Everything That Ever Lay Behind It in the Dark";
    private static final Supplier<int[]> AWAY = () -> new int[] {150, 118}, BOUGHT = () -> new int[] {125, 79};
    private static final Class<?> TAG = Mods.type("com.drehverschluss.tradescope.client.screen.OfferTag");
    private static final Language[] USUAL = new Language[1];
    private static Script s;
    private static Villager villager;

    private PriceTagClientTests() {}

    // ---------------------------------------------------------------- helpers

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    /** What stands on the tag of an offer after a click on nothing. For all other tests as well. */
    static String tag(int offer, PriceReason... reasons) {
        return tag(offer, table().one(offer, null), Set.of(reasons));
    }

    static String tag(int offer, Attempt attempt, Set<PriceReason> reasons) {
        return Mods.call(TAG, "of", MC.screen, table(), offer, attempt, reasons, false).toString().replace("tradescope:", "").replace("minecraft:", "");
    }

    static void language(String language) {
        s.act(language, () -> {
            if (USUAL[0] == null) USUAL[0] = Language.getInstance();
            Language.inject(language.isEmpty() ? USUAL[0] : ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false));
        });
    }

    private static Supplier<int[]> text(int offer) {
        return () -> new int[] {60, ClientInput.offer(offer)[1]};
    }

    /** A picture with the mouse on it, and where the tag is on the screen: for a sheet with all of them. */
    static void use(Script script) {
        s = script;
    }

    static void show(String name, Supplier<int[]> place) {
        at(AWAY);
        s.act("forget", () -> lastHint = List.of());
        at(place);
        s.pause(3);
        s.act(name, () -> {
            s.check(name + ": a tag, not " + lastHint, lastHint.size() == 1 && lastHint.getFirst().getClass().getSimpleName().equals("PriceTag"));
            if (lastBox == null) return;
            int x = lastBox[0] - 4, y = lastBox[1] - 4, right = lastBox[0] + lastBox[2] + 4, bottom = lastBox[1] + lastBox[3] + 4;
            s.check(name + ": all of it on the screen, " + x + " " + y + " " + right + " " + bottom + " of " + MC.getWindow().getGuiScaledWidth() + " x " + MC.getWindow().getGuiScaledHeight(), x >= 0 && y >= 0 && right <= MC.getWindow().getGuiScaledWidth() && bottom <= MC.getWindow().getGuiScaledHeight());
            double scale = MC.getWindow().getGuiScale();
            TestMod.LOG.info("[BOX] {} {} {} {} {}", name, (int) (x * scale), (int) (y * scale), (int) ((right - x) * scale), (int) ((bottom - y) * scale));
            TestMod.LOG.info("[TAG] {}: {}", name, lastHint.getFirst());
        });
        s.act("picture", () -> net.minecraft.client.Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), message -> {})); // names of groups in the list may be cut, the tag has all of them
        s.pause(3);
    }

    private static void size(int width, int height, int scale) {
        s.act("size", () -> {
            GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), width, height);
            MC.options.guiScale().set(scale);
        });
        s.pause(20);
        s.act("resize", () -> MC.resizeDisplay());
        s.pause(5);
    }

    private static void close() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    // ---------------------------------------------------------------- traders

    private static MerchantOffer offer(int emeralds, ItemStack goods, int stock, int demand) {
        return new MerchantOffer(new ItemCost(Items.EMERALD, emeralds), Optional.empty(), goods, 0, stock, 1, 0.005F, demand);
    }

    private static MerchantOffer[] offers() {
        ItemStack named = new ItemStack(Items.NETHERITE_SWORD), book = net.minecraft.world.item.EnchantedBookItem.createForEnchantment(new net.minecraft.world.item.enchantment.EnchantmentInstance(villager.registryAccess().holderOrThrow(net.minecraft.world.item.enchantment.Enchantments.MENDING), 1));
        named.set(DataComponents.CUSTOM_NAME, Component.literal(LONG).withStyle(net.minecraft.ChatFormatting.GOLD));
        MerchantOffer cheaper = new MerchantOffer(new ItemCost(Items.EMERALD, 36), Optional.empty(), book, 0, 12, 1, 0.05F), paper = new MerchantOffer(new ItemCost(Items.PAPER, 24), Optional.empty(), new ItemStack(Items.EMERALD), 0, 16, 1, 0.1F);
        return new MerchantOffer[] {offer(4, new ItemStack(Items.LANTERN), 12, 0), cheaper, offer(9, new ItemStack(Items.COMPASS), 12, 67), offer(4, new ItemStack(Items.SOUL_LANTERN), 1, 0),
            new MerchantOffer(new ItemCost(Items.EMERALD, 14), Optional.of(new ItemCost(Items.BOOK)), new ItemStack(Items.DIAMOND_SWORD), 0, 12, 1, 0), offer(25, named, 12, 0),
            offer(9, MysteryFiles.find("tradescope:weapon").closed("tradescope:weapon", List.of()), 12, 0), offer(7, new ItemStack(Items.CLOCK), 12, 0),
            new MerchantOffer(new ItemCost(Items.GOLDEN_APPLE, 3), Optional.empty(), new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), 0, 5, 1, 0), paper, new MerchantOffer(new ItemCost(Items.STICK, 1), Optional.empty(), new ItemStack(Items.EMERALD, 3), 0, 2, 1, 0)};
    }

    private static WantedInfo.Line line(String name, String value, String brief) {
        return new WantedInfo.Line(Component.literal(name), Component.literal(value), Component.literal(brief), List.of());
    }

    /** What a trader file could say. The server has nothing to do with that here, only the window shows it. */
    private static void fromFile() {
        s.act("locked and with conditions", () -> {
            Map<Integer, OfferInfo> infos = new HashMap<>(Mods.get(table(), "infos") instanceof Map<?, ?> now ? (Map<Integer, OfferInfo>) now : Map.of());
            infos.put(LOCKED, new OfferInfo(Optional.of(Component.literal("Defeat the Ender Dragon first.")), List.of()));
            List<WantedInfo.Line> lines = new ArrayList<>(List.of(line("Power Level", "4 to 7", "4-7"), line("Rarity", "Rare", "Rare"), line("Durability", "50% or more", "50%+")));
            for (int i = 4; i <= 10; i++) lines.add(line("Condition " + i, "Yes", "Yes"));
            infos.put(CONDITIONS, new OfferInfo(Optional.empty(), List.of(), Optional.of(new WantedInfo(2, Component.literal("any sword"), lines, new WantedIcon(WantedIcon.Style.FIXED, List.of(new ItemStack(Items.NETHERITE_SWORD)))))));
            Mods.call(table(), "update", Mods.get(table(), "sent"), infos, Mods.get(table(), "known"), Mods.get(table(), "fitting"), Mods.get(table(), "inventory"), MC.level.registryAccess());
            s.check("conditions", table().isWanted(CONDITIONS) && table().info(LOCKED).isLocked());
        });
        s.pause(2);
    }

    private static void talk(boolean coins, boolean limit) {
        close();
        onServer("a librarian", player -> {
            if (coins) CoinTests.on(player.server);
            else CoinTests.off(player.server);
            for (var one : List.of(ServerConfig.FUNDS, ServerConfig.SALES, ServerConfig.REGULAR_SALES, ServerConfig.DISCOUNT_LIMIT, ServerConfig.STEADY_PRICES)) one.set(ServerConfig.Extra.OFF);
            ServerConfig.DAILY_LIMIT.set(limit ? ServerConfig.Extra.ON : ServerConfig.Extra.OFF);
            com.drehverschluss.tradescope.limit.PriceRules.update();
            LimitTests.boughtBy(player).load(new net.minecraft.nbt.CompoundTag());
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            player.getInventory().clearContent();
            player.getInventory().setItem(9, new ItemStack(Items.PAPER, 64));
            player.getInventory().setItem(10, new ItemStack(Items.EMERALD, 64));
            player.getInventory().setItem(11, new ItemStack(Items.EMERALD, 64));
            player.getInventory().setItem(12, new ItemStack(Items.BOOK, 3));
            player.getInventory().setItem(13, new ItemStack(Items.GOLDEN_APPLE, 9));
            if (coins) CoinTests.purse(player, 5000);
            player.serverLevel().getEntitiesOfClass(Villager.class, new AABB(player.blockPosition()).inflate(20)).forEach(Villager::discard);
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.LIBRARIAN).setLevel(4));
            villager.setOffers(Deals.of(offers()));
            villager.getGossips().add(player.getUUID(), net.minecraft.world.entity.ai.gossip.GossipType.MAJOR_POSITIVE, 12); // a reputation of 60
            villager.setNoAi(true);
            villager.setInvulnerable(true);
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
        });
        onServer("open", player -> player.interactOn(villager, InteractionHand.MAIN_HAND));
        waitFor("trade window", ClientTests::ready);
        waitFor("everything has arrived", () -> ghosts() == null && table().offers().size() >= 11);
        s.pause(3);
    }

    private static void same(String what, Supplier<String> actual, String expected) {
        s.act(what, () -> s.same(what, actual.get(), expected));
    }

    /** With emeralds in the vanilla style, with coins in the two others. */
    static void merchant(Script script, String style) {
        s = script;
        boolean coins = !style.equals("vanilla");
        style(style);
        talk(coins, false);
        String foot = "Click: 1× · Shift: max";
        if (coins) {
            same("the usual price", () -> tag(LANTERN), "Lantern | [lantern] 1 for 4 silver_coin | " + foot);
            same("a discount", () -> tag(BOOK, PriceReason.GOOD_REPUTATION), "Enchanted Book | [enchanted_book] 1 for 3 gold_coin 3 silver_coin ~3 gold_coin 6 silver_coin~ (good -8%) | Good reputation | " + foot);
            same("money and an item", () -> tag(SWORD), "Diamond Sword | [diamond_sword] 1 for 1 gold_coin 4 silver_coin + [book] 1 | " + foot);
            same("fewer pieces", () -> tag(PAPER, PriceReason.GOOD_REPUTATION), "Wants: Paper | [paper] 18 ~24~ -> 1 silver_coin (good +33%) | Good reputation | Single pieces: 2 for 1 bronze_coin | " + foot + " | Right-click: single pieces");
        } else {
            same("the usual price", () -> tag(LANTERN), "Lantern | [lantern] 1 for 4 emerald | " + foot);
            same("a discount", () -> tag(BOOK, PriceReason.GOOD_REPUTATION), "Enchanted Book | [enchanted_book] 1 for 33 emerald ~36 emerald~ (good -8%) | Good reputation | " + foot);
            same("money and an item", () -> tag(SWORD), "Diamond Sword | [diamond_sword] 1 for 14 emerald + [book] 1 | " + foot);
            same("fewer pieces, and no single ones", () -> tag(PAPER, PriceReason.GOOD_REPUTATION), "Wants: Paper | [paper] 18 ~24~ -> 1 emerald (good +33%) | Good reputation | " + foot);
        }
        same("high demand", () -> tag(COMPASS), "Compass | [compass] 1 for " + (coins ? "1 gold_coin 2 silver_coin ~9 silver_coin~" : "12 emerald ~9 emerald~") + " (bad +33%) | High demand | " + foot);
        same("an item for an item", () -> tag(BARTER), "Smithing Template | [netherite_upgrade_smithing_template] 1 for [golden_apple] 3 | Costs 3 × Golden Apple | " + foot);
        s.act("a long name", () -> s.check("two lines and dots: " + tag(NAMED), tag(NAMED).matches("Blazing [^|]+ \\| [^|]+\\.\\.\\. \\| \\[netherite_sword\\] 1 for .*")));
        s.act("nothing about what is inside", () -> s.check(tag(LUCKY), tag(LUCKY).matches("[^|]+ \\| \\[mystery_item\\] 1 for [^|]+ \\| " + java.util.regex.Pattern.quote(foot))));
        fromFile();
        same("locked", () -> tag(LOCKED), "Clock | [clock] 1 for 7 " + (coins ? "silver_coin" : "emerald") + " | Defeat the Ender Dragon first.");
        same("ten conditions", () -> tag(CONDITIONS, null, Set.of()), "Wants: any sword | · Power Level 4 to 7 | · Rarity: Rare | · Durability 50% or more | · Condition 4: Yes | · Condition 5: Yes | ... and 5 more | [netherite_sword] 1 -> 3 " + (coins ? "silver_coin" : "emerald") + " | Still wanted: 2 | Click: keep matching items visible");
        s.act("nothing left of a reason", () -> s.check("no old words", !tag(PAPER).contains("instead")));
        // Built once, not in every frame
        Object[] before = new Object[1];
        at(text(BARTER));
        s.pause(3);
        s.act("the tag", () -> before[0] = lastHint.getFirst());
        s.pause(10);
        s.act("the same tag", () -> s.check("built once", before[0] == lastHint.getFirst()));
        for (String language : new String[] {"en_us", "de_de"}) {
            language(language);
            String name = "tag_" + style + "_" + language.substring(0, 2) + "_";
            show(name + "3_demand", text(COMPASS));
            show(name + "10_money_and_item", text(SWORD));
            show(name + "11_long_name", text(NAMED));
            show(name + "12_mystery", text(LUCKY));
            show(name + "13_locked", text(LOCKED));
            show(name + "14_ten_conditions", text(CONDITIONS));
            show(name + "7_barter", text(BARTER));
        }
        language("");
        // The limit of a day
        talk(coins, true);
        everything();
        clickAt(() -> new int[] {229, 80}, 0);
        waitFor("answer", ClientTests::ready);
        waitFor("used up", () -> table().available(SOLD_OUT) <= 0);
        s.act("sold out", () -> s.check(tag(SOLD_OUT), tag(SOLD_OUT).matches("Soul Lantern \\| \\[soul_lantern\\] 1 for 4 \\w+ \\| Left today: 0 of \\d+ \\| Shared by all Librarians here \\| More .*\\.")));
        s.act("all of it is left", () -> s.check(tag(LANTERN), tag(LANTERN).matches(".* \\| Left today: (\\d+) of \\1 \\| Click.*")));
        for (String language : new String[] {"en_us", "de_de"}) {
            language(language);
            String name = "tag_" + style + "_" + language.substring(0, 2) + "_";
            show(name + "1_usual", text(LANTERN));
            show(name + "2_discount", text(BOOK));
            show(name + "4_paper", text(PAPER));
            show(name + "9_sold_out", text(SOLD_OUT));
        }
        language("");
        clickAt(() -> ClientInput.offer(BOOK), 0);
        s.act("settlement", () -> s.check("" + Mods.call(MC.screen, "tagAt", 125, 79), Mods.call(MC.screen, "tagAt", 125, 79).toString().matches("Goods \\| 3.* ~3.*~ \\(good -8%\\).*") || Mods.call(MC.screen, "tagAt", 125, 79).toString().contains("(good -8%)")));
        show("tag_" + style + "_en_15_settlement", BOUGHT);
        if (style.equals("hudscope")) {
            // The smallest window and the largest scale: every edge of the list
            for (int[] size : new int[][] {{640, 480, 2}, {1280, 720, 4}}) {
                size(size[0], size[1], size[2]);
                fromFile();
                for (int offer : new int[] {LANTERN, PAPER, CONDITIONS, BARTER, NAMED}) show("tag_small_" + size[0] + "_" + offer, text(offer));
            }
            size(940, 480, 2);
        }
        close();
        onServer("off", player -> { CoinTests.off(player.server); LimitTests.off(null); });
        style("vanilla");
    }

    private static void everything() {
        s.act("shift", () -> hold(GLFW.GLFW_KEY_LEFT_SHIFT));
        clickAt(() -> ClientInput.offer(SOLD_OUT), 0);
        s.act("no shift", () -> hold());
    }

    // ---------------------------------------------------------------- shops of players

    private static void add(ServerPlayer player, boolean buys, ItemStack item, int amount, boolean coins, int emeralds, List<ItemStack> price, List<ItemStack> held, String wish) {
        List<ItemStack> all = !price.isEmpty() ? price : coins ? List.of() : List.of(new ItemStack(Items.EMERALD, emeralds));
        List<ItemStack> inside = !buys ? held : all.stream().map(one -> one.copyWithCount(Math.min(64, one.getCount() * 3))).toList();
        var shop = StallClientTests.stall(player).shop();
        Object row = Mods.call(shop, "add", buys, item, amount, all, coins && price.isEmpty() ? emeralds * 10L : 0L, inside, wish.isEmpty() ? null : Mods.call(Mods.type("com.drehverschluss.tradescope.stall.Wish"), "of", wish.replace('\'', '"'), false));
        if (buys && coins && price.isEmpty()) Mods.call(shop, "replace", Mods.call(row, "paidIn", emeralds * 120L));
    }

    static void shop(Script script, String style) {
        s = script;
        boolean coins = !style.equals("vanilla");
        String money = coins ? "gold_coin" : "emerald";
        style(style);
        Consumer<ServerPlayer> goods = player -> {
            ItemStack sword = new ItemStack(Items.NETHERITE_SWORD), template = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Blazing Netherite Sword of the Endless Mountain").withStyle(net.minecraft.ChatFormatting.GOLD));
            add(player, false, sword, 1, coins, 25, List.of(), List.of(sword.copy()), "");
            add(player, false, template, 1, coins, 0, List.of(new ItemStack(Items.GOLDEN_APPLE, 3)), List.of(template.copyWithCount(5)), "");
            add(player, true, template, 1, coins, 20, List.of(), List.of(), "");
            add(player, true, new ItemStack(Items.NETHERITE_SWORD), 1, coins, 20, List.of(), List.of(), "{'match':'#minecraft:swords','with':{'durability':'50+','enchantments':'none'}}");
            add(player, false, new ItemStack(Items.ENDER_PEARL), 4, coins, 0, List.of(new ItemStack(Items.STICK, 3), new ItemStack(Items.GOLD_INGOT, 2)), List.of(new ItemStack(Items.ENDER_PEARL, 16)), "");
        };
        for (boolean own : new boolean[] {false, true}) {
            onServer("currency", player -> { if (coins) CoinTests.on(player.server); else CoinTests.off(player.server); });
            StallClientTests.place(3, own ? null : "Alex");
            onServer("goods", goods);
            s.act("nothing open", () -> s.check("closed", MC.screen == null));
            if (own) StallClientTests.sellMyself();
            else StallClientTests.open();
            s.pause(5);
            if (!own) {
                String foot = "Click: 1× · Shift: max";
                onServer("money", player -> { player.getInventory().setItem(9, new ItemStack(Items.EMERALD, 64)); player.getInventory().setItem(10, new ItemStack(Items.GOLDEN_APPLE, 9)); if (coins) CoinTests.purse(player, 5000); });
                waitFor("money is there", () -> ghosts() == null && table().one(0, null).reason().ok());
                same("a sword", () -> tag(0), "Blazing Netherite Sword of the | Endless Mountain | [netherite_sword] 1 for " + (coins ? "2 gold_coin 5 silver_coin" : "25 emerald") + " | In stock: 1 | " + foot);
                same("a swap", () -> tag(1), "Smithing Template | [netherite_upgrade_smithing_template] 1 for [golden_apple] 3 | Costs 3 × Golden Apple | In stock: 5 | " + foot);
                s.act("pieces, not trades", () -> s.check(tag(4), tag(4).contains(" | In stock: 16 | ")));
                same("two things", () -> tag(4).replaceAll(" \\| In stock.*", ""), "Ender Pearl | [ender_pearl] 4 for [stick] 3 + [gold_ingot] 2 | Costs 3 × Stick and 2 × Gold Ingot");
                s.act("wanted", () -> s.check(tag(2), tag(2).matches("Wants: Smithing Template \\| \\[netherite_upgrade_smithing_template\\] 1 -> \\d+ " + money + " \\| Still wanted: \\d+ \\| .*")));
                s.act("wanted with conditions", () -> s.check(tag(3, null, Set.of()), tag(3, null, Set.of()).matches("Wants: Swords \\| (· [^|]+ \\| ){2}\\[\\w+\\] 1 -> \\d+ " + money + " \\| Still wanted: \\d+ \\| Click: keep matching items visible") && tag(3, null, Set.of()).contains("· Durability 50% or more | ")));
            }
            for (String language : new String[] {"en_us", "de_de"}) {
                language(language);
                String name = "tag_" + style + "_" + language.substring(0, 2) + (own ? "_own_" : "_");
                String[] names = own ? new String[] {"5_sword", "7_swap", "16_two_things", "6_wanted", "8_conditions"} : new String[] {"5_sword", "7_swap", "6_wanted", "8_conditions", "16_two_things"}; // the owner sees all goods first
                for (int i = 0; i < names.length; i++) {
                    int row = i;
                    show(name + names[i], own ? () -> new int[] {60, StallClientTests.line(row).get()[1]} : text(row));
                }
            }
            language("");
            s.act("the right window", () -> s.check("window", own ? MC.screen instanceof StallScreen : MC.screen instanceof TradeScreen));
        }
        close();
        onServer("off", player -> CoinTests.off(player.server));
        style("vanilla");
    }

    // ---------------------------------------------------------------- the cross behind own mystery goods

    private static boolean isIdle() {
        return MC.screen != null && Mods.get(MC.screen, "removal") instanceof Object removal && !(boolean) Mods.call(removal, "isWaiting");
    }

    private static Object dialog() {
        return MC.screen instanceof EditorScreen ? Mods.call(Mods.get(MC.screen, "dialogs"), "peek") : Mods.get(MC.screen, "dialog");
    }

    private static void answer(int button) {
        s.act("answer", () -> ((net.minecraft.client.gui.components.AbstractButton) ((List<?>) Mods.call(dialog(), "buttons")).get(button)).onPress());
    }

    /** The cross of an option of the open list, scrolled into sight; 60 further to the left there is its name. */
    private static Supplier<int[]> cross(String id, int left) {
        return () -> {
            Object list = Mods.get(MC.screen, "open");
            List<?> options = (List<?>) Mods.call(list, "options");
            int index = options.stream().map(option -> (String) Mods.call(option, "id")).toList().indexOf(id), line = (int) Mods.get(list, "line");
            if (index < 0) throw new IllegalStateException(id + " is not in the list");
            Mods.set(list, list.getClass(), "scroll", Math.clamp(index, 0, Math.max(0, options.size() - (int) Mods.call(list, "shown"))));
            return new int[] {(int) Mods.call(list, "end") - 5 - left, (int) Mods.call(list, "rowsTop") + (index - (int) Mods.get(list, "scroll")) * line + line / 2};
        };
    }

    /** Of the cross on the screen. */
    private static int brightest(int[] at) {
        double scale = MC.getWindow().getGuiScale();
        int left = (int) ((at[0] + (int) Mods.get(MC.screen, "left") - 5) * scale), top = (int) ((at[1] + (int) Mods.get(MC.screen, "top") - 5) * scale), most = 0;
        try (com.mojang.blaze3d.platform.NativeImage picture = net.minecraft.client.Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            for (int x = left; x < left + 8 * scale; x++) for (int y = top; y < top + 10 * scale; y++) most = Math.max(most, picture.getRedOrLuminance(x, y) & 255);
        }
        return most;
    }

    private static boolean has(String id) {
        return ClientMysteries.find(id) != null;
    }

    private static long copies(String name) {
        return Files.all().keySet().stream().filter(file -> file.startsWith("backup/mystery/config_" + name + "/")).count();
    }

    static void removing(Script script, String style) {
        s = script;
        EditorClientTests.use(script);
        style(style);
        EditorClientTests.trade(1, "farmer", "{'trader':'minecraft:farmer','levels':{'1':{'sells':[{'mystery':'config:sold','price':4},{'item':'minecraft:bread','price':1}],'buys':[]}}}");
        onServer("own goods", player -> {
            for (String name : List.of("sold", "free", "third")) MysteryTests.write("mystery/" + name + ".json", "{\"kind\":\"#tradescope:random/tool\",\"name\":\"My " + name + "\"}");
            MysteryFiles.apply(player.server);
            com.drehverschluss.tradescope.trader.TraderFiles.apply(player.server);
        });
        waitFor("the client knows them", () -> has("config:sold") && has("config:free") && has("config:third"));
        EditorClientTests.edit();
        Supplier<int[]> plus = () -> {
            List<?> rows = (List<?>) Mods.call(Mods.get(MC.screen, "list"), "rows");
            for (int i = 0; i < rows.size(); i++) if (Mods.get(rows.get(i), "entry") == null && !(boolean) Mods.call(rows.get(i), "buys")) return EditorClientTests.row(i).get();
            throw new IllegalStateException("no place for goods");
        };
        clickAt(plus, 0);
        s.pause(3);
        s.act("which ones have a cross", () -> {
            Object choice = Mods.get(Mods.get(MC.screen, "open"), "choice");
            for (Object option : (List<?>) Mods.call(Mods.get(MC.screen, "open"), "options")) {
                String id = (String) Mods.call(option, "id");
                s.same("a cross behind " + id, Mods.call(choice, "canRemove", id), id.startsWith("config:"));
            }
        });
        at(AWAY);
        s.act("sight", () -> cross("config:third", 0).get());
        shot("remove_" + style + "_1_faint");
        at(cross("config:third", 60));
        // The row and its cross are brighter than the others. Up to phase 10f nothing in any list ever got brighter: every frame has new options.
        s.act("the brightness", () -> {
            int[] row = cross("config:third", 0).get();
            int[] other = cross("config:sold", 0).get();
            s.check("a strong cross here " + brightest(row) + " and a faint one there " + brightest(other), brightest(row) > brightest(other) + 60 && brightest(other) > 40);
        });
        shot("remove_" + style + "_2_row");
        at(cross("config:third", 0));
        shot("remove_" + style + "_3_cross");
        // No, then yes
        for (boolean yes : new boolean[] {false, true}) {
            if (yes) clickAt(plus, 0);
            clickAt(cross("config:sold", 0), 0);
            waitFor("the question", () -> isIdle() && dialog() != null);
            s.act("the list is closed, and nothing was put in", () -> s.check("closed", Mods.get(MC.screen, "open") == null && !EditorClientTests.draft().isChanged()));
            s.act("who sells it", () -> {
                String text = ((Component) Mods.get(dialog(), "text")).getString();
                s.check(text, text.contains("1 trader sells these mystery goods") && text.contains("Sold by: Farmer"));
            });
            at(AWAY);
            if (!yes) shot("remove_" + style + "_4_question");
            answer(yes ? 0 : 1);
            if (yes) waitFor("gone", () -> !has("config:sold") && isIdle());
            else s.pause(10);
            s.act("deleted or not", () -> {
                s.same("there", server(player -> MysteryFiles.find("config:sold") != null), !yes);
                s.same("copies", copies("sold"), yes ? 1L : 0L);
                s.check("no question any more", dialog() == null);
            });
            if (yes) shot("remove_" + style + "_5_gone");
        }
        // Whoever may not change anything
        clickAt(plus, 0);
        at(cross("config:free", 0));
        s.act("survival a moment before", () -> {
            server(player -> { player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL); return null; });
            click(0);
        });
        s.pause(20);
        s.act("refused", () -> s.check("still there", server(player -> MysteryFiles.find("config:free") != null && copies("free") == 0)));
        s.step("close", () -> { for (int i = 0; i < 8 && MC.screen != null; i++) { if (MC.screen instanceof EditorScreen) ((java.util.Deque<?>) Mods.get(MC.screen, "dialogs")).clear(); MC.player.closeContainer(); } }, () -> MC.screen == null);
        // In the window of the goods themselves, from others and from the ones it is about
        MysteryWindowTests.window(s, "config:third");
        Supplier<int[]> all = () -> new int[] {(int) Mods.get(MysteryScreen.class, "ALL_X") + 5, (int) Mods.get(MysteryScreen.class, "ALL_Y") + 5};
        clickAt(all, 0);
        at(cross("config:free", 0));
        shot("remove_" + style + "_6_own_window");
        clickAt(cross("config:free", 0), 0);
        waitFor("the question", () -> isIdle() && dialog() != null);
        s.act("nobody sells it", () -> s.check("text", ((Component) Mods.get(dialog(), "text")).getString().contains("No trader sells these mystery goods.")));
        answer(0);
        waitFor("gone", () -> !has("config:free") && isIdle());
        s.act("the window is still about the other one", () -> s.same("goods and copies", ((com.drehverschluss.tradescope.client.editor.MysteryDraft) Mods.get(MC.screen, "draft")).view.id() + " " + copies("free"), "config:third 1"));
        clickAt(all, 0);
        clickAt(cross("config:third", 0), 0);
        s.act("the usual question", () -> s.check("question", dialog() != null));
        answer(0);
        waitFor("closed", () -> MC.screen == null);
        s.act("gone as well", () -> s.check("gone", server(player -> MysteryFiles.find("config:third") == null) && copies("third") == 1));
        onServer("no files", player -> {
            Files.delete();
            MysteryFiles.apply(player.server);
            com.drehverschluss.tradescope.trader.TraderFiles.apply(player.server);
        });
        style("vanilla");
    }
}
