package com.drehverschluss.tradescope.trader;

import com.google.gson.JsonArray;
import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryGoods;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.sale.Sales;
import com.drehverschluss.tradescope.server.Reroll;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * The trader files in use. They are in {@code config/tradescope/traders} and in data packs
 * ({@code data/<namespace>/tradescope/traders}); for the same trader the config folder wins. They only change on the server thread.
 */
public final class TraderFiles {
    private static final String FOLDER = "tradescope/traders";
    private static final int PROBLEMS_IN_CHAT = 3;

    private record Active(TraderFile file, Map<String, TraderEntry> entries) {}

    /** Read from other threads too: villagers of a structure get their offers while the world is generated. */
    private static volatile Map<ResourceLocation, Active> active = Map.of();
    /** What Tradescope has for merchants of the game itself, only with coins. */
    private static volatile Map<ResourceLocation, TraderFile> base = Map.of();
    /** A file could not be read at all, so nobody knows which trader it was for. */
    private static volatile boolean unreadable;
    /** Changes whenever other files apply. Every merchant remembers the one its offers were checked with. */
    private static volatile int revision = 1;
    /** The files of this world were read before, so there is something to compare them with. */
    private static boolean running;

    private TraderFiles() {}

    public static Path folder() {
        return Services.PLATFORM.configFolder().resolve(FOLDER);
    }

    /**
     * Reads all files and uses them from now on: at the start of the server, after /reload and whenever something has changed the
     * files. Offers that exist already get their new prices and limits, open trade windows show them at once.
     */
    public static Report apply(MinecraftServer server) {
        Report report = new Report();
        OriginalOffers.forget();
        VillagerApi.prepare(server.registryAccess());
        boolean[] broken = new boolean[1];
        Map<ResourceLocation, Active> next = new HashMap<>();
        read(server, config(report, broken), report, next, "");
        List<Source> packs = dataPacks(server, report, broken);
        read(server, packs.stream().filter(source -> !isBase(source.json())).toList(), report, next, "data pack file ");
        base = bases(server, packs);
        base.forEach((trader, own) -> {
            Active used = next.get(trader);
            TraderFile file = used == null ? own : used.file().with(own);
            if (used == null || file != used.file()) next.put(trader, new Active(file, file.entries()));
        });
        for (Active used : next.values()) {
            if (!isOwn(used.file().raw()) && !isBase(used.file().raw())) { // nobody has written it, so nobody needs to hear about it
                report.files++;
                report.entries += used.entries().size();
            }
            checkOriginals(server, used, report);
        }
        Map<String, MysteryGoods> mysteries = new HashMap<>();
        for (Active used : next.values()) checkMysteries(used, mysteries, report);
        MysteryFiles.setEntries(mysteries);
        Map<ResourceLocation, Active> before = active;
        active = Map.copyOf(next);
        if (running) for (ResourceLocation trader : Stream.concat(before.keySet().stream(), next.keySet().stream()).distinct().toList())
            RollOrders.note(server, trader, before.containsKey(trader) ? before.get(trader).file() : null, file(trader));
        running = true;
        unreadable = broken[0];
        revision++;
        Sales.changed();
        log(report);
        for (ServerPlayer player : server.getPlayerList().getPlayers())
            if (player.containerMenu instanceof MerchantMenu menu && menu.trader instanceof Gambler gambler && gambler.refreshOffers()) Reroll.shown(player, menu); // a request from before does not count any more
        OfferLocks.refreshOpenMenus(server);
        return report;
    }

    /** After the server has stopped: the next world may have other data packs. */
    public static void clear() {
        active = Map.of();
        base = Map.of();
        running = false;
        unreadable = false;
        revision++;
        OriginalOffers.forget();
        OfferLocks.clear();
    }

    // ---------------------------------------------------------------- reading

    /** How a file in the config folder is called in messages. */
    static String shown(Path path) {
        return "config/" + FOLDER + "/" + folder().relativize(path).toString().replace('\\', '/');
    }

    record Source(String name, JsonElement json) {}

    private static List<Source> config(Report report, boolean[] broken) {
        List<Source> sources = new ArrayList<>();
        if (!Files.isDirectory(folder())) return sources;
        try (Stream<Path> files = Files.walk(folder())) {
            for (Path path : files.filter(file -> file.toString().endsWith(".json")).sorted().toList()) parse(shown(path), () -> Files.newBufferedReader(path), report, broken, sources);
        } catch (IOException e) {
            report.problem("config/" + FOLDER, "", new Message("cannot_read", "cannot be read: %s", e));
        }
        return sources;
    }

    static List<Source> dataPacks(MinecraftServer server, Report report, boolean[] broken) {
        List<Source> sources = new ArrayList<>();
        FileToIdConverter.json(FOLDER).listMatchingResources(server.getResourceManager()).entrySet().stream().sorted(Map.Entry.comparingByKey())
            .forEach(file -> parse("data/" + file.getKey().getNamespace() + "/" + file.getKey().getPath(), file.getValue()::openAsReader, report, broken, sources));
        return sources;
    }

