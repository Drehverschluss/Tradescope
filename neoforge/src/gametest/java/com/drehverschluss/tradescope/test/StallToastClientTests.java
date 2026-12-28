package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.click;
import static com.drehverschluss.tradescope.test.ClientInput.move;
import static com.drehverschluss.tradescope.test.ClientTests.onServer;
import static com.drehverschluss.tradescope.test.ClientTests.server;
import static com.drehverschluss.tradescope.test.ClientTests.shot;
import static com.drehverschluss.tradescope.test.ClientTests.waitFor;

import com.drehverschluss.tradescope.TradescopeNeoForgeClient;
import com.drehverschluss.tradescope.client.screen.StallToasts;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.network.stall.StallMessages;
import com.drehverschluss.tradescope.network.stall.StallMessages.Kind;
import com.drehverschluss.tradescope.network.stall.StallMessages.Problem;
import com.drehverschluss.tradescope.network.stall.StallSale;
import com.drehverschluss.tradescope.stall.StallNews;
import com.drehverschluss.tradescope.stall.StallShop;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import org.lwjgl.glfw.GLFW;

/** The messages for the owner of a stall with a real client: how they look, where they are, and that a click on them is for nobody else. */
final class StallToastClientTests {
    private static final Minecraft MC = Minecraft.getInstance();
    private static Script s;
    private static int number;

    private StallToastClientTests() {}

