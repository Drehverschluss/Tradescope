package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.mojang.brigadier.ParseResults;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

/** Every command of the wiki and the docs once, by an operator in creative mode who looks at an own shop. A line of the page Commands without an example here fails. */
final class WikiTests {
    private WikiTests() {}

    static void register() {
        TestList.add("wiki1_commands", WikiTests::commands);
    }

    /** What stands in the table, and how somebody types it. */
    private static final Map<String, List<String>> TYPED = new LinkedHashMap<>();

    private static void typed(String line, String... commands) {
        TYPED.put(line, List.of(commands));
    }

    static {
        typed("export <trader>", "export minecraft:farmer", "export tradescope:gambler");
        typed("export all", "export all");
        typed("check", "check");
        typed("lists scan", "lists scan");
        typed("traders", "traders");
        typed("traders spawn <trader>", "traders spawn tradescope:gambler");
        typed("traders egg <trader> [player]", "traders egg tradescope:gambler", "traders egg tradescope:gambler Bot1");
        typed("gambler", "gambler");
        typed("gambler spawn", "gambler spawn");
        typed("mystery give <players> <goods> [count]", "mystery give @p tradescope:weapon", "mystery give Bot1 tradescope:book 64");
        typed("mystery test <goods> [count]", "mystery test tradescope:weapon", "mystery test tradescope:armor 5000");
        typed("shop tier <1 to 5>", "shop tier 3", "shop tier 4 HERE");
        typed("shop form <form>", "shop form tradescope:farmer");
        typed("shop light <auto, on or off>", "shop light on", "shop light off", "shop light auto");
        typed("shop keeper <nobody, owner or merchant>", "shop keeper nobody", "shop keeper merchant", "shop keeper owner");
        typed("shop text reset", "shop text reset");
        typed("shop turn <left or right>", "shop turn left", "shop turn right");
        typed("shop give <form> <1 to 5>", "shop give tradescope:farmer 2");
        typed("shops get <player>", "shops get Bot1");
        typed("shops add <player> <number>", "shops add Bot1 2", "shops add Bot1 -1");
        typed("shops set <player> <number>", "shops set Bot1 3");
        typed("shops reset <player>", "shops reset Bot1");
        typed("shops release all", "shops release all");
        typed("shops release all confirm", "shops release all confirm");
        typed("market edit <name>", "market edit Harbor Market");
        typed("market done", "market done");
        typed("market list", "market list");
        typed("market remove <name>", "market remove Harbor Market");
        typed("market evict", "market evict");
        typed("skin list [player]", "skin list", "skin list Bot1");
        typed("skin unlock <player> <skin>", "skin unlock Bot1 tradescope:wither");
        typed("skin lock <player> <skin>", "skin lock Bot1 tradescope:wither");
        typed("skin condition <skin> ...", "skin condition tradescope:wither always", "skin condition tradescope:wither command", "skin condition tradescope:wither advancement minecraft:end/kill_dragon", "skin condition tradescope:wither kill minecraft:zombie 100",
            "skin condition tradescope:wither kill minecraft:wither", "skin condition tradescope:wither custom minecraft:play_time 10h", "skin condition tradescope:wither reset");
        typed("skin import [model] [name]", "skin import", "skin import amethyst my_pack:amethyst");
        typed("skin pack", "skin pack");
        typed("values show", "values show");
        typed("values generate", "values generate");
        typed("limits show <player>", "limits show Bot1");
        typed("limits reset <player or all>", "limits reset Bot1", "limits reset all");
        typed("village", "village");
        typed("purse get <player>", "purse get Bot1");
        typed("purse add <player> <amount>", "purse add Bot1 50", "purse add @p 50");
        typed("purse take <player> <amount>", "purse take Bot1 20");
        typed("purse set <player> <amount>", "purse set Bot1 700");
        typed("sale start <trader or all> [percent] [days] [here]", "sale start all", "sale start minecraft:farmer 30 2 here", "sale start minecraft:farmer 30", "sale start all 25 3");
        typed("sale stop [trader or all] [here]", "sale stop minecraft:farmer here", "sale stop all", "sale stop");
        typed("sale show", "sale show");
        typed("sale regular <player> <days> [trader]", "sale regular Bot1 3", "sale regular Bot1 2 minecraft:farmer");
        typed("shop remove", "shop remove", "shop give tradescope:market 5");
        typed("collect"); // only there when something waits for the player, see the tests x2_ and x3_
    }

    private static TreeSet<String> page() {
        Path wiki = net.neoforged.fml.loading.FMLPaths.GAMEDIR.get().resolve("../../../../Tradescope.wiki/Commands.md").normalize();
        TreeSet<String> lines = new TreeSet<>();
        try {
            Matcher rows = Pattern.compile("(?m)^\\| `([^`]+)` \\|").matcher(Files.readString(wiki));
            while (rows.find()) lines.add(rows.group(1));
        } catch (IOException e) {
            TestMod.LOG.warn("[SKIPPED] wiki1: the wiki is not beside the project, {}", wiki);
            return new TreeSet<>(TYPED.keySet());
        }
        return lines;
    }

