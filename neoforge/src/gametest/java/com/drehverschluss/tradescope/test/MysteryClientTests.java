package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.ClientTests.offerAll;
import static com.drehverschluss.tradescope.test.ClientTests.step;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.ClientMystery;
import com.drehverschluss.tradescope.client.ClientPackets;
import com.drehverschluss.tradescope.client.TradeTable;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryData;
import com.drehverschluss.tradescope.mystery.Thing;
import com.drehverschluss.tradescope.network.MysteryNews;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.sound.PlaySoundEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Mystery goods in the real client: the five kinds in the window, buying with real clicks, the light, the sounds, the tooltip, and how a closed item looks in the hand and in the world. */
final class MysteryClientTests {
    private static final Supplier<int[]> TRADE = () -> new int[] {229, 80}, AWAY = () -> new int[] {150, 118};
    private static final List<String> STYLES = List.of("vanilla", "ashen", "hudscope");
    private static final List<String> heard = new ArrayList<>();
    private static Script s;
    private static Villager trader; // on the server

    private MysteryClientTests() {}

    static void script(Script script) {
        s = script;
        NeoForge.EVENT_BUS.addListener(PlaySoundEvent.class, event -> heard.add(event.getName()));
        for (String style : STYLES) window(style);
        s.act("style", () -> ClientConfig.STYLE.set("tradescope:vanilla"));
        silent();
        refused();
        news();
        world();
    }