    static void script(Script script, String which) {
        s = script;
        String name = "toast_" + which + "_";
        s.act("style", () -> { ClientConfig.STYLE.set("tradescope:" + (which.equals("ashen") || which.equals("hudscope") ? which : "vanilla")); StallToasts.clear(); });
        if (which.equals("small")) {
            s.act("small", () -> GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480));
            s.pause(20);
        }
        s.step("no window", () -> { if (MC.screen != null) MC.player.closeContainer(); }, () -> MC.screen == null);
        onServer("survival", player -> { player.setGameMode(GameType.SURVIVAL); player.setInvulnerable(true); player.getInventory().clearContent(); player.getInventory().setItem(9, new ItemStack(Items.APPLE, 5)); });
        s.pause(20);
        if (which.equals("real")) real();
        else if (which.equals("settings")) settings();
        else if (which.equals("beside")) beside(name);
        else looks(name);
    }

    // ---------------------------------------------------------------- helpers

    private static StallSale.Money money(net.minecraft.world.item.Item item, long count) {
        return new StallSale.Money(new ItemStack(item), count);
    }

    private static void sale(int sold, int bought, net.minecraft.world.item.Item item, int count, String customer, int customers, boolean empty, StallSale.Money... money) {
        StallToasts.receive(new StallSale(++number, sold, bought, new ItemStack(item), count, true, List.of(money), customer, customers, empty));
    }

    private static Problem problem(Kind kind, net.minecraft.world.item.Item item, String place) {
        return new Problem(kind, kind == Kind.STALL_FULL ? Component.empty() : item.getDescription(), place);
    }

    private static void message(StallMessages.Away away, int stalls, Problem... problems) {
        StallToasts.receive(new StallMessages(++number, Optional.ofNullable(away), List.of(problems), stalls));
    }

    private static void show(String name, Runnable what) {
        s.act("message", () -> { StallToasts.clear(); what.run(); });
        rest();
        shot(name);
    }

    /** Until it has slid in, in real time. */
    private static void rest() {
        long[] since = new long[1];
        s.step("slides in", () -> since[0] = net.minecraft.Util.getMillis(), () -> net.minecraft.Util.getMillis() - since[0] > 900);
    }

    private static Rect2i area() {
        return TradescopeNeoForgeClient.message(MC.screen).orElse(null);
    }

    /** On the screen, wherever the window is. */
    private static void to(int x, int y) {
        int left = 0, top = 0;
        if (MC.screen instanceof com.drehverschluss.tradescope.client.screen.ItemWindow<?> window) {
            left = (int) Mods.get(window, "left");
            top = (int) Mods.get(window, "top");
        } else if (MC.screen instanceof AbstractContainerScreen<?> window) {
            left = window.getGuiLeft();
            top = window.getGuiTop();
        }
        move(x - left, y - top);
    }

    private static void cross() {
        Rect2i area = area();
        to(area.getX() + area.getWidth() - 10, area.getY() + 10);
    }

    private static void inventory() {
        s.step("the inventory", () -> MC.setScreen(new InventoryScreen(MC.player)), () -> MC.screen instanceof InventoryScreen);
        s.pause(8);
    }

    private static void close() {
        s.step("close", () -> { if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null);
        s.pause(4);
    }

    // ---------------------------------------------------------------- how they look

    private static void looks(String name) {
        show(name + "sale", () -> sale(1, 0, Items.DIAMOND_SWORD, 1, "Sam", 1, false, money(Items.EMERALD, 24)));
        show(name + "empty", () -> sale(1, 0, Items.DIAMOND_SWORD, 1, "Sam", 1, true, money(Items.EMERALD, 24)));
        show(name + "five", () -> sale(5, 0, Items.GOLDEN_APPLE, 5, "Sam", 3, false, money(Items.EMERALD, 40)));
        show(name + "bought", () -> sale(0, 1, Items.BOW, 1, "Alex", 1, false, money(Items.EMERALD, -10)));
        show(name + "barter", () -> sale(1, 0, Items.NETHERITE_PICKAXE, 1, "SomebodyWithName", 1, false, money(Items.EMERALD, 24), money(Items.GOLD_INGOT, 16)));
        show(name + "away", () -> message(new StallMessages.Away(12, 0, 96, 3), 1, problem(Kind.SOLD_OUT, Items.DIAMOND_SWORD, ""), problem(Kind.SOLD_OUT, Items.BOW, ""), problem(Kind.SOLD_OUT, Items.BREAD, "")));
        s.step("small after some seconds", 9_000, () -> {}, () -> StallToasts.state().equals("small"));
        s.pause(6);
        shot(name + "small");
        inventory();
        s.act("above the inventory", () -> s.check("large again: " + area(), area() != null && (MC.getWindow().getGuiScaledHeight() < 250 || area().getWidth() == StallToasts.WIDTH)));
        shot(name + "inventory");
        s.act("on the x", StallToastClientTests::cross);
        s.pause(3);
        shot(name + "cross");
        s.act("held item stays", () -> s.check("nothing in the hand", MC.player.containerMenu.getCarried().isEmpty()));
        s.act("click", () -> { cross(); click(0); });
        s.pause(3);
        s.act("gone", () -> s.same("the message", StallToasts.state() + " " + area(), "nothing null"));
        close();
        show(name + "problems", () -> message(null, 1, problem(Kind.SOLD_OUT, Items.DIAMOND_SWORD, ""), problem(Kind.SOLD_OUT, Items.BOW, "")));
        show(name + "several", () -> message(null, 2, problem(Kind.SOLD_OUT, Items.DIAMOND_SWORD, "120, 64, -300"), problem(Kind.ROW_HALTED, Items.BOW, "-45, 70, 12"), problem(Kind.STALL_FULL, Items.AIR, "-45, 70, 12")));
        inventory();
        s.act("on the message", () -> { Rect2i area = area(); to(area.getX() + 20, area.getY() + 12); });
        s.pause(3);
        shot(name + "hint");
        close();
        show(name + "full", () -> message(null, 1, problem(Kind.STALL_FULL, Items.AIR, "")));
        s.act("a toast of the game", () -> { TestClient.keepsToasts = true; StallToasts.clear(); SystemToast.add(MC.getToasts(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal("Advancement"), Component.literal("comes as always")); });
        rest();
        s.act("and one of ours", () -> sale(1, 0, Items.DIAMOND_SWORD, 1, "Sam", 1, false, money(Items.EMERALD, 24)));
        rest();
        shot(name + "game_toast");
        s.act("the game is first", () -> { s.check("the toast of the game is there", !((java.util.BitSet) Mods.get(MC.getToasts(), "occupiedSlots")).isEmpty()); TestClient.keepsToasts = false; });
        s.act("off", () -> { ClientConfig.STALL_MESSAGES.set(StallToasts.Mode.OFF); StallToasts.clear(); sale(1, 0, Items.BOW, 1, "Sam", 1, false); message(new StallMessages.Away(1, 0, 1, 0), 1); });
        s.pause(4);
        s.act("nothing", () -> s.same("off", StallToasts.state(), "nothing"));
        s.act("summary", () -> { ClientConfig.STALL_MESSAGES.set(StallToasts.Mode.SUMMARY); StallToasts.clear(); sale(1, 0, Items.BOW, 1, "Sam", 1, false); message(null, 1, problem(Kind.SOLD_OUT, Items.BOW, "")); });
        s.act("only the summary", () -> { s.same("no single message", StallToasts.state(), "nothing"); message(new StallMessages.Away(1, 0, 1, 0), 1); s.same("the summary", StallToasts.state(), "large"); });
        s.act("back", () -> { ClientConfig.STALL_MESSAGES.set(StallToasts.Mode.ALL); ClientConfig.STYLE.set("tradescope:vanilla"); StallToasts.clear(); });
    }

    /** Beside the list of another mod, in different windows and sizes. Whatever list it is, no item of it lies below the message. */
    private static void beside(String name) {
        s.act("a message", () -> message(null, 1, problem(Kind.SOLD_OUT, Items.DIAMOND_SWORD, ""), problem(Kind.SOLD_OUT, Items.BOW, "")));
        for (int[] size : new int[][] {{940, 480, 2}, {1280, 720, 2}, {1280, 720, 3}, {1280, 960, 4}, {640, 480, 2}}) {
            String at = size[0] + "x" + size[1] + "_" + size[2];
            s.act("size", () -> { if (MC.screen != null) MC.screen.onClose(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), size[0], size[1]); });
            s.pause(15);
            s.act("scale", () -> { MC.options.guiScale().set(size[2]); MC.resizeDisplay(); });
            s.pause(5);
            for (String window : Mods.loaded("gearscope") ? new String[] {"gearscope", "chest"} : new String[] {"inventory", "creative", "chest"}) {
                onServer("mode", player -> {
                    player.setGameMode(window.equals("creative") ? GameType.CREATIVE : GameType.SURVIVAL);
                    if (window.equals("chest")) player.openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, who) -> net.minecraft.world.inventory.ChestMenu.sixRows(id, inventory), Component.literal("Chest")));
                });
                s.pause(12);
                if (window.equals("gearscope")) s.act("Gearscope", () -> net.neoforged.neoforge.network.PacketDistributor.sendToServer((net.minecraft.network.protocol.common.custom.CustomPacketPayload) Mods.create("com.drehverschluss.gearscope.network.OpenGearscopePayload")));
                else if (!window.equals("chest")) s.act("window", () -> MC.setScreen(window.equals("creative") ? new CreativeModeInventoryScreen(MC.player, MC.player.connection.enabledFeatures(), true) : new InventoryScreen(MC.player)));
                s.step("open", () -> {}, () -> MC.screen instanceof AbstractContainerScreen<?>);
                s.pause(20);
                s.act("no item below it", () -> {
                    Rect2i area = area();
                    s.check(at + " " + window + ": a message", area != null);
                    if (area == null) return;
                    int found = 0;
                    for (int x = area.getX() + 2; x < area.getX() + area.getWidth(); x += 6) for (int y = area.getY() + 2; y < area.getY() + area.getHeight(); y += 6) if (!listed(x, y).isEmpty()) found++;
                    s.same(at + " " + window + ": items of the list below the message at " + area.getX() + ", " + area.getY() + " " + area.getWidth(), found, 0);
                });
                s.act("away with the mouse", () -> to(MC.getWindow().getGuiScaledWidth() / 2, 2));
                s.pause(2);
                shot(name + at + "_" + window);
                s.act("the small box opens below the mouse", () -> {
                    Rect2i area = area();
                    s.same(at + " " + window + ": is there room for all of it?", area.getWidth() == StallToasts.WIDTH || area.getWidth() == StallToasts.SMALL, true);
                    if (area.getWidth() == StallToasts.SMALL) to(area.getX() + 8, area.getY() + 8);
                });
                s.pause(3);
                s.act("opened", () -> { if (area().getWidth() == StallToasts.SMALL) s.check(at + " " + window + ": opened", (boolean) Mods.get(StallToasts.class, "opened")); });
                if (window.equals("chest") && size[0] == 640) {
                    shot(name + "opened");
                    s.act("the x of the opened one", () -> { to(MC.getWindow().getGuiScaledWidth() - 12, 12); click(0); });
                    s.pause(3);
                    s.act("clicked away", () -> s.same("the message", StallToasts.state(), "nothing"));
                }
                s.step("close", () -> { if (MC.screen != null) MC.screen.onClose(); }, () -> MC.screen == null);
            }
        }
    }

    private static ItemStack listed(int x, int y) {
        to(x, y);
        for (Object list : (List<?>) Mods.get(com.drehverschluss.tradescope.client.items.ItemLists.class, "LISTS")) {
            Object stack = Mods.call(list, "at", (double) x, (double) y);
            if (stack instanceof ItemStack item && !item.isEmpty()) return item;
        }
        return ItemStack.EMPTY;
    }

    // ---------------------------------------------------------------- the first page of the settings

    /** The messages can be turned off without looking for them, every text fits, and the styles are still there on the smallest screen. */
    private static void settings() {
        net.minecraft.locale.Language[] before = new net.minecraft.locale.Language[1];
        s.act("small", () -> { before[0] = net.minecraft.locale.Language.getInstance(); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 640, 480); });
        s.pause(20);
        for (String language : new String[] {"en_us", "de_de"}) {
            s.act("language", () -> net.minecraft.locale.Language.inject(net.minecraft.client.resources.language.ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)));
            s.step("settings", () -> MC.setScreen(new com.drehverschluss.tradescope.client.screen.SettingsScreen(null)), () -> MC.screen instanceof com.drehverschluss.tradescope.client.screen.SettingsScreen);
            for (StallToasts.Mode mode : new StallToasts.Mode[] {StallToasts.Mode.SUMMARY, StallToasts.Mode.OFF, StallToasts.Mode.ALL}) {
                s.act("next", () -> { var button = buttons().get(4); button.onClick(button.getX() + 3, button.getY() + 3); s.same("chosen", ClientConfig.STALL_MESSAGES.get(), mode); fits(language); });
                if (mode == StallToasts.Mode.SUMMARY) shot("toast_settings_" + language);
            }
            s.act("sound", () -> { var button = buttons().get(5); button.onClick(button.getX() + 3, button.getY() + 3); s.same("off", ClientConfig.STALL_MESSAGE_SOUND.get(), false); fits(language); button.onClick(button.getX() + 3, button.getY() + 3); s.same("on", ClientConfig.STALL_MESSAGE_SOUND.get(), true); });
            s.act("styles", () -> {
                var list = (net.minecraft.client.gui.components.ObjectSelectionList<?>) Mods.get(MC.screen, "list");
                s.check("more than one card is visible: " + list.getHeight(), list.getHeight() >= 72 * 3 / 2);
                s.check("nothing lies over the buttons", list.getBottom() <= buttons().getFirst().getY());
                list.setScrollAmount(list.getMaxScroll());
                s.check("the last one can be reached", list.getMaxScroll() > 0);
            });
            shot("toast_settings_end_" + language);
            s.act("names of professions", () -> { // the shop is called like its trader. German puts another ending on the name
                int seen = 0;
                var only = net.minecraft.client.resources.language.ClientLanguage.loadFrom(MC.getResourceManager(), List.of(language), false); // some mods have no German
                for (var id : net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.keySet()) {
                    String form = id.getPath().equals("fisherman") ? "shop_form.tradescope.fisher" : "shop_form." + (id.getNamespace().equals("minecraft") ? "tradescope" : id.getNamespace()) + "." + id.getPath();
                    String trader = "entity.minecraft.villager." + (id.getNamespace().equals("minecraft") ? "" : id.getNamespace() + ".") + id.getPath();
                    if (!only.has(form) || !only.has(trader)) continue;
                    seen++;
                    String name = Component.translatable(trader).getString(), shop = Component.translatable(form).getString();
                    s.check(language + ": " + shop + " of " + name, shop.contains(language.equals("de_de") ? name.substring(0, name.length() - 1) : name));
                }
                s.check(language + ": " + seen + " professions", seen >= 13);
            });
            s.act("names of all settings", () -> {
                List<String> cut = new java.util.ArrayList<>();
                int[] seen = {0};
                for (var type : new net.neoforged.fml.config.ModConfig.Type[] {net.neoforged.fml.config.ModConfig.Type.CLIENT, net.neoforged.fml.config.ModConfig.Type.SERVER}) {
                    var mod = net.neoforged.fml.ModList.get().getModContainerById(com.drehverschluss.tradescope.Constants.MOD_ID).orElseThrow();
                    var config = net.neoforged.fml.config.ModConfigs.getConfigSet(type).stream().filter(one -> one.getModId().equals(com.drehverschluss.tradescope.Constants.MOD_ID)).findFirst().orElseThrow();
                    names(new net.neoforged.neoforge.client.gui.ConfigurationScreen.ConfigurationSectionScreen(new net.neoforged.neoforge.client.gui.ConfigurationScreen(mod, null), type, config, Component.literal("Tradescope")), cut, seen);
                }
                s.check("only " + seen[0] + " settings", seen[0] > 80);
                s.same(language + ": names that are cut", cut, List.of());
            });
        }
        s.act("back", () -> { net.minecraft.locale.Language.inject(before[0]); MC.setScreen(null); GLFW.glfwSetWindowSize(MC.getWindow().getWindow(), 940, 480); });
        s.pause(20);
    }

    /** A page of the settings as NeoForge shows it, and every page behind it. A name that has no room ends with dots there. */
    private static void names(net.minecraft.client.gui.screens.Screen page, List<String> cut, int[] seen) {
        MC.setScreen(page);
        List<net.minecraft.client.gui.components.AbstractWidget> all = new java.util.ArrayList<>();
        inside(page, all);
        for (int i = 0; i < all.size(); i++) {
            var one = all.get(i);
            String text = one.getMessage().getString();
            if (one instanceof net.minecraft.client.gui.components.StringWidget && !text.isEmpty() && !text.equals("Tradescope")) {
                seen[0]++;
                if (MC.font.width(one.getMessage()) > one.getWidth()) cut.add(text);
            }
            if (!(one instanceof net.minecraft.client.gui.components.Button button) || !text.endsWith("...") || text.equals(Component.translatable("neoforge.configuration.uitext.section", Component.translatable("neoforge.configuration.uitext.sectiontext")).getString())) continue; // a list only has values
            button.onPress();
            names(MC.screen, cut, seen);
            MC.setScreen(page);
        }
    }

    private static void inside(net.minecraft.client.gui.components.events.ContainerEventHandler of, List<net.minecraft.client.gui.components.AbstractWidget> all) {
        for (var child : of.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && !(child instanceof net.minecraft.client.gui.components.AbstractSelectionList<?>)) all.add(widget);
            if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler more) inside(more, all);
        }
    }

    private static List<net.minecraft.client.gui.components.AbstractWidget> buttons() {
        return MC.screen.children().stream().filter(one -> one instanceof net.minecraft.client.gui.components.AbstractButton).map(one -> (net.minecraft.client.gui.components.AbstractWidget) one).toList();
    }

    private static void fits(String language) {
        for (var button : buttons()) if (MC.font.width(button.getMessage()) > button.getWidth() - 10 || button.getX() < 0 || button.getX() + button.getWidth() > MC.screen.width || button.getY() + button.getHeight() > MC.screen.height) s.check(language + ": \"" + button.getMessage().getString() + "\" needs " + MC.font.width(button.getMessage()) + " of " + button.getWidth(), false);
        s.same(language + ": buttons", buttons().size(), 9);
    }

    // ---------------------------------------------------------------- with a real stall

    private static void real() {
        StallClientTests.place(5, null);
        onServer("goods", player -> {
            Mods.call(StallClientTests.stall(player), "setData", StallClientTests.stall(player).look().data().withKeeper(com.drehverschluss.tradescope.stall.StallData.Keeper.OWNER));
            StallShop shop = StallClientTests.stall(player).shop();
            Mods.call(shop, "add", false, new ItemStack(Items.BREAD), 1, List.of(new ItemStack(Items.EMERALD, 3)), List.of(new ItemStack(Items.BREAD, 2)));
            Bot sam = SwapClientTests.alex == null ? new Bot(player.serverLevel(), "Sam", player.position().add(1, 0, 0)) : SwapClientTests.alex;
            SwapClientTests.alex = sam;
            player.getInventory().setItem(9, new ItemStack(Items.APPLE, 5));
            sam.set(20, new ItemStack(Items.EMERALD, 60));
        });
        buy();
        waitFor("a sale", () -> StallToasts.state().equals("sale"));
        s.pause(8);
        shot("toast_real_sale");
        buy();
        waitFor("the last one", () -> Mods.get(StallToasts.class, "sale") instanceof StallSale sale && sale.empty() && sale.sold() == 2);
        s.pause(8);
        shot("toast_real_sold_out");
        s.step("small, without another large one", 12_000, () -> s.same("only one message", StallToasts.state(), "sale"), () -> StallToasts.state().equals("small"));
        inventory();
        s.act("something is in the way below it", () -> cross());
        s.act("click", () -> click(0));
        waitFor("the server knows it", () -> server(player -> {
            Object owner = ((java.util.Map<?, ?>) Mods.get(StallNews.of(player.getServer()), "owners")).get(player.getUUID());
            return owner == null || ((java.util.Map<?, ?>) Mods.get(owner, "problems")).values().stream().allMatch(one -> (boolean) Mods.get(one, "seen"));
        }));
        s.act("nothing was dropped", () -> s.same("items on the ground", server(player -> player.serverLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6)).size()), 0));
        // An item in the hand: a click on the message does not throw it out of the window.
        onServer("filled and sold out again", player -> {
            StallShop shop = StallClientTests.stall(player).shop();
            Mods.call(shop, "hold", shop.rows().getFirst(), List.of(new ItemStack(Items.BREAD, 1)));
        });
        // The server only looks now and then. If it is sold out again before that, nothing has happened for it, and the player has seen it already.
        waitFor("the server knows that it is over", () -> server(player -> {
            Object owner = ((java.util.Map<?, ?>) Mods.get(StallNews.of(player.getServer()), "owners")).get(player.getUUID());
            return owner == null || ((java.util.Map<?, ?>) Mods.get(owner, "problems")).isEmpty();
        }));
        buy();
        waitFor("again", () -> !StallToasts.state().equals("nothing"));
        s.step("the sale is over", 9_000, () -> {}, () -> !StallToasts.state().equals("sale"));
        s.act("take an apple", () -> { var slot = MC.player.containerMenu.getSlot(9); move(slot.x + 8, slot.y + 8); click(0); });
        waitFor("in the hand", () -> !MC.player.containerMenu.getCarried().isEmpty());
        s.act("click beside the x", () -> { Rect2i area = area(); to(area.getX() + 60, area.getY() + 20); click(0); });
        s.pause(10);
        s.act("still in the hand", () -> s.check("a click on the message is for nobody else", MC.player.containerMenu.getCarried().getCount() == 5 && StallToasts.state().equals("large") | StallToasts.state().equals("small")));
        // Filled up: it goes by itself.
        onServer("filled", player -> {
            StallShop shop = StallClientTests.stall(player).shop();
            Mods.call(shop, "hold", shop.rows().getFirst(), List.of(new ItemStack(Items.BREAD, 1)));
        });
        waitFor("it is over", () -> StallToasts.state().equals("nothing"));
        close();
    }

    private static void buy() {
        onServer("Sam buys", player -> {
            Bot sam = SwapClientTests.alex;
            sam.openStall(StallClientTests.stall(player));
            StallShop.Row row = StallClientTests.stall(player).shop().rows().getFirst();
            s.same("a trade", "" + sam.stallTrade(Market.line(row, 1)), "OK");
            sam.close();
        });
    }
}