    private static void commands(Scene scene) {
        same(new TreeSet<>(TYPED.keySet()), page(), "the lines of the page Commands");
        net.minecraft.server.MinecraftServer server = scene.level.getServer();
        // The server for tests knows no names, a real one remembers everybody who was there
        var services = (net.minecraft.server.Services) Mods.get(server, "services");
        var names = new net.minecraft.server.players.GameProfileCache((wanted, answer) -> {}, new java.io.File("usercache_test.json"));
        Mods.set(server, net.minecraft.server.MinecraftServer.class, "services", new net.minecraft.server.Services(services.sessionService(), services.servicesKeySet(), services.profileRepository(), names));
        LimitTests.on(scene);
        com.drehverschluss.tradescope.config.ServerConfig.CURRENCY.set(com.drehverschluss.tradescope.config.ServerConfig.Money.AUTOMATIC);
        CoinTests.preset(com.drehverschluss.tradescope.config.ServerConfig.Preset.RPG);
        CoinTests.restart(scene.level.getServer());
        List<String> report = new ArrayList<>(), wrong = new ArrayList<>();
        java.util.Set<String> before = com.drehverschluss.tradescope.test.Files.all().keySet();
        try {
            Bot bot = scene.bot();
            bot.player().setGameMode(GameType.CREATIVE);
            names.add(bot.player().getGameProfile());
            server.getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(bot.player().getGameProfile(), 4, false));
            com.drehverschluss.tradescope.config.ServerConfig.BUY_FOUND_ITEMS.set(com.drehverschluss.tradescope.config.ServerConfig.Extra.ON);
            SaleTests.oldVillage(scene, 1, 0);
            scene.villager();
            var main = StallTests.floor(scene.level, scene.origin.offset(0, 0, 6));
            com.drehverschluss.tradescope.stall.Stalls.place(scene.level, main, net.minecraft.core.Direction.NORTH, com.drehverschluss.tradescope.stall.StallData.NEW.withTier(5).withOwner(bot.player().getGameProfile()));
            for (var line : TYPED.entrySet()) for (String command : line.getValue()) {
                bot.player().getInventory().clearContent();
                bot.player().setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
                bot.player().teleportTo(scene.level, main.getX() + 0.5, main.getY(), main.getZ() - 2.5, 0, 15);
                bot.player().setYHeadRot(0);
                bot.player().setYBodyRot(0);
                String text = "tradescope " + command.replace("HERE", main.getX() + " " + main.getY() + " " + main.getZ());
                CommandSourceStack source = bot.player().createCommandSourceStack().withPermission(4);
                var dispatcher = scene.level.getServer().getCommands().getDispatcher();
                ParseResults<CommandSourceStack> parsed = dispatcher.parse(text, source);
                if (parsed.getReader().canRead() || !parsed.getExceptions().isEmpty() && parsed.getContext().getCommand() == null) {
                    wrong.add(text + ": " + parsed.getExceptions().values() + ", not understood from \"" + parsed.getReader().getRemaining() + "\"");
                    continue;
                }
                bot.read();
                int heard = bot.client.messages.size();
                scene.level.getServer().getCommands().performPrefixedCommand(source, text);
                bot.read();
                List<String> answers = new ArrayList<>();
                for (Component message : bot.client.messages.subList(Math.min(heard, bot.client.messages.size()), bot.client.messages.size())) {
                    if (message.getContents() instanceof TranslatableContents content && (content.getKey().startsWith("command.unknown") || content.getKey().equals("command.failed") || content.getKey().startsWith("argument."))) wrong.add(text + ": " + message.getString());
                    answers.add(message.getString());
                }
                report.add(text + " -> " + String.join(" | ", answers));
                if (answers.isEmpty()) check(command.startsWith("shop give") && bot.player().getInventory().contains(stack -> stack.is(com.drehverschluss.tradescope.stall.Stalls.item)), text + ": no answer at all");
            }
        } finally {
            Mods.set(server, net.minecraft.server.MinecraftServer.class, "services", services);
            com.drehverschluss.tradescope.config.ServerConfig.BUY_FOUND_ITEMS.set(com.drehverschluss.tradescope.config.ServerConfig.Extra.AUTOMATIC);
            SkinRuleTests.rulesAll(server, null);
            LimitTests.off(scene);
            CoinTests.off(scene.level.getServer());
            var folder = com.drehverschluss.tradescope.test.Files.folder();
            for (String file : com.drehverschluss.tradescope.test.Files.all().keySet()) if (!before.contains(file)) folder.resolve(file).toFile().delete();
            scene.level.getServer().getCommands().performPrefixedCommand(scene.level.getServer().createCommandSourceStack().withSuppressedOutput(), "reload");
        }
        for (String line : report) TestMod.LOG.info("[INFO] wiki: {}", line.length() > 330 ? line.substring(0, 330) + "..." : line);
        check(wrong.isEmpty(), "wrong commands: " + wrong);
    }
}