    private static void close() {
        s.step("close", () -> { hold(); if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
    }

    private static ItemStack lucky(net.minecraft.world.level.ItemLike item) {
        ItemStack stack = new ItemStack(item);
        stack.set(Mystery.LUCKY, Unit.INSTANCE);
        return stack;
    }

    private static void meet(ServerPlayer player, VillagerProfession job, String file) {
        player.getInventory().clearContent();
        for (int i = 9; i < 12; i++) player.getInventory().setItem(i, new ItemStack(Items.EMERALD, 64));
        player.getInventory().setItem(0, new ItemStack(Items.STONE_PICKAXE));
        player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(player.blockPosition()).inflate(20)).forEach(net.minecraft.world.entity.Mob::discard);
        Files.use(player.server, "trader", file);
        trader = EntityType.VILLAGER.create(player.serverLevel());
        trader.setVillagerData(trader.getVillagerData().setProfession(job));
        trader.setNoAi(true);
        trader.moveTo(player.getX(), player.getY(), player.getZ() + 2);
        player.serverLevel().addFreshEntity(trader);
        trader.getOffers();
    }

    private static void open(VillagerProfession job, String file) {
        close();
        onServer("a trader", player -> meet(player, job, file));
        onServer("open", player -> player.interactOn(trader, InteractionHand.MAIN_HAND));
        waitFor("window", ClientTests::ready);
        waitFor("inventory has arrived", () -> ghosts() == null);
        s.pause(4);
    }

    private static TradeTable table() {
        return (TradeTable) Mods.get(MC.screen, "table");
    }

    private static long found() {
        return MC.player.getInventory().items.stream().filter(stack -> stack.has(Mystery.LUCKY)).count();
    }

    private static void window(String style) {
        s.act("style", () -> ClientConfig.STYLE.set("tradescope:" + style));
        open(VillagerProfession.CLERIC, MysteryTests.ALL);
        s.act("rows", () -> s.same("rows", ((List<?>) Mods.call(Mods.get(MC.screen, "list"), "rows")).size(), 5));
        at(AWAY);
        shot("mystery_" + style + "_window");
        at(() -> offer(0));
        s.act("tooltip", () -> {
            List<String> lines = MC.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> ? ((List<?>) Mods.call(MC.screen, "getTooltipFromContainerItem", table().offers().getFirst().getResult())).stream().map(line -> ((Component) line).getString()).toList() : List.of();
            s.same("tooltip", lines.toString(), List.of("tradescope.mystery.weapon", "tradescope.mystery.text", "tradescope.mystery.when.bought").stream().map(key -> Component.translatable(key).getString()).toList().toString());
        });
        shot("mystery_" + style + "_tooltip");
        // One of each, and two of the last one
        for (int i = 0; i < 5; i++) { int row = i; clickAt(() -> offer(row), 0); }
        clickAt(() -> offer(4), 0);
        s.act("table", () -> s.same("on the table", table().plan().balance().toString(), "-74"));
        at(AWAY);
        shot("mystery_" + style + "_table");
        s.act("listen", heard::clear);
        clickAt(TRADE, 0);
        waitFor("everything is open", () -> found() == 6 && ghosts() == null);
        s.act("the hint waits for the mouse", () -> s.check("a hint covers the list right after the trade", Mods.call(MC.screen, "fieldHint", 229, 80, 0, 0) == null));
        s.act("light", () -> s.same("six slots shine", ((List<?>) Mods.call(ClientMystery.class, "lights")).size(), 6));
        s.act("picture", () -> net.minecraft.client.Screenshot.grab(MC.gameDirectory, "mystery_" + style + "_light.png", MC.getMainRenderTarget(), message -> {}));
        at(() -> new int[] {232, 80});
        s.act("the hint is back", () -> s.check("no hint after moving the mouse", Mods.call(MC.screen, "fieldHint", 232, 80, 0, 0) != null));
        s.step("light goes out", () -> {}, () -> ((List<?>) Mods.call(ClientMystery.class, "lights")).isEmpty());
        s.act("sounds", () -> {
            s.same("sound of buying", heard.stream().filter("block.vault.insert_item"::equals).count(), 1L);
            s.same("sound of opening, once for all", heard.stream().filter("block.vault.eject_item"::equals).count(), 1L);
        });
        at(() -> slot(MC.player.getInventory().items.indexOf(MC.player.getInventory().items.stream().filter(stack -> stack.has(Mystery.LUCKY)).findFirst().orElseThrow())));
        s.act("tooltip of a find", () -> {
            ItemStack stack = MC.player.getInventory().items.stream().filter(one -> one.has(Mystery.LUCKY)).findFirst().orElseThrow();
            List<String> lines = net.minecraft.client.gui.screens.Screen.getTooltipFromItem(MC, stack).stream().map(Component::getString).toList();
            s.same("one line about it", lines.stream().filter(Component.translatable("tradescope.tooltip.lucky").getString()::equals).count(), 1L);
        });
        shot("mystery_" + style + "_find");
        close();
    }

    /** For ears and not for a check: every sound of mystery goods, shops and messages, one after the other, with its name on the screen. */
    static void sounds(Script script) {
        s = script;
        close();
        onServer("a quiet place", player -> {
            player.setGameMode(GameType.CREATIVE);
            player.setInvulnerable(true);
            com.drehverschluss.tradescope.stall.Stalls.place(player.serverLevel(), player.blockPosition().offset(0, 0, 6), Direction.NORTH, com.drehverschluss.tradescope.stall.StallData.NEW);
        });
        s.pause(80);
        sound("Kauf", "mystery goods bought", ClientMystery::bought);
        String[] finds = {"Aufdecken: normal", "Aufdecken: gut", "Aufdecken: am besten"};
        for (int i = 0; i < finds.length; i++) { int grade = i; sound(finds[i], "", () -> Mods.call(ClientMystery.class, "opened", grade)); }
        for (int i = 0; i < finds.length; i++) { int grade = i; sound("Kauf und gleich danach", finds[i], () -> { ClientMystery.bought(); Mods.call(ClientMystery.class, "opened", grade); }); }
        for (int tier : new int[] {3, 5, 1}) {
            sound("Laden baut sich um", "auf Stufe " + tier, () -> {});
            onServer("another level", player -> {
                var stall = com.drehverschluss.tradescope.stall.Stalls.find(player.serverLevel(), player.blockPosition().offset(0, 0, 6), player.serverLevel().getBlockState(player.blockPosition().offset(0, 0, 6)));
                stall.setData(stall.look().data().withTier(tier));
            });
            s.pause(70);
        }
        sound("Meldung vom Laden", "Verkauf", () -> com.drehverschluss.tradescope.client.screen.StallToasts.receive(new com.drehverschluss.tradescope.network.stall.StallSale(1, 3, 0, new ItemStack(Items.BREAD), 6, true, List.of(new com.drehverschluss.tradescope.network.stall.StallSale.Money(new ItemStack(Items.EMERALD), 4)), "Alex", 1, false)));
        s.pause(60);
    }

    private static void sound(String title, String more, Runnable play) {
        s.act(title, () -> {
            MC.gui.setTimes(0, 55, 5);
            MC.gui.setSubtitle(Component.literal(more.startsWith("mystery") ? "" : more));
            MC.gui.setTitle(Component.literal(title));
        });
        s.pause(16);
        s.act(title + " plays", play);
        s.pause(54);
    }

    private static void silent() {
        s.act("no sound", () -> ClientConfig.MYSTERY_SOUND.set(false));
        open(VillagerProfession.CLERIC, MysteryTests.ALL);
        s.act("listen", heard::clear);
        clickAt(() -> offer(1), 0);
        clickAt(TRADE, 0);
        waitFor("open", () -> found() == 1);
        s.pause(20);
        s.act("sounds", () -> {
            s.check("no sound of mystery goods: " + heard, heard.stream().noneMatch(name -> name.contains("vault") || name.contains("amethyst") || name.contains("bell")));
            ClientConfig.MYSTERY_SOUND.set(true);
        });
        // The inventory of the game shines as well.
        close();
        onServer("another one", player -> player.getInventory().setItem(20, MysteryTests.closed("tool")));
        s.act("inventory", () -> MC.setScreen(new InventoryScreen(MC.player)));
        onServer("and one more", player -> player.getInventory().setItem(22, MysteryTests.closed("armor")));
        waitFor("open", () -> found() == 3);
        s.act("picture", () -> net.minecraft.client.Screenshot.grab(MC.gameDirectory, "mystery_inventory_light.png", MC.getMainRenderTarget(), message -> {}));
        close();
    }

    /** What came out is dark in the inventory, and a click says why. */
    private static void refused() {
        for (String style : STYLES) {
            s.act("style", () -> ClientConfig.STYLE.set("tradescope:" + style));
            open(VillagerProfession.WEAPONSMITH, "{'trader':'minecraft:weaponsmith','levels':{'1':{'buys':[{'item':'minecraft:iron_sword','price':3},{'item':'minecraft:trident','price':20}]}}}");
            onServer("a lucky sword", player -> { player.getInventory().setItem(20, lucky(Items.IRON_SWORD)); player.getInventory().setItem(21, new ItemStack(Items.TRIDENT)); });
            waitFor("arrived", () -> MC.player.getInventory().getItem(20).has(Mystery.LUCKY));
            s.pause(3);
            offerAll(20);
            s.act("reason", () -> {
                s.same("the reason", ((Component) Mods.get(MC.screen, "clickProblem")).getString(), Component.translatable("tradescope.reason.lucky_item").getString());
                s.check("nothing on the table", table().isEmpty());
            });
            shot("mystery_" + style + "_refused");
            clickAt(() -> offer(0), 0);
            s.act("reason", () -> s.same("the reason at the offer", ((Component) Mods.get(MC.screen, "clickProblem")).getString(), Component.translatable("tradescope.reason.lucky_item").getString()));
            step(21);
            s.act("usual", () -> s.check("a usual trident goes on the table", !table().isEmpty()));
            close();
        }
        s.act("style", () -> ClientConfig.STYLE.set("tradescope:vanilla"));
    }

    private static int lines() {
        return ((List<?>) Mods.get(MC.gui.getChat(), "allMessages")).size();
    }

    private static void news() {
        int[] before = new int[1];
        s.act("news", () -> {
            before[0] = lines();
            ItemStack sword = lucky(Items.NETHERITE_SWORD);
            ClientPackets.receive(new MysteryNews(Component.literal("Alex"), sword, false));
            ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
            var enchantments = new net.minecraft.world.item.enchantment.ItemEnchantments.Mutable(net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
            var all = MC.level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT);
            enchantments.set(all.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS), 5);
            enchantments.set(all.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.LOOTING), 3);
            enchantments.set(all.getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.UNBREAKING), 3);
            book.set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS, enchantments.toImmutable());
            book.set(Mystery.LUCKY, Unit.INSTANCE);
            ClientPackets.receive(new MysteryNews(Component.literal("Alex"), book, true));
            s.same("lines in the chat", lines() - before[0], 2);
            ClientConfig.MYSTERY_NEWS.set(false);
            ClientPackets.receive(new MysteryNews(Component.literal("Alex"), sword, false));
            s.same("turned off", lines() - before[0], 2);
            ClientConfig.MYSTERY_NEWS.set(true);
        });
        s.act("chat", () -> MC.setScreen(new net.minecraft.client.gui.screens.ChatScreen("")));
        s.pause(4);
        at(() -> new int[] {0, 0});
        s.act("on the name", () -> {
            var chat = MC.gui.getChat();
            int height = MC.getWindow().getGuiScaledHeight();
            for (int x = 10; x < 330; x += 4) for (int line = 0; line < 3; line++) {
                var style = chat.getClickedComponentStyleAt(x, height - 44 - line * 9);
                if (style != null && style.getHoverEvent() != null && style.getHoverEvent().getValue(net.minecraft.network.chat.HoverEvent.Action.SHOW_ITEM) != null && style.getHoverEvent().getValue(net.minecraft.network.chat.HoverEvent.Action.SHOW_ITEM).getItemStack().is(Items.ENCHANTED_BOOK)) {
                    move(x, height - 44 - line * 9);
                    return;
                }
            }
            s.check("the name of the book can be pointed at", false);
        });
        s.pause(4);
        shot("mystery_news");
        s.act("away", () -> MC.setScreen(null));
    }

    /** Items with flat and with three-dimensional models, in frames, in the hand and on the ground. */
    private static void world() {
        List<net.minecraft.world.item.Item> pictures = List.of(Items.IRON_SWORD, Items.BOW, Items.IRON_CHESTPLATE, Items.IRON_PICKAXE, Items.ENCHANTED_BOOK, Items.TRIDENT, Items.SHIELD, Items.CHEST, Items.PLAYER_HEAD);
        onServer("creative", player -> {
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
            player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new AABB(player.blockPosition()).inflate(20)).forEach(net.minecraft.world.entity.Mob::discard);
            var base = player.blockPosition();
            for (int i = 0; i < pictures.size(); i++) {
                ItemStack closed = new ItemStack(Mystery.item);
                closed.set(Mystery.DATA, new MysteryData("tradescope:weapon", Component.translatable("tradescope.mystery.weapon"), List.of(Thing.of(new ItemStack(pictures.get(i)))), List.of(), List.of()));
                player.getInventory().setItem(i, closed);
                var wall = base.offset(i - 4, 1, 5);
                player.serverLevel().setBlockAndUpdate(wall, Blocks.SMOOTH_STONE.defaultBlockState());
                ItemFrame frame = new ItemFrame(player.serverLevel(), wall.north(), Direction.NORTH);
                frame.setItem(closed.copy(), false);
                player.serverLevel().addFreshEntity(frame);
                var lying = new net.minecraft.world.entity.item.ItemEntity(player.serverLevel(), base.getX() + i - 3.5, base.getY(), base.getZ() + 3.5, closed.copy(), 0, 0, 0);
                lying.setNeverPickUp();
                player.serverLevel().addFreshEntity(lying);
            }
            player.connection.teleport(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 12);
        });
        waitFor("still closed", () -> MC.player.getInventory().items.stream().filter(Mystery::isMystery).count() == pictures.size());
        s.pause(40);
        for (int slot : new int[] {0, 1, 5, 6}) {
            s.act("hold", () -> MC.player.getInventory().selected = slot);
            s.pause(30);
            shot("mystery_world_" + slot);
        }
        s.act("inventory", () -> MC.setScreen(new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(MC.player, MC.level.enabledFeatures(), false)));
        s.pause(6);
        shot("mystery_creative");
        close();
        onServer("survival", player -> { player.setGameMode(GameType.SURVIVAL); player.getInventory().clearContent(); Files.use(player.server); });
    }
}