    private interface Opener {
        Reader open() throws IOException;
    }

    private static void parse(String name, Opener opener, Report report, boolean[] broken, List<Source> sources) {
        try (Reader reader = opener.open()) {
            reader.mark(1);
            if (reader.read() != '\uFEFF') reader.reset(); // some editors put an invisible sign at the start
            sources.add(new Source(name, JsonParser.parseReader(reader)));
        } catch (IOException | JsonParseException e) {
            broken[0] = true;
            report.problem(name, "", noJson(e));
        }
    }

    static Message noJson(Exception e) {
        return new Message("json", "is no valid JSON, the whole file is left out: %s", (e.getCause() == null ? e : e.getCause()).getMessage());
    }

    private static void read(MinecraftServer server, List<Source> sources, Report report, Map<ResourceLocation, Active> next, String kind) {
        for (Source source : sources) {
            TraderFile file = null;
            Report to = isOwn(source.json()) ? new Report() : report; // it has goods for mods that are not there, and nobody needs to hear about that
            try {
                file = new TraderFileReader(source.name(), server.registryAccess(), id -> server.getAdvancements().get(id) != null, to).read(source.json());
            } catch (RuntimeException e) { // nothing known does this, but a file must never stop the server
                Constants.LOG.error("Cannot read {}", source.name(), e);
                report.problem(source.name(), "", new Message("cannot_read", "cannot be read: %s", e));
            }
            if (file == null) continue;
            Active other = next.get(file.trader());
            if (other != null) {
                if (kind.isEmpty() || !other.file().source().startsWith("config/")) report.problem(source.name(), "trader", new Message("file_twice", "%s has a file already, %s is used", file.trader(), other.file().source()));
                else Constants.LOG.info("{}: {} is used, {}{} is not", file.trader(), other.file().source(), kind, source.name());
            } else if (!file.isUsable()) {
                if (!report.isOnlySkipped(source.name())) report.problem(source.name(), "", new Message("nothing_left", "nothing to trade is left, %s keeps the normal offers", file.trader()));
            } else {
                next.put(file.trader(), new Active(file, file.entries()));
            }
        }
    }

    /** The file of the gambler just as it comes with Tradescope, and not one of a pack at the same place. */
    private static boolean isOwn(JsonElement file) {
        return isShipped(file, Gambler.ID.toString(), "gambler");
    }

