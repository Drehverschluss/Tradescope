package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.EditorClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.VillagerProfession;

/** What the editor and the window for mystery goods say at the mouse: the stock of random goods, the mod to drag items from, what mystery goods are about, and whether something can be picked. In both languages. */
final class HintClientTests {
    private static Script s;

    private HintClientTests() {}

    static void script(Script script, String style) {
        s = script;
        Language[] before = new Language[1];
        for (String language : List.of("en_us", "de_de")) {
            String name = "hints_" + style + "_" + language + "_";
            boolean english = language.equals("en_us");
            style(style);
            s.act("language", () -> { before[0] = Language.getInstance(); Language.inject(ClientLanguage.loadFrom(MC.getResourceManager(), List.of("en_us", language), false)); });
            goods(name, english);
            picked(name, english);
            s.act("usual language", () -> Language.inject(before[0]));
        }
        style("vanilla");
    }

    private static List<Component> hint(Supplier<int[]> place) {
        List<Component> lines = (List<Component>) Mods.call(MC.screen, "fieldHint", place.get()[0], place.get()[1]);
        return lines == null ? List.of() : lines;
    }

    private static String text(List<Component> lines) {
        return String.join(" | ", lines.stream().map(Component::getString).toList());
    }

    /** The empty place for goods. */
    private static Supplier<int[]> plus() {
        return () -> {
            List<?> rows = (List<?>) Mods.call(Mods.get(MC.screen, "list"), "rows");
            for (int i = 0; i < rows.size(); i++) if (Mods.get(rows.get(i), "entry") == null && !(boolean) Mods.call(rows.get(i), "buys")) return row(i).get();
            throw new IllegalStateException("no place for goods in " + rows);
        };
    }

