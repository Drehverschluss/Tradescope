package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.ClientInput.*;
import static com.drehverschluss.tradescope.test.ClientTests.*;
import static com.drehverschluss.tradescope.test.EditorClientTests.*;
import static com.drehverschluss.tradescope.test.TestClient.MC;

import com.drehverschluss.tradescope.client.TagNames;
import com.drehverschluss.tradescope.client.screen.Veil;
import com.drehverschluss.tradescope.client.style.Style;
import com.drehverschluss.tradescope.client.style.StyleSprite;
import com.drehverschluss.tradescope.client.style.Styles;
import com.drehverschluss.tradescope.config.ClientConfig;
import com.drehverschluss.tradescope.wanted.Wanted;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.tags.TagKey;

/**
 * Every style looks the same with every resource pack: all windows in all styles, without a pack, with one that paints over the whole interface of the game, and with every real
 * one in libs/test-packs. Items and texts are left out, everything else has to be the same, pixel by pixel.
 */
public final class StylePackTests {
    /** No items, no texts and one color behind the window, see BareGraphicsMixin. */
    public static boolean bare;
    private static final String LOUD = "loud";
    private static final List<String> STYLES = List.of("vanilla", "ashen", "hudscope");
    private static final Map<String, int[]> WITHOUT = new LinkedHashMap<>();
    /** The largest height every sprite was drawn with. */
    private static final Map<ResourceLocation, Integer> HEIGHTS = new java.util.HashMap<>();
    private static Script s;

    private StylePackTests() {}

    static void script(Script script) {
        s = script;
        EditorClientTests.use(script);
        choice();
        parts();
        s.act("packs", StylePackTests::prepare);
        List<String> packs = new ArrayList<>(List.of("", LOUD));
        packs.addAll(real());
        for (String pack : packs) {
            use(pack);
            windows(pack);
        }
        use("");
        s.act("no edges in the middle", StylePackTests::even);
        for (String style : STYLES) belowLists(style);
        style("vanilla");
    }

    // ---------------------------------------------------------------- the choice and the parts

    private static void choice() {
        s.act("the choice", () -> {
            String before = ClientConfig.STYLE.get();
            s.same("at first", ClientConfig.STYLE.getDefault(), "tradescope:vanilla");
            for (String[] one : new String[][] {{"automatic", "vanilla"}, {"tradescope:ashen", "ashen"}, {"tradescope:hudscope", "hudscope"}, {"nobody:knows", "vanilla"}, {"not an id !", "vanilla"}}) {
                ClientConfig.STYLE.set(one[0]);
                s.same("chosen " + one[0], Styles.active().id().getPath(), one[1]);
            }
            ClientConfig.STYLE.set(before);
            s.same("a tag without a name of the game", TagNames.of(Wanted.name(TagKey.create(Registries.ITEM, ResourceLocation.withDefaultNamespace("head_armor")))).getString(), "Helmets");
        });
    }

    /** No part of a style ever comes from the pictures a resource pack can replace. */
    private static void parts() {
        s.act("parts", () -> {
            for (Style style : Styles.all()) for (StyleSprite part : StyleSprite.values()) {
                ResourceLocation sprite = style.sprite(part);
                if (sprite == null && style.id().getPath().equals("hudscope") && part == StyleSprite.SLOT) continue; // its background has them already
                String own = style.id().getPath().equals("vanilla") ? "game/" : "style/" + style.id().getPath() + "/";
                boolean fine = sprite != null && sprite.getNamespace().equals("tradescope") && (sprite.getPath().startsWith(own) || sprite.getPath().startsWith("icon/") || List.of("toast", "tag", "tag_empty").contains(sprite.getPath())) && !MC.getGuiSprites().getSprite(sprite).contents().name().getPath().equals("missingno");
                if (!fine) s.check(style.id() + " " + part.key() + " is " + sprite, false);
            }
            s.check("a button of the game keeps its edges", MC.getGuiSprites().getSpriteScaling(MC.getGuiSprites().getSprite(ResourceLocation.parse("tradescope:game/widget/button"))) instanceof GuiSpriteScaling.NineSlice slice && slice.width() == 200);
        });
    }

