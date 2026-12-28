package com.drehverschluss.tradescope.trader;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.gambler.Gambler;
import com.drehverschluss.tradescope.limit.MerchantFunds;
import com.drehverschluss.tradescope.platform.SafeFiles;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trader.OriginalOffers.Original;
import com.drehverschluss.tradescope.trader.TraderFileReader.Rejected;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;

/**
 * Trader files for the editor: finds the one that counts, checks a draft with the same reader that reads the files, keeps a
 * copy of what it replaces and uses the new file at once. Always works with the files as they are on the disk right now, someone may
 * have changed them with a text editor. Whoever calls this has checked that the player may do it.
 */
public final class EditorFiles {
    /** Deeper than any real item, but not deep enough to overflow anything that walks through it. */
    private static final int MAX_DEPTH = 100;

    private EditorFiles() {}

    public enum Kind {
        OPENED, SAVED, RESTORED, ROLLED,
        /** Someone else has changed the file. The answer has the new {@link EditorFile#base}. */
        CHANGED,
        /** Something that cannot be read would be lost. Has to be confirmed. */
        BROKEN,
        REFUSED
    }

    /**
     * @param message    what there is to say, for the player
     * @param file       the present state, missing if nothing about it matters
     * @param rollNeeded the merchant only shows the changes after a roll
     * @param others     levels or groups that all other merchants of this kind only show after a roll as well. An empty list: only those whose offers do not come from the file
     *                   any more. Nothing if nobody needs it, or if this player may not do that
     */
    public record Result(Kind kind, Optional<Component> message, Optional<EditorFile> file, boolean rollNeeded, Optional<List<String>> others) {
        public Result(Kind kind, Optional<Component> message, Optional<EditorFile> file, boolean rollNeeded) {
            this(kind, message, file, rollNeeded, Optional.empty());
        }

        public static Result refused(Component why) {
            return new Result(Kind.REFUSED, Optional.of(why), Optional.empty(), false);
        }
    }

    /** Can the editor handle this merchant? Its normal offers have to be known, and it has to be possible to roll new ones. */
    public static boolean isSupported(Merchant merchant) {
        ResourceLocation trader = Traders.idOf(merchant);
        return trader != null && (merchant instanceof AbstractVillager || merchant instanceof Rerollable) && Traders.isKnown(trader);
    }

    // ---------------------------------------------------------------- finding the file

    /**
     * @param target  where to save
     * @param present what is at the target now, null if there is nothing
     * @param source  the file in use, empty if there is none
     * @param json    its content, null if it is no JSON object
     * @param read    what the reader makes of it
     * @param base    see {@link EditorFile#base}
     */
    private record Found(Path target, @Nullable byte[] present, String source, boolean dataPack, @Nullable JsonObject json, @Nullable Reading read, @Nullable Message unreadable, String base) {
        /** Everything in it that is wrong. */
        List<Rejected> rejected() {
            return read == null ? List.of() : read.rejected;
        }
    }

    private record Reading(@Nullable TraderFile file, List<Rejected> rejected, Report report) {
        boolean usable() {
            return file != null && file.isUsable();
        }
    }

    private static Reading read(ServerPlayer player, String source, JsonElement json) {
        Report report = new Report();
        TraderFileReader reader = new TraderFileReader(source, player.registryAccess(), id -> player.server.getAdvancements().get(id) != null, report);
        return new Reading(reader.read(json), reader.rejected(), report);
    }

    /** One file in the config folder that is for this trader, or was meant to be. */
    private record Candidate(Path path, byte[] bytes, @Nullable JsonObject json, @Nullable Reading read, @Nullable Message unreadable) {
        /** Why it is not used, null if it only says nothing. */
        @Nullable
        Message problem() {
            return unreadable != null || read == null || read.report.details().isEmpty() ? unreadable : read.report.details().getFirst().message();
        }
    }

