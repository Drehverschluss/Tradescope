package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.Constants;
import com.drehverschluss.tradescope.network.stall.StallRequest;
import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallTrouble;
import com.drehverschluss.tradescope.stall.StallTrouble.Reason;
import com.drehverschluss.tradescope.stall.Stalls;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.joml.Vector3f;

/** Q: market stalls. A stall always is exactly one, 30 parts in the world or one item, and only the owner and operators take it down. */
final class StallTests {
    /** The largest and the smallest stall stand for all of them. Nothing about them is the default, so a loss would show. */
    private static final StallData RICH = StallData.NEW.withTier(5).withLight(StallData.Light.ON), SMALL = StallData.NEW.withLight(StallData.Light.OFF);
    /** Everything within this distance of the main part is cleaned up. */
    private static final int ROOM = 8;

    private StallTests() {}

    static void register() {
        TestList.add("q1_hitting_changes_nothing", StallTests::hitting);
        TestList.add("q1_one_item_by_command", StallTests::takenDown);
        TestList.add("q1_one_item_for_two_players_in_the_same_tick", StallTests::twoPlayers);
        TestList.add("q1_full_inventory", StallTests::fullInventory);
        TestList.add("q1_leftovers_can_be_cleared_away", StallTests::leftovers);
        TestList.add("q2_no_block_drops", StallTests::withoutDrops);
        TestList.add("q2_setblock_into_the_stall", scene -> command(scene, "setblock %s stone"));
        TestList.add("q2_setblock_destroy", scene -> command(scene, "setblock %s stone destroy"));
        TestList.add("q2_setblock_air", scene -> command(scene, "setblock %s air"));
        TestList.add("q2_fill_all", scene -> fill(scene, "fill %s %s stone"));
        TestList.add("q2_fill_destroy", scene -> fill(scene, "fill %s %s air destroy"));
        TestList.add("q3_explosion", StallTests::explosion);
        TestList.add("q3_wither_and_dragon", StallTests::bosses);
        TestList.add("q3_piston", StallTests::piston);
        TestList.add("q3_other_mods_must_not_move_it", StallTests::notMovable);
        TestList.add("q4_new_owner_by_placing", StallTests::newOwner);
        TestList.add("q4_machine_that_acts_like_the_owner", StallTests::machine);
        TestList.add("q5_place_and_take_down_keeps_everything", StallTests::keepsEverything);
        TestList.add("q5_placing_is_forbidden_by_another_mod", StallTests::forbidden);
        TestList.add("q5_nothing_without_a_player", StallTests::withoutPlayer);
        TestList.add("q6_in_the_way", StallTests::inTheWay);
        TestList.add("q6_makes_room", StallTests::makesRoom);
        TestList.add("q6_edges_of_the_world", StallTests::edges);
        TestList.add("q7_turning_loses_nothing", StallTests::turning);
        TestList.add("q7_turning_without_room", StallTests::turningWithoutRoom);
        TestList.add("q8_saved_and_loaded", StallTests::saved);
        TestList.add("q8_unknown_form_is_a_market", StallTests::unknownForm);
        TestList.add("q8_light", StallTests::light);
        TestList.add("q8_owner_with_another_name", StallTests::renamed);
        TestList.add("q8_figure_of_the_model", StallTests::figure);
        TestList.add("q11_commands", StallTests::commands);
        TestList.add("q11_recipe", StallTests::recipe);
        TestList.add("q12_every_form", StallTests::everyForm);
        TestList.addSlow("q9_water_flows_around", 200, StallTests::water);
        TestList.addSlow("q9_neighbor_chunk_not_loaded", 1200, StallTests::unloaded);
        for (String machine : new String[] {"drill", "piston", "roller"}) TestList.addSlowWith("create", "q10_create_" + machine, 400, helper -> CreateMachines.test(helper, machine));
    }

    // ---------------------------------------------------------------- helpers

