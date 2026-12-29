package com.drehverschluss.tradescope.test;

import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.mystery.MysteryData;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.Thing;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** The dedicated server of {@link MysteryWire}: a real client sets up mystery goods, a trader sells them, the client buys them, and closed ones lie and hang in the world. */
final class MysteryWireServer {
    static final int PORT = 25593;
    static final List<net.minecraft.world.item.Item> PICTURES = List.of(Items.IRON_SWORD, Items.BOW, Items.IRON_CHESTPLATE, Items.IRON_PICKAXE, Items.ENCHANTED_BOOK, Items.TRIDENT, Items.SHIELD, Items.CHEST, Items.PLAYER_HEAD);
    private static final Script SCRIPT = new Script();
    private static MinecraftServer server;
    private static Villager villager;
    private static boolean started;

    private MysteryWireServer() {}

    private static ServerPlayer player() {
        return server.getPlayerList().getPlayers().isEmpty() ? null : server.getPlayerList().getPlayers().getFirst();
    }

    static void tick(MinecraftServer running) {
        server = running;
        if (!started) {
            started = true;
            script();
            Wire.write("up", "");
        }
        SCRIPT.run();
    }

    private static void script() {
        SCRIPT.act("no files", () -> {
            for (String name : Files.all().keySet()) if (name.startsWith("mystery")) Files.folder().resolve(name).toFile().delete();
            MysteryFiles.apply(server);
            Files.use(server);
        });
        SCRIPT.step("client joins", 240_000, () -> {}, () -> player() != null && player().tickCount > 40);
        SCRIPT.act("creative mode", () -> {
            ServerPlayer player = player();
            player.setGameMode(GameType.CREATIVE);
            player.getInventory().clearContent();
            player.getInventory().setItem(0, new ItemStack(Mystery.item));
            player.getInventory().setItem(9, new ItemStack(Items.DIAMOND_SWORD));
        });
        SCRIPT.step("goods from the client", 120_000, () -> {}, () -> Wire.has("made"));
        SCRIPT.act("the file", () -> {
            SCRIPT.check("the server has the new goods", MysteryFiles.find("config:klinge") != null && !MysteryFiles.find("config:klinge").isEmpty());
            SCRIPT.check("the item in the hand is the new one", Mystery.isMystery(player().getMainHandItem()) && player().getMainHandItem().get(Mystery.DATA).goods().equals("config:klinge"));
            SCRIPT.check("the sword is there once", player().getInventory().countItem(Items.DIAMOND_SWORD) == 1 && player().inventoryMenu.getCarried().isEmpty());
        });
        SCRIPT.act("a trader", () -> {
            ServerPlayer player = player();
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().clearContent();
            for (int i = 9; i < 11; i++) player.getInventory().setItem(i, new ItemStack(Items.EMERALD, 64));
            Files.use(server, "farmer", "{'trader':'minecraft:farmer','levels':{'1':{'sells':[{'mystery':'config:klinge','price':7},{'mystery':'tradescope:book'},{'mystery':'tradescope:armor'}],'buys':[]}}}");
            villager = EntityType.VILLAGER.create(player.serverLevel());
            villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.FARMER));
            villager.setNoAi(true);
            villager.moveTo(player.getX(), player.getY(), player.getZ() + 2);
            player.serverLevel().addFreshEntity(villager);
            SCRIPT.same("offers", villager.getOffers().size(), 3);
        });
        SCRIPT.pause(20);
        SCRIPT.act("open", () -> player().interactOn(villager, InteractionHand.MAIN_HAND));
        SCRIPT.step("the client has bought", 120_000, () -> {}, () -> Wire.has("bought"));
        SCRIPT.act("count", () -> {
            var items = player().getInventory().items;
            int paid = villager.getOffers().stream().mapToInt(offer -> offer.getUses() * (offer.getCostA().getCount() + offer.getCostB().getCount())).sum();
            SCRIPT.same("found", items.stream().filter(stack -> stack.has(Mystery.LUCKY)).count(), 4L);
            SCRIPT.same("trades", villager.getOffers().stream().mapToInt(offer -> offer.getUses()).sum(), 4);
            SCRIPT.same("still closed", items.stream().filter(Mystery::isMystery).count(), 0L);
            SCRIPT.same("emeralds", items.stream().filter(stack -> stack.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum(), 128 - paid);
            SCRIPT.same("the client shows", Wire.read("bought"), WireServer.inventory(player()));
            player().closeContainer();
            villager.discard();
        });
        SCRIPT.act("in the world", MysteryWireServer::world);
        SCRIPT.act("ready", () -> Wire.write("world", ""));
        SCRIPT.step("pictures", 120_000, () -> {}, () -> Wire.has("done"));
        SCRIPT.act("end", () -> TestMod.LOG.info("[RESULT] server: {} checks, {} failures", SCRIPT.checks, SCRIPT.failures));
        SCRIPT.pause(20);
        SCRIPT.act("stop", () -> Runtime.getRuntime().halt(SCRIPT.failures == 0 ? 0 : 1));
    }

    private static void world() {
        ServerPlayer player = player();
        player.setGameMode(GameType.CREATIVE);
        player.getInventory().clearContent();
        var base = player.blockPosition();
        for (int i = 0; i < PICTURES.size(); i++) {
            ItemStack closed = new ItemStack(Mystery.item);
            closed.set(Mystery.DATA, new MysteryData("tradescope:weapon", Component.translatable("tradescope.mystery.weapon"), List.of(Thing.of(new ItemStack(PICTURES.get(i)))), List.of(), List.of()));
            player.getInventory().setItem(i, closed);
            var wall = base.offset(i - 4, 1, 5);
            player.serverLevel().setBlockAndUpdate(wall, Blocks.SMOOTH_STONE.defaultBlockState());
            ItemFrame frame = new ItemFrame(player.serverLevel(), wall.north(), Direction.NORTH);
            frame.setItem(closed.copy(), false);
            player.serverLevel().addFreshEntity(frame);
            var lying = new ItemEntity(player.serverLevel(), base.getX() + i - 3.5, base.getY(), base.getZ() + 3.5, closed.copy(), 0, 0, 0);
            lying.setNeverPickUp();
            player.serverLevel().addFreshEntity(lying);
        }
        player.connection.teleport(base.getX() + 0.5, base.getY(), base.getZ() + 0.5, 0, 12);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "time set noon");
    }
}