    private static List<Candidate> candidates(ServerPlayer player, ResourceLocation trader) throws IOException {
        List<Candidate> found = new ArrayList<>();
        if (!Files.isDirectory(TraderFiles.folder())) return found;
        String name = trader.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE) ? "(" + trader.getNamespace() + ":)?" + Pattern.quote(trader.getPath()) : Pattern.quote(trader.toString());
        Pattern meant = Pattern.compile("\"trader\"\\s*:\\s*\"" + name + "\"");
        List<Path> paths;
        try (Stream<Path> files = Files.walk(TraderFiles.folder())) {
            paths = files.filter(file -> file.toString().endsWith(".json")).sorted().toList();
        }
        for (Path path : paths) {
            byte[] bytes = Files.readAllBytes(path);
            String text = text(bytes);
            try {
                if (JsonParser.parseString(text) instanceof JsonObject json) {
                    if (json.get("trader") instanceof JsonPrimitive id && trader.equals(ResourceLocation.tryParse(id.getAsString()))) found.add(new Candidate(path, bytes, json, read(player, TraderFiles.shown(path), json), null));
                } else if (path.equals(usual(trader))) found.add(new Candidate(path, bytes, null, null, new Message("no_object", "expected { ... } around everything")));
            } catch (JsonParseException e) {
                if (meant.matcher(text).find() || path.equals(usual(trader))) found.add(new Candidate(path, bytes, null, null, TraderFiles.noJson(e)));
            }
        }
        return found;
    }

    private static String text(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text; // some editors put an invisible sign at the start
    }

    static String fileName(ResourceLocation trader) {
        return trader.toString().replace(':', '_').replace('/', '_');
    }

    private static Path usual(ResourceLocation trader) {
        return TraderFiles.folder().resolve(fileName(trader) + ".json");
    }

    /** The usual name, or with a number if a file for another trader has it. */
    private static Path free(ResourceLocation trader) {
        Path path = usual(trader);
        for (int n = 2; Files.exists(path); n++) path = path.resolveSibling(fileName(trader) + "_" + n + ".json");
        return path;
    }

    /** The same choice as {@link TraderFiles#apply}: the first usable file in the config folder, then the data packs. */
    private static Found find(ServerPlayer player, ResourceLocation trader) throws IOException {
        List<Candidate> candidates = candidates(player, trader);
        Candidate used = candidates.stream().filter(candidate -> candidate.read != null && candidate.read.usable()).findFirst().orElse(null);
        Candidate broken = candidates.stream().findFirst().orElse(null);
        if (used == null) {
            for (TraderFiles.Source source : TraderFiles.dataPacks(player.server, new Report(), new boolean[1])) {
                if (!(source.json() instanceof JsonObject json) || !(json.get("trader") instanceof JsonPrimitive id) || !trader.equals(ResourceLocation.tryParse(id.getAsString())) || TraderFiles.isBase(json)) continue;
                Reading read = read(player, source.name(), json);
                if (!read.usable()) continue;
                return new Found(broken == null ? free(trader) : broken.path, broken == null ? null : broken.bytes, source.name(), true, json, read, broken == null ? null : broken.problem(),
                    sum(source.name(), json.toString().getBytes(StandardCharsets.UTF_8), broken));
            }
            used = broken;
        }
        if (used == null) return new Found(free(trader), null, "", false, null, null, null, sum("", new byte[0], null));
        return new Found(used.path, used.bytes, TraderFiles.shown(used.path), false, used.json, used.read, used.unreadable, sum(TraderFiles.shown(used.path), used.bytes, null));
    }

    private static String sum(String source, byte[] content, @Nullable Candidate replaced) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            digest.update((source + "\n" + (replaced == null ? "" : replaced.path) + "\n").getBytes(StandardCharsets.UTF_8));
            digest.update(content);
            if (replaced != null) digest.update(replaced.bytes);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------- opening

    private static Component say(String key, String english, Object... args) {
        return TraderFiles.message("editor.answer." + key, english, args);
    }

    private static Result failed(Exception e, ResourceLocation trader) {
        Constants.LOG.error("The editor cannot read or write the file of {}", trader, e);
        return Result.refused(say("failed", "The file could not be read or written, see the log of the server."));
    }

    public static Result open(ServerPlayer player, ResourceLocation trader) {
        try {
            return describe(player, trader, Kind.OPENED, null, false, false);
        } catch (IOException | RuntimeException e) {
            return failed(e, trader);
        }
    }

    private static Result describe(ServerPlayer player, ResourceLocation trader, Kind kind, @Nullable Component message, boolean rollNeeded, boolean others) throws IOException {
        Found found = find(player, trader);
        String json = found.json == null ? "" : found.json.toString();
        if (json.length() > EditorFile.MAX_SIZE) return Result.refused(say("too_large", "This file is too large for the editor. Change it with a text editor."));
        TraderExport.Seen seen = new TraderExport.Seen();
        JsonObject normal = normal(player, trader, found.json, seen);
        Set<String> keys = new HashSet<>();
        if (found.json != null) originals(found.json, keys);
        originals(normal, keys);
        Message wrong = found.unreadable != null ? found.unreadable : found.rejected().isEmpty() ? null : found.rejected().getFirst().message();
        if (wrong == null && found.read != null && found.read.file == null && !found.read.report.details().isEmpty()) wrong = found.read.report.details().getFirst().message();
        return new Result(kind, Optional.ofNullable(message), Optional.of(new EditorFile(trader, found.source, found.dataPack, found.base, json, normal.toString(), samples(player, trader, keys),
            Optional.ofNullable(wrong).map(Message::component), found.source.isEmpty() ? Optional.ofNullable(seen.warning).map(Message::component) : Optional.empty(), daily(trader), funds(trader))), rollNeeded,
            (rollNeeded || others) && mayRollEverybody(player) ? Optional.of(RollOrders.changed(player.server, trader)) : Optional.empty());
    }

    private static Optional<EditorFile.Daily> daily(ResourceLocation trader) {
        return Services.CONFIG.limitsTrades() ? Optional.of(Traders.isOwn(trader) ? new EditorFile.Daily(1, 1, false) : new EditorFile.Daily(Services.CONFIG.buyPerDay(), Services.CONFIG.sellPerDay(), !Traders.isProfession(trader))) : Optional.empty();
    }

    private static List<Integer> funds(ResourceLocation trader) {
        if (!Services.CONFIG.hasFunds()) return List.of();
        return Traders.hasLevels(trader) ? IntStream.rangeClosed(VillagerData.MIN_VILLAGER_LEVEL, VillagerData.MAX_VILLAGER_LEVEL).mapToObj(MerchantFunds::usual).toList() : List.of(MerchantFunds.usual(0));
    }

    /** What the trader offers without a file, as far as the file says nothing about it. */
    private static JsonObject normal(ServerPlayer player, ResourceLocation trader, @Nullable JsonObject file, TraderExport.Seen seen) {
        JsonObject none = new JsonObject();
        if (file != null && file.get("mode") instanceof JsonPrimitive mode && mode.getAsString().equals("add")) return none;
        if (file != null && !Traders.hasLevels(trader) && Stream.of("groups", "sells", "buys").anyMatch(file::has)) return none; // without levels a file is about everything, or only about the funds
        JsonObject all = TraderExport.create(player, trader, seen);
        if (all == null) return none;
        if (all.get("levels") instanceof JsonObject levels) TraderFiles.addBase(trader, levels);
        if (file != null && file.get("levels") instanceof JsonObject levels) for (String level : levels.keySet()) if (levels.get(level) instanceof JsonObject) all.getAsJsonObject("levels").remove(level);
        return all;
    }

    /** That is more than the editor: it takes offers away from every player of the server. */
    public static boolean mayRollEverybody(ServerPlayer player) {
        return player.hasPermissions(2);
    }

    private static void originals(JsonElement json, Set<String> keys) {
        if (json instanceof JsonArray array) array.forEach(value -> originals(value, keys));
        if (!(json instanceof JsonObject object)) return;
        if (object.get("original") instanceof JsonPrimitive key && key.isString()) keys.add(key.getAsString());
        object.entrySet().forEach(entry -> originals(entry.getValue(), keys));
    }

    private static Map<String, EditorFile.Sample> samples(ServerPlayer player, ResourceLocation trader, Set<String> keys) {
        Map<String, EditorFile.Sample> samples = new HashMap<>();
        if (keys.isEmpty()) return samples;
        OriginalOffers.pools(trader, player.level().enabledFeatures()).forEach((name, pool) -> {
            pool.all().filter(original -> keys.contains(original.key())).forEach(original -> samples.put(original.key(), sample(player, trader, name, original)));
        });
        return samples;
    }

    private static EditorFile.Sample sample(ServerPlayer player, ResourceLocation trader, String pool, Original original) {
        List<MerchantOffer> offers = TraderExport.samples(player, trader, Traders.isProfession(trader) ? Integer.parseInt(pool) : 1, original);
        if (MapSearch.isMap(original)) return new EditorFile.Sample(new ItemStack(Items.FILLED_MAP), new ItemStack(Items.COMPASS), 0, 0, 0);
        if (offers.isEmpty()) return new EditorFile.Sample(ItemStack.EMPTY, ItemStack.EMPTY, 0, 0, 0);
        MerchantOffer first = offers.getFirst();
        boolean wanted = first.getResult().is(Items.EMERALD) && !first.getBaseCostA().is(Items.EMERALD);
        int[] prices = offers.stream().mapToInt(offer -> wanted ? offer.getResult().getCount() : emeralds(offer.getBaseCostA()) + emeralds(offer.getCostB())).toArray();
        ItemStack extra = Stream.of(first.getBaseCostA(), first.getCostB()).skip(wanted ? 1 : 0).filter(cost -> !cost.isEmpty() && !cost.is(Items.EMERALD)).findFirst().orElse(ItemStack.EMPTY);
        return new EditorFile.Sample((wanted ? first.getBaseCostA() : first.getResult()).copy(), extra.copy(), Arrays.stream(prices).min().orElse(0), Arrays.stream(prices).max().orElse(0), first.getMaxUses());
    }

    private static int emeralds(ItemStack stack) {
        return stack.is(Items.EMERALD) ? stack.getCount() : 0;
    }

    // ---------------------------------------------------------------- saving

    /**
     * @param base      what the draft was made from
     * @param confirmed the player knows that parts nobody can read will be gone
     * @param draft     the new file as JSON text
     */
    public static Result save(ServerPlayer player, Merchant merchant, ResourceLocation trader, String base, boolean confirmed, byte[] draft) {
        try {
            JsonObject json = parse(draft);
            if (json == null) return Result.refused(say("no_draft", "The draft cannot be read. Nothing was saved."));
            if (!(json.get("trader") instanceof JsonPrimitive id) || !trader.equals(ResourceLocation.tryParse(id.getAsString()))) return Result.refused(say("other_trader", "This draft is for another trader. Nothing was saved."));
            Found found = find(player, trader);
            if (!found.base.equals(base)) return describe(player, trader, Kind.CHANGED, null, false, false);

            Reading read = read(player, "draft", json);
            for (Rejected rejected : read.rejected) {
                if (found.rejected().stream().noneMatch(known -> known.json().equals(rejected.json()))) return invalid(new Report.Problem("", rejected.place(), rejected.message()));
            }
            if (read.file == null) return invalid(read.report.details().isEmpty() ? null : read.report.details().getFirst());
            if (!read.file.isUsable()) return Result.refused(say("nothing_left", "At least one thing has to be left to trade. Nothing was saved."));
            boolean lost = found.unreadable != null || found.read != null && found.read.file == null || found.rejected().stream().anyMatch(known -> !contains(json, known.json()));
            if (lost && !confirmed) return new Result(Kind.BROKEN, Optional.empty(), Optional.empty(), false);

            TraderFile before = TraderFiles.file(trader);
            if (found.dataPack || !json.equals(found.json)) write(trader, found, json);
            TraderFiles.apply(player.server);
            return describe(player, trader, Kind.SAVED, found.dataPack ? say("copied", "Copied from the data pack to %s, that file counts from now on.", TraderFiles.shown(found.target)) : null, rollNeeded(merchant, before, TraderFiles.file(trader)), RollOrders.differs(before, TraderFiles.file(trader)));
        } catch (IOException | RuntimeException e) {
            return failed(e, trader);
        }
    }

    private static Result invalid(@Nullable Report.Problem problem) {
        Component why = problem == null ? Component.literal("?") : problem.place().isEmpty() ? problem.message().component() : Component.literal(problem.place() + ": ").append(problem.message().component());
        return Result.refused(say("invalid", "Nothing was saved: %s", why));
    }

    /** Null if this is no JSON object of a sane size. */
    @Nullable
    public static JsonObject parse(byte[] draft) {
        if (draft.length > EditorFile.MAX_SIZE) return null;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(draft)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
        int depth = 0;
        for (int i = 0; i < text.length(); i++) { // brackets inside of texts count too, nobody has that many
            char c = text.charAt(i);
            if (c == '{' || c == '[') depth++;
            else if (c == '}' || c == ']') depth--;
            if (depth > MAX_DEPTH) return null;
        }
        try {
            JsonObject json = JsonParser.parseString(text) instanceof JsonObject object ? object : null;
            if (json != null) JsonParser.parseString(TraderFileWriter.write(json)); // for example NaN cannot be written
            return json;
        } catch (JsonParseException | IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean contains(JsonElement json, JsonElement wanted) {
        if (json.equals(wanted)) return true;
        if (json instanceof JsonArray array) return array.asList().stream().anyMatch(value -> contains(value, wanted));
        return json instanceof JsonObject object && object.asMap().values().stream().anyMatch(value -> contains(value, wanted));
    }

    private static void write(ResourceLocation trader, Found found, JsonObject json) throws IOException {
        if (found.present != null) SafeFiles.backup(backups(trader), found.present);
        SafeFiles.write(found.target, TraderFileWriter.write(json));
    }

    /** Outside of the folder with the trader files, or the copies would be read as well. */
    static Path backups(ResourceLocation trader) {
        return Services.PLATFORM.configFolder().resolve(EditorFile.FOLDER).resolve(fileName(trader));
    }

    /** Takes the files of the trader out of the config folder, so the normal offers or those of a data pack count again. */
    public static Result restore(ServerPlayer player, Merchant merchant, ResourceLocation trader, String base) {
        try {
            if (!find(player, trader).base.equals(base)) return describe(player, trader, Kind.CHANGED, null, false, false);
            TraderFile before = TraderFiles.file(trader);
            for (Candidate candidate : candidates(player, trader)) { // a second one would count otherwise
                SafeFiles.backup(backups(trader), candidate.bytes);
                Files.delete(candidate.path);
            }
            TraderFiles.apply(player.server);
            return describe(player, trader, Kind.RESTORED, null, rollNeeded(merchant, before, TraderFiles.file(trader)), RollOrders.differs(before, TraderFiles.file(trader)));
        } catch (IOException | RuntimeException e) {
            return failed(e, trader);
        }
    }

    // ---------------------------------------------------------------- does it show already?

    /** New prices and limits reach offers that came from the file at once. Everything else needs a roll. */
    private static boolean rollNeeded(Merchant merchant, @Nullable TraderFile before, @Nullable TraderFile now) {
        if (merchant instanceof Gambler && TraderOffers.isFixed(now)) return false; // he has them already
        int marked = 0;
        for (MerchantOffer offer : merchant.getOffers()) {
            OfferMark mark = OfferMark.of(offer);
            if (mark != null && TraderFiles.entry(merchant, mark) == null) return true;
            if (mark != null) marked++;
        }
        if (!drawn(merchant, before).equals(drawn(merchant, now))) return true;
        if (now == null || now.add()) return false;
        // Rolled before there was a file: these offers are nobody's entries, no new price ever reaches them.
        long levels = now.pools().keySet().stream().filter(pool -> reached(merchant, pool)).count(), all = merchant instanceof Villager || merchant instanceof Leveled ? Traders.levelOf(merchant) : levels;
        return levels > 0 && (marked == 0 || levels == all && marked < merchant.getOffers().size());
    }

    private static boolean reached(Merchant merchant, String pool) {
        return !(merchant instanceof Villager) && !(merchant instanceof Leveled) || Integer.parseInt(pool) <= Traders.levelOf(merchant);
    }

    /** What offers of this merchant are drawn from, without the values that apply at once. */
    private static List<String> drawn(Merchant merchant, @Nullable TraderFile file) {
        List<String> drawn = new ArrayList<>();
        if (file == null) return drawn;
        file.pools().forEach((name, pool) -> {
            if (!reached(merchant, name) || !(merchant instanceof Villager) && pool.all().isEmpty()) return; // a pool with nothing in it does not count
            drawn.add(file.add() + name + pool.most());
            for (TraderFile.Pool part : pool.parts()) drawn.add("" + part.chance() + part.pick() + part.pickSells() + part.pickBuys() + part.all().size());
            // Other conditions count at once, like another price.
            pool.all().forEach(entry -> drawn.add(entry.id() + (entry.goods() instanceof TraderEntry.Goods.Matching ? "" : entry.goods()) + entry.weight() + entry.kinds()));
        });
        return drawn;
    }
}