    public static void drawn(ResourceLocation sprite, int height) {
        HEIGHTS.merge(sprite, height, Math::max);
    }

    /** The middle of a nine-slice picture is repeated: whatever changes in it from left to right is an edge in every wider field, and from top to bottom in every higher one. */
    private static void even() {
        int[] looked = new int[1];
        MC.getResourceManager().listResources("textures/gui/sprites/style", id -> id.getNamespace().equals("tradescope") && id.getPath().endsWith(".png")).forEach((id, file) -> {
            ResourceLocation sprite = id.withPath(id.getPath().substring("textures/gui/sprites/".length(), id.getPath().length() - 4));
            if (!(MC.getGuiSprites().getSpriteScaling(MC.getGuiSprites().getSprite(sprite)) instanceof GuiSpriteScaling.NineSlice slice)) return;
            looked[0]++;
            var border = slice.border();
            try (InputStream in = file.open(); NativeImage image = NativeImage.read(in)) {
                int right = image.getWidth() - border.right(), bottom = image.getHeight() - border.bottom(), edges = 0, height = HEIGHTS.getOrDefault(sprite, 0);
                for (int y = 0; y < image.getHeight(); y++) for (int x = border.left() + 1; x < right; x++) if (image.getPixelRGBA(x, y) != image.getPixelRGBA(border.left(), y)) edges++;
                if (height > image.getHeight()) for (int x = 0; x < image.getWidth(); x++) for (int y = border.top() + 1; y < bottom; y++) if (image.getPixelRGBA(x, y) != image.getPixelRGBA(x, border.top())) edges++;
                s.same(sprite.getPath() + ", " + image.getHeight() + " high, drawn up to " + height + ", other pixels in the middle", edges, 0);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        s.check("nine-slice pictures: " + looked[0], looked[0] >= 18);
    }

    /** With the mouse on an open list everything around it looks as if the mouse was not there at all. */
    private static void belowLists(String style) {
        style(style);
        trade(1, "farmer", "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ], 'buys': [ { 'item': 'minecraft:diamond_sword', 'price': 1 } ] } } }");
        edit();
        clickAt(row(2), 0);
        clickAt(() -> new int[] {157, 110}, 0);
        for (String list : new String[] {"groups", "names", "pictures", "templates"}) {
            clickAt(list.equals("groups") ? () -> new int[] {220, 40} : list.equals("names") ? ConditionClientTests.line("values", 240) : list.equals("templates") ? ConditionClientTests.TEMPLATES : ConditionClientTests.SAMPLE, 0);
            int[][] rect = new int[1][];
            int[][] without = new int[1][];
            s.act("bare", () -> { bare = true; Veil.clear(); });
            at(() -> new int[] {-60, 3});
            s.pause(3);
            s.act("open", () -> {
                Object page = Mods.get(MC.screen, "page"), open = Mods.get(page, "open");
                s.check(list + " are open in " + style, list.equals("pictures") ? (boolean) Mods.get(page, "picker") : open != null);
                rect[0] = list.equals("pictures") ? new int[] {112, 51, 106, 73} : new int[] {(int) Mods.get(open, "x"), (int) Mods.get(open, "y"), (int) Mods.get(open, "width"), (int) Mods.call(open, "height")};
                without[0] = pixels();
            });
            int[] others = new int[1], places = new int[1];
            for (int i = 0; i < 12; i++) {
                int part = i;
                at(() -> new int[] {rect[0][0] + 1 + part % 3 * (rect[0][2] - 3) / 2, rect[0][1] + 1 + part / 3 * (rect[0][3] - 3) / 3});
                s.act("around", () -> {
                    double gui = MC.getWindow().getGuiScale();
                    if (((com.drehverschluss.tradescope.client.screen.ItemWindow<?>) MC.screen).shownItemAt(MC.mouseHandler.xpos() / gui, MC.mouseHandler.ypos() / gui).isPresent()) s.check("no item under the list for tooltips and other mods", false);
                    int[] now = pixels();
                    int width = MC.getWindow().getWidth(), scale = (int) MC.getWindow().getGuiScale(), left = ((int) Mods.get(MC.screen, "left") + rect[0][0]) * scale, top = ((int) Mods.get(MC.screen, "top") + rect[0][1]) * scale;
                    for (int p = 0; p < now.length; p++) {
                        int x = p % width, y = p / width;
                        if (now[p] != without[0][p] && !(x >= left && x < left + rect[0][2] * scale && y >= top && y < top + rect[0][3] * scale)) others[0]++;
                    }
                    places[0]++;
                });
            }
            s.act("nothing", () -> { s.same(list + " in " + style + ", mouse at " + places[0] + " places of the list, other pixels around it", others[0], 0); bare = false; Veil.clear(); });
            s.act("escape", () -> key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE));
        }
    }

    private static int[] pixels() {
        try (NativeImage image = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            return image.getPixelsRGBA();
        }
    }

    // ---------------------------------------------------------------- the packs

    private static Path folder() {
        return MC.getResourcePackDirectory();
    }

    /** From the folder with the jars for tests, nothing of it is in the repository. */
    private static List<String> real() {
        Path from = MC.gameDirectory.toPath().toAbsolutePath().normalize();
        while (from != null && !Files.isDirectory(from.resolve("libs/test-packs"))) from = from.getParent();
        if (from == null) return List.of();
        try (var files = Files.list(from.resolve("libs/test-packs"))) {
            List<String> names = new ArrayList<>();
            for (Path file : files.filter(one -> one.toString().endsWith(".zip")).sorted().toList()) {
                Files.createDirectories(folder());
                Files.copy(file, folder().resolve(file.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                names.add(file.getFileName().toString());
            }
            return names;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Another color and another way to stretch it for every single picture of the interface. */
    private static void prepare() {
        try {
            Path pack = folder().resolve(LOUD);
            Files.createDirectories(pack);
            Files.writeString(pack.resolve("pack.mcmeta"), "{\"pack\": {\"pack_format\": 34, \"description\": \"loud\"}}");
            int[] count = new int[1];
            MC.getVanillaPackResources().listResources(PackType.CLIENT_RESOURCES, "minecraft", "textures/gui", (id, file) -> paint(pack.resolve("assets/minecraft").resolve(id.getPath()), file, count));
            s.check("pictures painted over: " + count[0], count[0] > 300);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void paint(Path to, IoSupplier<InputStream> from, int[] count) {
        if (!to.toString().endsWith(".png")) return;
        try (InputStream in = from.get(); NativeImage image = NativeImage.read(in)) {
            for (int x = 0; x < image.getWidth(); x++) for (int y = 0; y < image.getHeight(); y++) image.setPixelRGBA(x, y, (x + y) % 2 == 0 ? 0xFFFF00FF : 0xFF00FF00);
            Files.createDirectories(to.getParent());
            image.writeToFile(to);
            Files.writeString(Path.of(to + ".mcmeta"), "{\"gui\": {\"scaling\": {\"type\": \"stretch\"}}}");
            count[0]++;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void use(String pack) {
        s.step("no window", () -> { if (MC.player.containerMenu != MC.player.inventoryMenu) MC.player.closeContainer(); else if (MC.screen != null) MC.setScreen(null); }, () -> MC.screen == null);
        boolean[] done = new boolean[1];
        s.step("resource pack " + pack, 120_000, () -> {
            var packs = MC.getResourcePackRepository();
            packs.reload();
            List<String> selected = new ArrayList<>(packs.getSelectedIds());
            selected.removeIf(id -> id.startsWith("file/"));
            if (!pack.isEmpty()) selected.add("file/" + pack);
            packs.setSelected(selected);
            MC.reloadResourcePacks().thenRun(() -> done[0] = true);
        }, () -> done[0] && MC.getOverlay() == null);
        s.pause(20);
        s.act("used", () -> {
            long from = MC.getResourceManager().listResources("textures/gui", id -> id.getNamespace().equals("minecraft")).values().stream().filter(one -> one.sourcePackId().equals("file/" + pack)).count();
            s.check("pictures of the interface from \"" + pack + "\": " + from, pack.isEmpty() ? from == 0 : from > 0);
        });
    }

    // ---------------------------------------------------------------- the windows

    private static void windows(String pack) {
        String farmer = "{ 'trader': 'minecraft:farmer', 'levels': { '1': { 'sells': [ { 'item': 'minecraft:bread', 'price': 1 } ], 'buys': [ { 'item': 'minecraft:diamond_sword', 'price': 1 } ] } } }";
        trade(1, "farmer", farmer);
        all(pack, "trade");
        edit();
        all(pack, "editor");
        s.act("question", () -> Mods.call(MC.screen, "askRestore"));
        all(pack, "question");
        s.act("no question", () -> Mods.call(MC.screen, "closeDialog"));
        clickAt(row(2), 0);
        clickAt(() -> new int[] {157, 110}, 0);
        all(pack, "conditions");
        clickAt(() -> new int[] {220, 40}, 0);
        all(pack, "list of groups");
        s.act("escape", () -> key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE));
        clickAt(ConditionClientTests.SAMPLE, 0);
        all(pack, "list of pictures");
        s.act("escape", () -> key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE));
        StallClientTests.with(s);
        StallClientTests.place(3, null);
        onServer("no villager, a face comes from the pack", player -> player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.npc.Villager.class, new net.minecraft.world.phys.AABB(player.blockPosition()).inflate(20)).forEach(net.minecraft.world.entity.Entity::discard));
        s.pause(20);
        StallClientTests.open();
        all(pack, "empty stall");
        s.step("closed", () -> MC.player.closeContainer(), () -> MC.screen == null);
        StallClientTests.sellMyself();
        all(pack, "stall");
        StallClientTests.press(StallClientTests.SET_UP);
        all(pack, "stall, set up");
        s.step("no stall", () -> MC.player.closeContainer(), () -> MC.screen == null);
        Mods.set(SwapClientTests.class, SwapClientTests.class, "s", s);
        SwapClientTests.open();
        all(pack, "swap");
    }

    /** The same window in all styles, compared with how it looks without a resource pack. */
    private static void all(String pack, String window) {
        for (String style : STYLES) {
            style(style);
            at(AWAY);
            String name = "pack_" + (pack.isEmpty() ? "none" : pack.replaceAll("\\W.*", "")) + "_" + window.replaceAll("\\W+", "_") + "_" + style;
            if (List.of("trade", "conditions", "list of groups", "list of pictures", "stall").contains(window)) shot(name);
            s.act("bare", () -> { bare = true; Veil.clear(); });
            s.pause(5);
            s.act("compare", () -> {
                try (NativeImage image = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
                    int[] now = image.getPixelsRGBA(), before = pack.isEmpty() ? null : WITHOUT.get(window + style);
                    if (before == null) {
                        WITHOUT.put(window + style, now);
                        s.check(window + " in " + style + " is not empty", java.util.Arrays.stream(now).distinct().limit(5).count() == 5);
                    } else {
                        int others = 0;
                        for (int i = 0; i < now.length; i++) if (now[i] != before[i]) others++;
                        s.same(window + " in " + style + " with " + pack + ", other pixels", others, 0);
                        if (others > 0) {
                            image.writeToFile(MC.gameDirectory.toPath().resolve("screenshots/bare_" + name + ".png"));
                            for (int i = 0; i < now.length; i++) image.setPixelRGBA(i % image.getWidth(), i / image.getWidth(), now[i] == before[i] ? 0xFF000000 : before[i]);
                            image.writeToFile(MC.gameDirectory.toPath().resolve("screenshots/bare_" + name + "_before.png"));
                        }
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            s.act("with everything", () -> { bare = false; Veil.clear(); });
        }
    }
}