    private static void goods(String name, boolean english) {
        trade(1);
        s.step("close", () -> MC.player.closeContainer(), () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        onServer("librarian", player -> villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.LIBRARIAN).setLevel(1)));
        talk();
        edit();
        s.act("the stock of random goods", () -> {
            String written = Component.translatable("tradescope.editor.tiny.random_stock", 12).getString();
            Class<?> font = Mods.type("com.drehverschluss.tradescope.client.screen.TinyFont");
            s.same("the text", written, english ? "Random, stock 12" : "Zufall, Vorrat 12");
            s.check("every letter can be written", (boolean) Mods.call(font, "canWrite", written));
            for (int stock : new int[] {1, 12, 99, 128}) {
                String text = Component.translatable("tradescope.editor.tiny.random_stock", stock).getString();
                s.check("\"" + text + "\" needs " + Mods.call(font, "width", text) + " of 64", stock > 99 || (int) Mods.call(font, "width", text) <= 64);
            }
            s.check("a random book is there", EditorClientTests.pool().entries(false).stream().anyMatch(entry -> entry.kind().name().equals("ORIGINAL") && entry.limit() == 12));
        });
        at(row(0));
        shot(name + "random");
        at(plus());
        s.act("where to drag from", () -> {
            String hint = text(hint(plus())), mod = ItemLists.name();
            s.same("the mod that is there: " + hint, hint.contains(english ? "Or drag one over from " : "Oder zieh eines aus "), mod != null);
            if (mod != null) s.check("its name: " + hint, hint.contains(english ? "from " + mod + "." : "aus " + mod + " herüber."));
            s.check("no place is left open: " + hint, !hint.contains("%s"));
        });
        shot(name + "plus");
        clickAt(plus(), 0);
        s.pause(3);
        s.act("the list of mystery goods", () -> {
            List<?> options = (List<?>) Mods.call(Mods.get(MC.screen, "open"), "options");
            s.check("all of them: " + options.size(), options.size() >= 6);
            for (Object option : options) {
                String hint = text((List<Component>) Mods.call(option, "hint"));
                s.check("examples and sellers: " + hint, hint.matches(english ? "For example: [^,]+(, [^,]+){0,2} \\| (Sold by: .+|Not sold by any trader yet\\.)" : "Zum Beispiel: [^,]+(, [^,]+){0,2} \\| (Verkauft von: .+|Noch kein Händler hat sie\\.)"));
                s.check("no name in the registry: " + hint, !hint.contains("tradescope:"));
            }
        });
        Supplier<int[]> option = () -> { Object list = Mods.get(MC.screen, "open"); return new int[] {(int) Mods.get(list, "x") + 20, (int) Mods.call(list, "rowsTop") + (int) Mods.get(list, "line") + 5}; };
        at(option);
        shot(name + "list");
        s.act("F3 + H", () -> MC.options.advancedItemTooltips = true);
        s.act("the name in the registry", () -> {
            for (Object one : (List<?>) Mods.call(Mods.get(MC.screen, "open"), "options")) s.check("with F3 + H", text((List<Component>) Mods.call(one, "hint")).endsWith(" | " + Mods.call(one, "id")));
        });
        shot(name + "list_f3h");
        s.act("without", () -> { MC.options.advancedItemTooltips = false; key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE); });
        s.step("close", () -> { for (int i = 0; i < 8 && MC.screen != null; i++) MC.screen.onClose(); }, () -> MC.screen == null);
    }

    /** Can this be picked or not? Green and red, and what a click does. */
    private static void picked(String name, boolean english) {
        s.step("close", () -> { if (MC.player.containerMenu != MC.player.inventoryMenu) MC.player.closeContainer(); }, () -> MC.screen == null && server(player -> player.containerMenu == player.inventoryMenu));
        for (String goods : List.of("tradescope:weapon", "tradescope:book")) {
            String part = name + goods.substring(goods.indexOf(':') + 1);
            onServer("in the hand", player -> {
                villager.discard();
                player.getInventory().clearContent();
                player.getInventory().selected = 0;
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket(0));
                player.getInventory().setItem(0, MysteryFiles.find(goods).closed(goods, List.of()));
            });
            waitFor("it has arrived", () -> Mystery.isMystery(MC.player.getMainHandItem()) && goods.equals(MC.player.getMainHandItem().get(Mystery.DATA).goods()) && MC.player.isCreative() && ghosts() == null);
            s.act("look up", () -> MC.player.setXRot(-80));
            s.pause(3);
            s.act("right click", () -> MC.gameMode.useItem(MC.player, InteractionHand.MAIN_HAND));
            waitFor("window", () -> MC.screen instanceof MysteryScreen && Mods.get(MC.screen, "waiting") == null);
            boolean book = goods.endsWith("book");
            Supplier<int[]> cell = book ? () -> new int[] {40, 41} : () -> {
                List<com.drehverschluss.tradescope.client.editor.MysteryDraft.Item> items = ((com.drehverschluss.tradescope.client.editor.MysteryDraft) Mods.get(MC.screen, "draft")).items();
                int sword = 0; // on as it comes, wooden tools are off
                while (items.get(sword).choice().thing().item().value() != net.minecraft.world.item.Items.DIAMOND_SWORD) sword++;
                return new int[] {8 + 7 + sword % 4 * 18 + 9, 35 + sword / 4 * 18 + 9};
            };
            for (boolean on : new boolean[] {true, false}) {
                at(cell);
                s.act("the hint", () -> {
                    List<Component> lines = hint(cell);
                    String all = text(lines), state = english ? on ? "Can be picked" : "Disabled" : on ? "Kann gezogen werden" : "Ausgeschaltet", click = english ? on ? "Click to disable" : "Click to enable" : on ? "Klick: ausschalten" : "Klick: einschalten";
                    s.check(state + " and what a click does: " + all, all.contains(" | " + state + " | " + click));
                    Component line = lines.stream().filter(one -> one.getString().equals(state)).findFirst().orElse(Component.empty()), below = lines.stream().filter(one -> one.getString().equals(click)).findFirst().orElse(Component.empty());
                    s.same("the colors", line.getStyle().getColor() + " " + below.getStyle().getColor(), net.minecraft.network.chat.TextColor.fromLegacyFormat(on ? ChatFormatting.GREEN : ChatFormatting.RED) + " " + net.minecraft.network.chat.TextColor.fromLegacyFormat(ChatFormatting.GRAY));
                });
                shot(part + (on ? "_on" : "_off"));
                if (on) clickAt(cell, 0);
            }
            if (!book) s.act("the heading beside a number with three digits", () -> {
                String heading = Component.translatable("tradescope.mystery.window.inside").getString();
                s.same("the heading", heading, english ? "Pool" : "Inhalt");
                for (String count : List.of("104 / 109", "888 / 888")) s.check(heading + " and " + count, MC.font.width(heading) <= 86 - MC.font.width(count));
            });
            s.step("close it", () -> Mods.call(MC.screen, "close"), () -> MC.screen == null);
        }
    }
}