    /** An empty place with a floor, high enough to be alone. */
    static BlockPos floor(ServerLevel level, BlockPos origin) {
        BlockPos main = origin.above(24);
        sweep(level, main);
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-ROOM, -1, -ROOM), main.offset(ROOM, -1, ROOM))) level.setBlock(pos, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        return main;
    }

    static void sweep(ServerLevel level, BlockPos main) {
        for (BlockPos pos : BlockPos.betweenClosed(main.offset(-ROOM, -2, -ROOM), main.offset(ROOM, 8, ROOM))) if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.getEntitiesOfClass(ItemEntity.class, new AABB(main).inflate(ROOM * 2)).forEach(ItemEntity::discard);
    }

    private static void with(Scene scene, Consumer<BlockPos> test) {
        BlockPos main = floor(scene.level, scene.origin);
        try {
            test.accept(main);
        } finally {
            sweep(scene.level, main);
        }
    }

    static int parts(Level level, BlockPos around) {
        int parts = 0;
        for (BlockPos pos : BlockPos.betweenClosed(around.offset(-ROOM, -2, -ROOM), around.offset(ROOM, 8, ROOM))) if (level.getBlockState(pos).is(Stalls.block)) parts++;
        return parts;
    }

    static List<ItemStack> dropped(Level level, BlockPos around) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(ROOM * 2), ItemEntity::isAlive).stream().map(ItemEntity::getItem).filter(stack -> stack.is(Stalls.item)).toList();
    }

    /** Gone completely, and exactly one item with exactly this data is left. */
    static void oneItem(Level level, BlockPos main, StallData data, String how) {
        same(parts(level, main), 0, how + ": parts left");
        List<ItemStack> items = dropped(level, main);
        same(items.stream().mapToInt(ItemStack::getCount).sum(), 1, how + ": items");
        same(items.getFirst().get(StallData.COMPONENT), data, how + ": data of the item");
        level.getEntitiesOfClass(ItemEntity.class, new AABB(main).inflate(ROOM * 2)).forEach(ItemEntity::discard);
    }

    static void standing(Level level, BlockPos main, String how) {
        same(parts(level, main), StallSpace.PARTS, how + ": parts");
        same(dropped(level, main).size(), 0, how + ": items");
    }

    private static StallData of(Bot bot) {
        return RICH.withOwner(bot.player().getGameProfile());
    }

    /** What a right click on the floor does, with every event. The player looks south. */
    static void place(Bot bot, BlockPos main, ItemStack stack) {
        ServerPlayer player = bot.player();
        player.teleportTo(player.serverLevel(), main.getX() + 0.5, main.getY(), main.getZ() - 2.5, 0, 30);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, player.level(), stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(main), Direction.UP, main.below(), false));
    }

    static void op(Bot bot) {
        bot.player().getServer().getPlayerList().getOps().add(new ServerOpListEntry(bot.player().getGameProfile(), 4, false));
    }

    static void deop(Bot bot) {
        bot.player().getServer().getPlayerList().getOps().remove(bot.player().getGameProfile());
    }

    // ---------------------------------------------------------------- all forms

    private static JsonObject resource(String path) {
        try (InputStream file = StallTests.class.getClassLoader().getResourceAsStream(path)) {
            check(file != null, path + " is missing");
            return GsonHelper.parse(new InputStreamReader(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The game has a file with the same name and adds all of them up. */
    private static String everyAtlas() {
        try {
            StringBuilder all = new StringBuilder();
            for (URL file : Collections.list(StallTests.class.getClassLoader().getResources("assets/minecraft/atlases/blocks.json"))) all.append(new String(file.openStream().readAllBytes(), StandardCharsets.UTF_8));
            for (String mod : new String[] {"morevillagers", "rogues"}) all.append(resource("assets/tradescope/tradescope/shop_pictures/" + mod + ".json").toString().replace("\":\"", "\": \""));
            return all.toString();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Every form of the mod: a name in both languages, five levels with a look, all pictures, nothing outside of its room, and it can be placed and taken away. */
    private static void everyForm(Scene scene) {
        Registry<StallForm> forms = scene.level.registryAccess().registryOrThrow(StallForm.REGISTRY);
        List<ResourceLocation> own = forms.keySet().stream().filter(form -> form.getNamespace().equals(Constants.MOD_ID) || ProfessionTests.LIGHTS.containsKey(form)).sorted().toList();
        same(own.size(), 36, "forms"); // 15 for merchants, 4 skins, 10 for More Villagers, 7 for the RPG Series
        JsonObject english = resource("assets/tradescope/lang/en_us.json"), german = resource("assets/tradescope/lang/de_de.json");
        String atlas = everyAtlas();
        for (ResourceLocation id : own) {
            String name = id.toLanguageKey("shop_form");
            boolean look = id.getNamespace().equals(Constants.MOD_ID) && !StallForm.all(scene.level.registryAccess()).contains(id);
            if (look) name = "tradescope.skin." + id.getPath();
            check(english.has(name) && german.has(name), "no name for " + id);
            same(forms.get(id).tiers().size(), StallData.TIERS, "levels of " + id);
            for (int tier = 1; tier <= StallData.TIERS; tier++) {
                String what = id + " " + tier;
                StallData data = (look ? StallData.NEW.withSkin(java.util.Optional.of(id)) : StallData.NEW.withForm(id)).withTier(tier).withLight(StallData.Light.ON);
                boolean there = StallForm.known(scene.level.registryAccess(), id).equals(id); // otherwise its mod is missing, and it cannot be placed
                StallForm.Tier size = forms.get(id).tiers().get(tier - 1);
                if (there) check(size == StallForm.tier(scene.level.registryAccess(), data), what + " shows something else");
                for (StallForm.Control control : size.controls().values()) for (List<Double> box : control.boxes()) for (int i = 0; i < 3; i++) check(box.get(i) < box.get(i + 3) && box.get(i) >= new int[] {-24, 0, -16}[i] && box.get(i + 3) <= new int[] {24, 80, 16}[i], what + ": nobody can click there: " + box);
                AABB whole = size.whole(data, Direction.NORTH).bounds();
                check(whole.minX >= -1 && whole.maxX <= 2 && whole.minY >= 0 && whole.maxY <= 5 && whole.minZ >= 0 && whole.maxZ <= 2, what + " reaches out of its room: " + whole);
                check(size.keeper().isPresent(), what + " has no place for its owner");
                check(!size.lamps().isEmpty(), what + " has no light");
                outline(resource("assets/" + id.getNamespace() + "/tradescope/shops/" + id.getPath() + "_" + tier + ".json"), size, data, what);
                looks(resource("assets/" + id.getNamespace() + "/tradescope/shops/" + id.getPath() + "_" + tier + ".json"), atlas, what);
                if (there) with(scene, main -> {
                    Stalls.place(scene.level, main, Direction.NORTH, data);
                    standing(scene.level, main, what);
                    check(shining(scene.level, main) > 0, what + " does not shine");
                    scene.level.removeBlock(main.above(2), false);
                    oneItem(scene.level, main, data, what);
                });
            }
        }
    }

    /** Every stall has its own lines, and none of them is where the model is not. */
    private static void outline(JsonObject look, StallForm.Tier size, StallData data, String what) {
        var lines = size.outline(data, Direction.NORTH);
        AABB around = lines.bounds();
        check(!lines.isEmpty() && around.getYsize() >= 0.5, what + " has no outline: " + lines);
        double[] model = {99, 99, 99, -99, -99, -99};
        for (JsonElement one : look.getAsJsonArray("elements")) {
            JsonObject cube = one.getAsJsonObject();
            if (cube.has("rotation")) continue; // the lines are straight, so they follow the straight parts
            for (int i = 0; i < 3; i++) {
                model[i] = Math.min(model[i], cube.getAsJsonArray("from").get(i).getAsDouble());
                model[i + 3] = Math.max(model[i + 3], cube.getAsJsonArray("to").get(i).getAsDouble());
            }
        }
        for (AABB box : lines.toAabbs()) check(box.minX * 16 - 8 >= model[0] - 0.01 && box.maxX * 16 - 8 <= model[3] + 0.01 && box.minY * 16 >= model[1] - 0.01 && box.maxY * 16 <= model[4] + 0.01
            && box.minZ * 16 - 16 >= model[2] - 0.01 && box.maxZ * 16 - 16 <= model[5] + 0.01, what + ": a line where the model is not, " + box);
        // Whatever stops somebody can be aimed at as well.
        for (int part = 0; part < StallSpace.PARTS; part++) check(!net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(size.shape(data, Direction.NORTH, part, false), size.shape(data, Direction.NORTH, part, true), net.minecraft.world.phys.shapes.BooleanOp.ONLY_FIRST),
            what + ": part " + part + " stops somebody, but nobody can click it");
        // Whoever clicks somebody behind the counter means the stall, but they stop nobody.
        if (size.keeper().isEmpty()) return;
        Vec3 head = size.keeper().get().add(0, 26, 0);
        for (StallData.Keeper keeper : data.skin().isPresent() ? new StallData.Keeper[] {StallData.Keeper.OWNER} : new StallData.Keeper[] {StallData.Keeper.VILLAGER, StallData.Keeper.OWNER}) for (Direction facing : Direction.Plane.HORIZONTAL) {
            StallData with = data.withKeeper(keeper);
            Vec3 at = com.drehverschluss.tradescope.stall.StallSpace.toWorld(facing, head.x, head.y, head.z);
            boolean aimed = false;
            for (int part = 0; part < StallSpace.PARTS; part++) {
                Vec3 inside = at.subtract(Vec3.atLowerCornerOf(com.drehverschluss.tradescope.stall.StallSpace.offset(facing, part)));
                aimed |= size.shape(with, facing, part, true).toAabbs().stream().anyMatch(box -> box.contains(inside));
                check(!net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(size.shape(with, facing, part, false), size.shape(data.withKeeper(StallData.Keeper.NOBODY), facing, part, false), net.minecraft.world.phys.shapes.BooleanOp.NOT_SAME), what + ": " + keeper + " stops somebody");
            }
            check(aimed, what + ": a click on " + keeper + " goes through, " + facing);
        }
    }

    /** At most two pixels of a roof may stick out. */
    private static void looks(JsonObject look, String atlas, String what) {
        for (Map.Entry<String, JsonElement> texture : look.getAsJsonObject("textures").entrySet()) {
            ResourceLocation id = ResourceLocation.parse(texture.getValue().getAsString());
            if (id.getPath().startsWith("shop/")) check(atlas.contains("\"sprite\": \"" + id + "\""), what + ": " + id + " is not in the atlas");
            else if (id.getNamespace().equals(Constants.MOD_ID)) check(StallTests.class.getClassLoader().getResource("assets/tradescope/textures/" + id.getPath() + ".png") != null, what + ": no picture " + id);
            else check(id.getPath().startsWith("block/") || id.getPath().startsWith("item/"), what + ": " + id + " would come from a resource pack");
        }
        check(!look.getAsJsonArray("elements").isEmpty(), what + " shows nothing");
        for (JsonElement one : look.getAsJsonArray("elements")) {
            JsonObject cube = one.getAsJsonObject(), turn = cube.getAsJsonObject("rotation");
            for (int corner = 0; corner < 8; corner++) {
                Vector3f point = new Vector3f(at(cube, corner & 1, 0), at(cube, corner >> 1 & 1, 1), at(cube, corner >> 2, 2));
                if (turn != null) {
                    var numbers = turn.getAsJsonArray("origin");
                    Vector3f origin = new Vector3f(numbers.get(0).getAsFloat(), numbers.get(1).getAsFloat(), numbers.get(2).getAsFloat());
                    float angle = (float) Math.toRadians(turn.get("angle").getAsFloat());
                    point.sub(origin);
                    switch (turn.get("axis").getAsString()) {
                        case "x" -> point.rotateX(angle);
                        case "y" -> point.rotateY(angle);
                        default -> point.rotateZ(angle);
                    }
                    point.add(origin);
                }
                check(Math.abs(point.x) <= 26 && point.y >= -0.1F && point.y <= 80.1F && Math.abs(point.z) <= 18, what + " reaches out of its room: " + point);
            }
        }
    }

    private static float at(JsonObject cube, int end, int axis) {
        return cube.getAsJsonArray(end == 0 ? "from" : "to").get(axis).getAsFloat();
    }

    // ---------------------------------------------------------------- one item

    /** The way a client hits a block, with every event. */
    private static void hit(Bot bot, BlockPos pos) {
        ServerPlayer player = bot.player();
        player.teleportTo(player.serverLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() - 2.5, 0, 0);
        player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, Direction.NORTH, player.level().getMaxBuildHeight(), 0);
        for (int i = 0; i < 40; i++) player.gameMode.tick();
        player.gameMode.handleBlockBreakAction(pos, ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, Direction.NORTH, player.level().getMaxBuildHeight(), 0);
        for (int i = 0; i < 40; i++) player.gameMode.tick();
        check(!player.gameMode.destroyBlock(pos), "a tool of another mod breaks it"); // without asking how hard it is
    }

    private static void hitting(Scene scene) {
        Bot owner = scene.bot(), stranger = scene.bot(), operator = scene.bot();
        op(operator);
        try {
            with(scene, main -> {
                for (StallData size : new StallData[] {RICH, SMALL}) {
                    StallData data = size.withOwner(owner.player().getGameProfile());
                    StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, data);
                    for (Bot bot : new Bot[] {owner, stranger, operator}) for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
                        bot.player().setGameMode(mode);
                        for (int part = 0; part < StallSpace.PARTS; part++) {
                            BlockPos pos = main.offset(StallSpace.offset(Direction.NORTH, part));
                            same(scene.level.getBlockState(pos).getDestroyProgress(bot.player(), scene.level, pos), 0F, "progress");
                            hit(bot, pos);
                        }
                        standing(scene.level, main, "level " + size.tier() + ", " + mode);
                        check(scene.level.getBlockEntity(main) == stall && stall.look().data().equals(data), "it is not the same stall any more");
                    }
                    run(scene, "setblock " + at(main) + " air");
                    sweepItems(scene.level, main);
                }
            });
        } finally {
            deop(operator);
        }
    }

    private static void sweepItems(Level level, BlockPos main) {
        level.getEntitiesOfClass(ItemEntity.class, new AABB(main).inflate(ROOM * 2)).forEach(ItemEntity::discard);
    }

    /** Gone completely, exactly one item in the inventories of these players, none on the ground. */
    private static void inInventory(Scene scene, BlockPos main, StallData data, String how, Bot... bots) {
        same(parts(scene.level, main), 0, how + ": parts left");
        same(dropped(scene.level, main).size(), 0, how + ": items on the ground");
        int count = 0;
        for (Bot bot : bots) for (ItemStack stack : bot.player().getInventory().items) if (stack.is(Stalls.item)) {
            count += stack.getCount();
            same(stack.get(StallData.COMPONENT), data, how + ": data of the item");
        }
        same(count, 1, how + ": items in the inventory");
    }

    private static void takenDown(Scene scene) {
        Bot bot = scene.bot(), stranger = scene.bot(), operator = scene.bot();
        op(operator);
        try {
            with(scene, main -> {
                for (StallData size : new StallData[] {RICH, SMALL}) for (Direction facing : Direction.Plane.HORIZONTAL) for (Bot who : new Bot[] {bot, operator}) {
                    StallData data = size.withOwner(bot.player().getGameProfile());
                    Stalls.place(scene.level, main, facing, data);
                    // The stranger looks at it and tries it first.
                    BlockPos counter = main.above(size.tier() == 1 ? 0 : 1);
                    lookAt(stranger, main);
                    stranger.run("tradescope shop remove");
                    stranger.stall(StallRequest.Action.TAKE_DOWN, 0, -1, 0);
                    standing(scene.level, main, "a stranger");
                    same(stranger.player().getInventory().countItem(Stalls.item), 0, "item of the stranger");
                    who.player().getInventory().clearContent();
                    if (who == operator) who.run("tradescope shop remove " + at(counter));
                    else {
                        lookAt(who, main);
                        who.run("tradescope shop remove"); // only for operators, the owner has a window
                        standing(scene.level, main, "the owner uses the command");
                        who.openStall((StallEntity) scene.level.getBlockEntity(main));
                        who.stall(StallRequest.Action.TAKE_DOWN, 0, -1, 0);
                    }
                    inInventory(scene, main, data, "level " + size.tier() + " " + facing, bot, operator);
                    check(!who.player().getInventory().items.subList(0, 9).stream().anyMatch(stack -> stack.is(Stalls.item)), "it lies in the hotbar though there is other room");
                    who.player().getInventory().clearContent();
                }
            });
        } finally {
            deop(operator);
        }
    }

    private static void lookAt(Bot bot, BlockPos main) {
        ServerPlayer player = bot.player();
        player.teleportTo(player.serverLevel(), main.getX() + 0.5, main.getY() + 6, main.getZ() + 0.5, 0, 90); // from above, that hits it in every direction
    }

    private static void twoPlayers(Scene scene) {
        Bot owner = scene.bot(), operator = scene.bot();
        op(operator);
        try {
            with(scene, main -> {
                StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, of(owner));
                StallTrouble first = Stalls.takeDown(owner.player(), stall), second = Stalls.takeDown(operator.player(), stall), third = Stalls.takeDown(owner.player(), stall);
                check(first == null && second != null && second.reason() == Reason.GONE && third.reason() == Reason.GONE, "answers: " + first + ", " + second + ", " + third);
                inInventory(scene, main, of(owner), "two players", owner, operator);
            });
        } finally {
            deop(operator);
        }
    }

    private static void fullInventory(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
                bot.player().setGameMode(mode);
                StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, of(bot));
                bot.player().getInventory().clearContent();
                for (int slot = 0; slot < 36; slot++) bot.player().getInventory().setItem(slot, new ItemStack(Blocks.STONE));
                same(Stalls.takeDown(bot.player(), stall).reason(), Reason.INVENTORY_FULL, "answer");
                standing(scene.level, main, "full inventory, " + mode);
                bot.player().getInventory().setItem(4, ItemStack.EMPTY);
                check(Stalls.takeDown(bot.player(), stall) == null, "one free place in the hotbar is not enough");
                inInventory(scene, main, of(bot), "one free place, " + mode, bot);
            }
        });
    }

    private static void leftovers(Scene scene) {
        Bot anybody = scene.bot();
        with(scene, main -> {
            for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
                anybody.player().setGameMode(mode);
                BlockPos rest = main.above(2);
                scene.level.setBlock(rest, Stalls.block.defaultBlockState().setValue(StallBlock.PART, 13), Block.UPDATE_CLIENTS);
                scene.level.setBlock(rest.west(), Stalls.block.defaultBlockState().setValue(StallBlock.PART, 12), Block.UPDATE_CLIENTS);
                check(Stalls.isLeftover(scene.level, rest, scene.level.getBlockState(rest)), "not known as a leftover");
                check(scene.level.getBlockState(rest).getDestroyProgress(anybody.player(), scene.level, rest) > 0 && anybody.player().gameMode.destroyBlock(rest), "nobody can break it");
                same(parts(scene.level, main), 0, "leftovers");
                same(dropped(scene.level, main).size(), 0, "items out of nothing");
            }
        });
    }

    private static void withoutDrops(Scene scene) {
        GameRules.BooleanValue drops = scene.level.getGameRules().getRule(GameRules.RULE_DOBLOCKDROPS);
        drops.set(false, scene.level.getServer());
        try {
            with(scene, main -> {
                Stalls.place(scene.level, main, Direction.NORTH, RICH);
                run(scene, "setblock " + at(main.above()) + " air");
                oneItem(scene.level, main, RICH, "block drops off");
            });
        } finally {
            drops.set(true, scene.level.getServer());
        }
    }

    private static String at(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static void run(Scene scene, String command) {
        scene.level.getServer().getCommands().performPrefixedCommand(scene.level.getServer().createCommandSourceStack().withLevel(scene.level).withSuppressedOutput(), command);
    }

    private static void command(Scene scene, String command) {
        StallData data = RICH.withOwner(new GameProfile(UUID.randomUUID(), "Alex"));
        with(scene, main -> {
            for (int part : new int[] {StallSpace.MAIN, 4, 17}) {
                Stalls.place(scene.level, main, Direction.EAST, data);
                BlockPos hit = main.offset(StallSpace.offset(Direction.EAST, part));
                run(scene, command.formatted(at(hit)));
                oneItem(scene.level, main, data, command + " at part " + part);
                same(scene.level.getBlockState(hit).is(Blocks.STONE), command.contains("stone"), "the new block");
                scene.level.setBlock(hit, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
    }

    private static void fill(Scene scene, String command) {
        StallData data = RICH.withOwner(new GameProfile(UUID.randomUUID(), "Alex"));
        with(scene, main -> {
            Stalls.place(scene.level, main, Direction.NORTH, data);
            run(scene, command.formatted(at(main.offset(-1, 0, 0)), at(main.offset(1, 4, 1))));
            oneItem(scene.level, main, data, command);
        });
    }

    // ---------------------------------------------------------------- nothing moves or breaks it

    private static void explosion(Scene scene) {
        with(scene, main -> {
            Stalls.place(scene.level, main, Direction.NORTH, RICH);
            for (int i = 0; i < 5; i++) scene.level.explode(null, main.getX() + 0.5, main.getY() + 1.5, main.getZ() - 1, 12, true, Level.ExplosionInteraction.TNT);
            standing(scene.level, main, "explosions");
        });
    }

    private static void bosses(Scene scene) {
        BlockState state = Stalls.block.defaultBlockState();
        check(state.is(net.minecraft.tags.BlockTags.WITHER_IMMUNE) && state.is(net.minecraft.tags.BlockTags.DRAGON_IMMUNE), "tags against wither and dragon are missing");
    }

    private static void piston(Scene scene) {
        with(scene, main -> {
            Stalls.place(scene.level, main, Direction.NORTH, RICH);
            for (boolean pulls : new boolean[] {false, true}) {
                BlockState piston = (pulls ? Blocks.STICKY_PISTON : Blocks.PISTON).defaultBlockState().setValue(net.minecraft.world.level.block.piston.PistonBaseBlock.FACING, Direction.SOUTH);
                scene.level.setBlock(main.north(), piston, Block.UPDATE_ALL);
                check(!net.minecraft.world.level.block.piston.PistonBaseBlock.isPushable(scene.level.getBlockState(main), scene.level, main, Direction.SOUTH, true, Direction.SOUTH), "a piston can push it");
                scene.level.setBlock(main.north(2), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                standing(scene.level, main, "piston");
                scene.level.setBlock(main.north(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
    }

    private static void notMovable(Scene scene) {
        BlockState state = Stalls.block.defaultBlockState();
        same(state.getDestroySpeed(scene.level, scene.origin), -1F, "hardness");
        check(state.is(net.neoforged.neoforge.common.Tags.Blocks.RELOCATION_NOT_SUPPORTED), "tag c:relocation_not_supported is missing");
    }

    private static void newOwner(Scene scene) {
        Bot alex = scene.bot(), kim = scene.bot();
        with(scene, main -> {
            place(kim, main, Stalls.toItem(of(alex)));
            standing(scene.level, main, "placed");
            same(((StallEntity) scene.level.getBlockEntity(main)).look().data(), of(kim), "owner after placing");
        });
    }

    private static void machine(Scene scene) {
        Bot owner = scene.bot();
        with(scene, main -> {
            var fake = net.neoforged.neoforge.common.util.FakePlayerFactory.get(scene.level, owner.player().getGameProfile());
            ItemStack stack = Stalls.toItem(RICH);
            fake.setItemInHand(InteractionHand.MAIN_HAND, stack);
            fake.moveTo(main.getX() + 0.5, main.getY(), main.getZ() - 2.5, 0, 30);
            fake.gameMode.useItemOn(fake, scene.level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atBottomCenterOf(main), Direction.UP, main.below(), false));
            same(parts(scene.level, main), 0, "placed by a machine");
            same(stack.getCount(), 1, "item of the machine");
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, of(owner));
            same(scene.level.getBlockState(main).getDestroyProgress(fake, scene.level, main), 0F, "progress of a machine");
            fake.getInventory().clearContent();
            same(Stalls.takeDown(fake, stall).reason(), Reason.NOT_YOURS, "a machine takes it down");
            check(!fake.gameMode.destroyBlock(main), "a machine breaks it");
            standing(scene.level, main, "machine");
        });
    }

    // ---------------------------------------------------------------- placing

    private static void keepsEverything(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            place(bot, main, Stalls.toItem(of(bot)));
            standing(scene.level, main, "placed");
            check(bot.player().getMainHandItem().isEmpty(), "the item is still in the hand");
            StallEntity stall = (StallEntity) scene.level.getBlockEntity(main);
            same(stall.facing(), Direction.NORTH, "the front looks at the player");
            check(Stalls.takeDown(bot.player(), stall) == null, "not taken down");
            inInventory(scene, main, of(bot), "taken down", bot);
        });
    }

    private static void forbidden(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            for (BlockPos ground : new BlockPos[] {main.below(), main.south().below()}) scene.level.setBlock(ground, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            scene.level.setBlock(main, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_ALL);
            scene.level.setBlock(main.south(), Blocks.POPPY.defaultBlockState(), Block.UPDATE_ALL);
            int[] asked = new int[1];
            // Tradescope asks before, for every column. Here the no only comes for the whole stall, once it stands.
            Consumer<BlockEvent.EntityPlaceEvent> no = event -> { if (event instanceof BlockEvent.EntityMultiPlaceEvent) { asked[0]++; event.setCanceled(true); } };
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityPlaceEvent.class, no);
            Consumer<BlockEvent.EntityMultiPlaceEvent> never = event -> { asked[0]++; event.setCanceled(true); };
            NeoForge.EVENT_BUS.addListener(BlockEvent.EntityMultiPlaceEvent.class, never);
            try {
                place(bot, main, Stalls.toItem(of(bot)));
            } finally {
                NeoForge.EVENT_BUS.unregister(no);
                NeoForge.EVENT_BUS.unregister(never);
            }
            check(asked[0] > 0, "no event for other mods");
            same(parts(scene.level, main), 0, "parts");
            same(scene.level.getEntitiesOfClass(ItemEntity.class, new AABB(main).inflate(ROOM)).size(), 0, "items on the ground");
            same(bot.player().getMainHandItem().getCount(), 1, "items in the hand");
            same(bot.player().getMainHandItem().get(StallData.COMPONENT), of(bot), "data in the hand");
            check(scene.level.getBlockState(main).is(Blocks.SHORT_GRASS) && scene.level.getBlockState(main.south()).is(Blocks.POPPY), "the plants are gone");
        });
    }

    private static void withoutPlayer(Scene scene) {
        with(scene, main -> {
            ItemStack stack = Stalls.toItem(RICH);
            stack.useOn(new net.minecraft.world.item.context.DirectionalPlaceContext(scene.level, main, Direction.DOWN, stack, Direction.UP));
            same(parts(scene.level, main), 0, "parts");
            same(stack.getCount(), 1, "item");
        });
    }

    private static void refused(Scene scene, Bot bot, BlockPos main, Reason reason, BlockPos where, String what) {
        StallTrouble trouble = Stalls.check(scene.level, new Stalls.Spot(main, Direction.NORTH), of(bot), bot.player(), null);
        check(trouble != null, what + ": it fits");
        same(trouble.reason(), reason, what);
        if (where != null) same(trouble.pos(), where, what + ": place");
        place(bot, main, Stalls.toItem(of(bot)));
        same(parts(scene.level, main), 0, what + ": parts");
        same(bot.player().getMainHandItem().getCount(), 1, what + ": item in the hand");
    }

    private static void inTheWay(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            Object[][] cases = {{Blocks.TURTLE_EGG, 0, Reason.BLOCK}, {Blocks.TORCH, 0, Reason.BLOCK}, {Blocks.OAK_LOG, 4, Reason.BLOCK}, {Blocks.WATER, 0, Reason.FLUID}, {Blocks.LAVA, 2, Reason.FLUID}};
            for (Object[] one : cases) {
                BlockPos pos = main.offset(1, (int) one[1], 1);
                scene.level.setBlock(pos, ((Block) one[0]).defaultBlockState(), Block.UPDATE_CLIENTS);
                refused(scene, bot, main, (Reason) one[2], pos, one[0].toString());
                check(scene.level.getBlockState(pos).is((Block) one[0]), one[0] + " is gone");
                scene.level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            for (Block ground : new Block[] {Blocks.AIR, Blocks.OAK_SLAB, Blocks.OAK_FENCE}) {
                scene.level.setBlock(main.offset(-1, -1, 1), ground.defaultBlockState(), Block.UPDATE_CLIENTS);
                refused(scene, bot, main, Reason.GROUND, main.offset(-1, -1, 1), "ground of " + ground);
            }
            scene.level.setBlock(main.offset(-1, -1, 1), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            Cow cow = EntityType.COW.create(scene.level);
            cow.setNoAi(true);
            cow.moveTo(main.getX() + 0.5, main.getY(), main.getZ() + 0.2, 0, 0);
            scene.level.addFreshEntity(cow);
            refused(scene, bot, main, Reason.ENTITY, null, "cow");
            cow.discard();
            bot.player().teleportTo(main.getX() + 0.5, main.getY(), main.getZ() + 0.2);
            same(Stalls.check(scene.level, new Stalls.Spot(main, Direction.NORTH), of(bot), bot.player(), null).reason(), Reason.YOU, "the player");
        });
    }

    private static void makesRoom(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            scene.level.setBlock(main, Blocks.SHORT_GRASS.defaultBlockState(), Block.UPDATE_CLIENTS);
            scene.level.setBlock(main.east(), Blocks.POPPY.defaultBlockState(), Block.UPDATE_CLIENTS);
            scene.level.setBlock(main.west(), Blocks.SNOW.defaultBlockState().setValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS, 3), Block.UPDATE_CLIENTS);
            place(bot, main, Stalls.toItem(of(bot)));
            standing(scene.level, main, "on grass, flowers and snow");
        });
    }

    private static void edges(Scene scene) {
        ServerLevel level = scene.level;
        int top = level.getMaxBuildHeight(), bottom = level.getMinBuildHeight();
        with(scene, main -> {
            same(reason(level, main.atY(top - 4)), Reason.HEIGHT, "one block too high");
            same(reason(level, main.atY(bottom - 1)), Reason.HEIGHT, "below the world");
            for (int x = -1; x <= 1; x++) for (int z = 0; z <= 1; z++) level.setBlock(main.offset(x, 0, z).atY(top - 6), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            StallTrouble trouble = Stalls.check(level, new Stalls.Spot(main.atY(top - 5), Direction.NORTH), RICH, null, null);
            check(trouble == null, "the highest place does not work: " + trouble);
            for (int x = -1; x <= 1; x++) for (int z = 0; z <= 1; z++) level.setBlock(main.offset(x, 0, z).atY(top - 6), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            double size = level.getWorldBorder().getSize(), x = level.getWorldBorder().getCenterX(), z = level.getWorldBorder().getCenterZ();
            level.getWorldBorder().setCenter(main.getX() + 0.5, main.getZ() + 0.5);
            level.getWorldBorder().setSize(1);
            try {
                same(reason(level, main), Reason.BORDER, "world border");
            } finally {
                level.getWorldBorder().setCenter(x, z);
                level.getWorldBorder().setSize(size);
            }
            same(reason(level, main.offset(100_000, 0, 0)), Reason.UNLOADED, "not loaded");
        });
    }

    private static Reason reason(Level level, BlockPos main) {
        StallTrouble trouble = Stalls.check(level, new Stalls.Spot(main, Direction.NORTH), RICH, null, null);
        return trouble == null ? null : trouble.reason();
    }

    // ---------------------------------------------------------------- turning, saving, light

    private static void turning(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, of(bot));
            for (Direction facing : new Direction[] {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.EAST, Direction.NORTH}) {
                check(Stalls.turn(stall, facing) == null, "it does not turn to " + facing);
                standing(scene.level, main, "turned to " + facing);
                BlockPos[] found = new BlockPos[1];
                for (BlockPos pos : BlockPos.betweenClosed(main.offset(-4, 0, -4), main.offset(4, 0, 4))) if (scene.level.getBlockEntity(pos) instanceof StallEntity) found[0] = pos.immutable();
                stall = (StallEntity) scene.level.getBlockEntity(found[0]);
                same(stall.facing(), facing, "direction");
                same(stall.look().data(), of(bot), "data after turning");
            }
            check(Stalls.takeDown(bot.player(), stall) == null, "not taken down");
            inInventory(scene, main, of(bot), "after turning", bot);
        });
    }

    private static void turningWithoutRoom(Scene scene) {
        with(scene, main -> {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, RICH);
            for (int x = -2; x <= 2; x++) for (int z : new int[] {-1, 2}) scene.level.setBlock(main.offset(x, 0, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            StallTrouble trouble = Stalls.turn(stall, Direction.EAST);
            check(trouble != null && trouble.reason() == Reason.BLOCK, "it turns into a wall");
            standing(scene.level, main, "no room to turn");
            check(scene.level.getBlockEntity(main) == stall, "it was built again for nothing");
            check(Stalls.turn(stall, Direction.SOUTH) == null, "half a turn needs no other place");
            standing(scene.level, main, "half a turn");
        });
    }

    private static void saved(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, of(bot));
            CompoundTag tag = CopyTests.saved(stall);
            StallEntity again = (StallEntity) net.minecraft.world.level.block.entity.BlockEntity.loadStatic(main, stall.getBlockState(), tag, scene.level.registryAccess());
            same(again.look(), stall.look(), "loaded again");
            ItemStack stack = Stalls.toItem(of(bot));
            ItemStack read = ItemStack.parse(scene.level.registryAccess(), stack.save(scene.level.registryAccess())).orElseThrow();
            check(ItemStack.isSameItemSameComponents(stack, read), "the item changes when it is saved");
        });
    }

    private static void unknownForm(Scene scene) {
        StallData lost = RICH.withForm(ResourceLocation.parse("somemod:gone"));
        same(StallForm.known(scene.level.registryAccess(), lost.form()), StallData.MARKET, "form");
        with(scene, main -> {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, lost);
            same(stall.look().data().form(), lost.form(), "the name of the form is kept");
            check(stall.tier() == StallForm.tier(scene.level.registryAccess(), lost.withForm(StallData.MARKET)), "not the lamps of the market");
            check(shining(scene.level, main) > 0, "no light");
        });
    }

    private static int shining(Level level, BlockPos main) {
        int light = 0;
        for (int part = 0; part < StallSpace.PARTS; part++) light += level.getBlockState(main.offset(StallSpace.offset(Direction.NORTH, part))).getValue(StallBlock.LIGHT);
        return light;
    }

    private static void light(Scene scene) {
        with(scene, main -> {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withTier(5).withLight(StallData.Light.ON));
            same(shining(scene.level, main), 15 + 15 + 3 + 6, "everything on");
            stall.setData(stall.look().data().withLight(StallData.Light.OFF));
            same(shining(scene.level, main), 0, "everything off");
            stall.setData(stall.look().data().withLight(StallData.Light.AUTO));
            same(shining(scene.level, main), stall.look().candles() ? 39 : 30, "automatic");
            stall.setData(stall.look().data().withTier(1));
            check(shining(scene.level, main) <= 3, "light of the old tier is left");
        });
    }

    private static void renamed(Scene scene) {
        Bot bot = scene.bot();
        GameProfile now = bot.player().getGameProfile();
        with(scene, main -> {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, RICH.withOwner(new GameProfile(now.getId(), "OldName")));
            Mods.call(stall, "recognizeOwner");
            same(stall.look().data(), of(bot), "the new name");
            StallEntity other = Stalls.place(scene.level, main.above(5), Direction.NORTH, RICH.withOwner(new GameProfile(UUID.randomUUID(), "Offline")));
            Mods.call(other, "recognizeOwner");
            same(other.look().data().ownerName().getString(), "Offline", "an owner who is not here keeps the name");
        });
    }

    /** Since phase 9f the gambler stands there like every villager: the crosshair finds him, but he stops nobody. */
    private static void figure(Scene scene) {
        with(scene, main -> {
            StallData empty = StallData.NEW.withForm(ResourceLocation.parse("tradescope:gambler"));
            same(empty.keeper(), StallData.Keeper.NOBODY, "a new one is empty");
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, empty);
            AABB body = new AABB(main.getX() + 0.4, main.getY() + 1.1, main.getZ() + 1.15, main.getX() + 0.6, main.getY() + 1.6, main.getZ() + 1.3);
            check(scene.level.noCollision(body), "nobody is there, but something is in the way");
            stall.setData(empty.withKeeper(StallData.Keeper.MERCHANT));
            check(!StallForm.get(scene.level.registryAccess(), stall.look().data().form()).hasFigure(), "the old figure is still in the model");
            check(scene.level.noCollision(body), "the gambler stops somebody, villagers never do");
        });
    }

    private static void commands(Scene scene) {
        Bot bot = scene.bot();
        with(scene, main -> {
            Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withOwner(bot.player().getGameProfile()));
            bot.run("tradescope shop tier 5 " + at(main));
            same(((StallEntity) scene.level.getBlockEntity(main)).look().data().tier(), 1, "changed by a player without rights");
            run(scene, "tradescope shop tier 5 " + at(main.above(4))); // any part will do
            run(scene, "tradescope shop light off " + at(main));
            run(scene, "tradescope shop form tradescope:nothing " + at(main));
            StallData data = ((StallEntity) scene.level.getBlockEntity(main)).look().data();
            same(data, StallData.NEW.withTier(5).withLight(StallData.Light.OFF).withOwner(bot.player().getGameProfile()), "after the commands");
            run(scene, "tradescope shop turn right " + at(main));
            standing(scene.level, main, "turned by command");
        });
    }

    private static void recipe(Scene scene) {
        var recipe = scene.level.getRecipeManager().byKey(ResourceLocation.parse("tradescope:shop"));
        check(recipe.isPresent(), "the recipe is missing");
        ItemStack made = recipe.get().value().getResultItem(scene.level.registryAccess());
        check(made.is(Stalls.item) && com.drehverschluss.tradescope.stall.StallItem.data(made).equals(StallData.NEW), "it does not make a new stall");
        check(scene.level.getServer().getAdvancements().get(ResourceLocation.parse("tradescope:recipes/decorations/shop")) != null, "nothing unlocks the recipe");
    }

    // ---------------------------------------------------------------- tests that take a while

    private static void water(net.minecraft.gametest.framework.GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos main = floor(level, helper.absolutePos(BlockPos.ZERO));
        Stalls.place(level, main, Direction.NORTH, RICH);
        level.setBlock(main.offset(3, 0, 0), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(main.offset(0, 6, 0), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        helper.runAfterDelay(120, () -> {
            try {
                check(level.getFluidState(main.offset(3, 0, 2)).isSource() || !level.getFluidState(main.offset(3, 0, 2)).isEmpty(), "the water does not flow at all");
                standing(level, main, "water");
            } finally {
                sweep(level, main);
            }
            helper.succeed();
        });
    }

    /** Broken from a chunk that is there while the main part lies in one that is not. */
    private static void unloaded(net.minecraft.gametest.framework.GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos main = new BlockPos(20_000 * 16, 100, 8); // the part to the west lies in the chunk before
        BlockPos west = main.west();
        // Two chunks further west: that keeps the chunk of this part, but not the next one.
        level.setChunkForced((west.getX() >> 4) - 2, west.getZ() >> 4, true);
        level.getChunk(main);
        Stalls.place(level, main, Direction.NORTH, RICH);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(level.isLoaded(west) && !level.isLoaded(main), "the neighbor chunk is still loaded")).thenExecute(() -> {
            try {
                check(Stalls.find(level, west, level.getBlockState(west)) == null, "looking for the main part has loaded its chunk");
                level.removeBlock(west, false);
                oneItem(level, main, RICH, "neighbor chunk not loaded");
            } finally {
                level.setChunkForced((west.getX() >> 4) - 2, west.getZ() >> 4, false);
            }
        }).thenSucceed();
    }

}