    private static boolean isShipped(@Nullable JsonElement file, String trader, String name) {
        if (!(file instanceof JsonObject json) || !json.has("trader") || !json.get("trader").toString().equals('"' + trader + '"')) return false;
        try (InputStream stream = TraderFiles.class.getResourceAsStream("/data/" + Constants.MOD_ID + "/" + FOLDER + "/" + name + ".json")) {
            return stream != null && JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).equals(file);
        } catch (IOException | JsonParseException e) {
            return false;
        }
    }

    /** What Tradescope has for a merchant of the game itself. It is no file anybody has to know about, and it only adds something. */
    static boolean isBase(@Nullable JsonElement file) {
        return isShipped(file, "minecraft:cleric", "cleric");
    }

    private static Map<ResourceLocation, TraderFile> bases(MinecraftServer server, List<Source> packs) {
        Map<ResourceLocation, TraderFile> bases = new HashMap<>();
        for (Source source : packs) {
            if (!isBase(source.json())) continue;
            TraderFile file = new TraderFileReader(source.name(), server.registryAccess(), id -> true, new Report()).read(source.json());
            if (file != null && !file.standing().isEmpty()) bases.put(file.trader(), new TraderFile(file.source(), file.trader(), true, Map.of(), Map.of(), true, file.standing(), false, file.raw()));
        }
        return Map.copyOf(bases);
    }

    /** Is there a file for this merchant that somebody has written? */
    static boolean isWritten(@Nullable TraderFile file) {
        return file != null && file != base.get(file.trader());
    }

    /** Puts what Tradescope has for a merchant itself into a file that has all of its offers. */
    static void addBase(ResourceLocation trader, JsonObject levels) {
        TraderFile own = base.get(trader);
        if (own != null) own.standing().forEach((level, entries) -> {
            if (!(levels.get(level) instanceof JsonObject pool)) return;
            for (TraderEntry entry : entries) {
                String side = entry.buys() ? "buys" : "sells";
                if (!pool.has(side)) pool.add(side, new JsonArray());
                pool.getAsJsonArray(side).add(entry.raw().deepCopy());
            }
        });
    }

    /** Offers of the game and other mods can be gone after an update. They are looked up again for every roll, this is only the message. */
    private static void checkOriginals(MinecraftServer server, Active used, Report report) {
        for (TraderEntry entry : used.entries().values()) {
            if (entry.goods() instanceof TraderEntry.Goods.Original original && OriginalOffers.find(used.file().trader(), server.getWorldData().enabledFeatures(), original.key()).isEmpty()) {
                report.problem(used.file().source(), entry.id(), new Message("no_original", "%s has no original offer \"%s\" (any more), the entry is skipped", used.file().trader(), original.key()));
            }
        }
    }

    /** Mystery goods with a content of their own are known by their entry. Whatever has nothing in it is not sold. */
    private static void checkMysteries(Active used, Map<String, MysteryGoods> all, Report report) {
        for (TraderEntry entry : used.entries().values()) {
            if (!(entry.goods() instanceof TraderEntry.Goods.Hidden hidden) || hidden.goods() == null) continue;
            if (hidden.template() == null) all.put(entry.mysteryId(used.file().trader()), hidden.goods());
            if (hidden.goods().isEmpty()) report.problem(used.file().source(), entry.id(), new Message("mystery_empty", "there is nothing in these mystery goods, nobody sells them"));
        }
    }

    // ---------------------------------------------------------------- messages

    private static void log(Report report) {
        report.skipped().forEach((mod, files) -> Constants.LOG.info("{} is not there, entries with it are skipped in {}", mod, String.join(", ", files)));
        report.problems().forEach(problem -> Constants.LOG.warn("Trader file {}", problem));
        if (!report.isEmpty()) Constants.LOG.info("Trader files: {} in use with {} entries, {} problems", report.files(), report.entries(), report.problems().size());
    }

    /** A short summary for everyone who may change something about it. */
    public static void tell(MinecraftServer server, Report report) {
        if (report.isEmpty()) return;
        List<Component> lines = new ArrayList<>();
        int problems = report.problems().size();
        lines.add(message("files.summary", "Tradescope: %s trader files with %s entries, %s problems.", report.files(), report.entries(), problems)
            .withStyle(problems == 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        report.problems().stream().limit(PROBLEMS_IN_CHAT).forEach(problem -> lines.add(Component.literal("- " + problem).withStyle(ChatFormatting.GRAY)));
        if (problems > PROBLEMS_IN_CHAT) lines.add(message("files.more", "%s more in the log.", problems - PROBLEMS_IN_CHAT).withStyle(ChatFormatting.GRAY));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) if (player.hasPermissions(2)) lines.forEach(player::sendSystemMessage);
    }

    /** Also readable for clients without Tradescope. */
    static MutableComponent message(String key, String english, Object... args) {
        return Component.translatableWithFallback("tradescope." + key, english, args);
    }

    // ---------------------------------------------------------------- in use

    /** Traders whose file has these mystery goods. */
    public static List<ResourceLocation> sellers(ResourceLocation mystery) {
        return active.values().stream().filter(one -> one.entries().values().stream().anyMatch(entry -> entry.goods() instanceof TraderEntry.Goods.Hidden hidden && mystery.equals(hidden.template()))).map(one -> one.file().trader()).sorted().toList();
    }

    public static int revision() {
        return revision;
    }

    /** The file that applies to a trader, null if there is none. */
    @Nullable
    public static TraderFile file(@Nullable ResourceLocation trader) {
        Active found = trader == null ? null : active.get(trader);
        return found == null ? null : found.file();
    }

    /** Everybody who has a file. */
    static Set<ResourceLocation> traders() {
        return active.keySet();
    }

    @Nullable
    static TraderEntry entry(Merchant merchant, OfferMark mark) {
        ResourceLocation trader = Traders.idOf(merchant);
        Active found = trader == null ? null : active.get(trader);
        return found == null ? null : found.entries().get(mark.entry());
    }

    /** How many trades a day the file sets for this offer, null if it says nothing. */
    @Nullable
    public static Integer perDay(Merchant merchant, MerchantOffer offer) {
        OfferMark mark = active.isEmpty() ? null : OfferMark.of(offer);
        TraderEntry entry = mark == null ? null : entry(merchant, mark);
        return entry == null ? null : entry.perDay();
    }

    /** How many emeralds the file gives the trader for each player and day, null if it says nothing. */
    @Nullable
    public static Integer funds(Merchant merchant, int level) {
        TraderFile file = active.isEmpty() ? null : file(Traders.idOf(merchant));
        return file == null ? null : file.funds().getOrDefault(level, file.funds().get(0));
    }

    /** Can anything of this merchant be on sale? */
    public static boolean canHaveSales(Merchant merchant) {
        TraderFile file = active.isEmpty() ? null : file(Traders.idOf(merchant));
        return file == null || file.sales();
    }

    /** Can this offer be on sale? */
    public static boolean canBeOnSale(Merchant merchant, MerchantOffer offer) {
        OfferMark mark = active.isEmpty() ? null : OfferMark.of(offer);
        TraderEntry entry = mark == null ? null : entry(merchant, mark);
        return entry == null || entry.sale();
    }

    /** Is an entry missing for another reason than that somebody has taken it out? Its file has a mistake, or is gone as a whole. */
    static boolean isUnknown(Merchant merchant) {
        TraderFile file = file(Traders.idOf(merchant));
        return !isWritten(file) || file.damaged();
    }

    /** Nobody has a file for this merchant, and none was left out because of a mistake. */
    static boolean isGone(Merchant merchant) {
        return !isWritten(file(Traders.idOf(merchant))) && !unreadable;
    }
}
