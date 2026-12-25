package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.look.Looks;
import com.drehverschluss.tradescope.stall.OwnStallMenu;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallMenu;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.stall.Stalls;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Z: trading only works by clicking whoever stands behind the counter. Without anybody the whole stall counts. */
final class ClickTests {
    /** Where somebody stands, in pixels: in front, further away, left and right. */
    private static final double[][] EYES = {{0, 25.9, -30}, {0, 25.9, -44}, {-16, 25.9, -36}, {16, 25.9, -36}};
    private static final double REACH = 4.5;
    private static final int GRID = 10;

    private ClickTests() {}

    static void register() {
        TestList.add("z1_everybody_can_be_hit", ClickTests::everybody);
        TestList.add("z2_beside_the_owner", ClickTests::besideOwner);
        TestList.add("z2_beside_a_villager", scene -> StallStaffTests.with(scene, ClickTests::besideVillager));
        TestList.add("z3_nobody_there", ClickTests::nobody);
        TestList.add("z4_figure_is_always_shown", ClickTests::distance);
    }

    /** Every stall on every level and turned every way, with the rays the game itself uses. */
    private static void everybody(Scene scene) {
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        List<StallData> all = new ArrayList<>();
        for (ResourceLocation form : StallForm.all(scene.level.registryAccess())) {
            boolean figure = StallForm.get(scene.level.registryAccess(), form).hasFigure();
            all.add(StallData.NEW.withForm(form).withKeeper(figure ? StallData.Keeper.MERCHANT : StallData.Keeper.VILLAGER));
        }
        for (var look : Looks.all()) if (look.id().getNamespace().equals("tradescope")) all.add(StallData.NEW.withLook(Optional.of(look.id())).withOwner(new com.mojang.authlib.GameProfile(new java.util.UUID(1, 2), "Alex")).withKeeper(StallData.Keeper.OWNER));
        double worst = 1;
        String where = "";
        try {
            for (StallData kind : all) for (int tier = 1; tier <= StallData.TIERS; tier++) for (Direction facing : Direction.Plane.HORIZONTAL) {
                StallData data = kind.withTier(tier);
                StallEntity stall = Stalls.place(scene.level, main, facing, data);
                same(stall.look().data().keeper(), data.keeper(), "who stands there");
                for (double[] eye : EYES) {
                    double part = seen(scene, stall, eye);
                    String what = data.visible().form().getPath() + " " + tier + " to the " + facing + " from " + eye[0] + ", " + eye[2];
                    check(part >= 0.15, what + ": only " + Math.round(part * 100) + " % of the merchant can be hit");
                    if (part < worst) {
                        worst = part;
                        where = what;
                    }
                }
                StallTests.sweep(scene.level, main);
                StallTests.floor(scene.level, scene.origin);
            }
        } finally {
            StallTests.sweep(scene.level, main);
        }
        TestMod.LOG.info("[INFO] z1: {} kinds, the worst view is {} %, {}", all.size(), Math.round(worst * 100), where);
    }

    /** How much of the front of the merchant a click finds first. */
    private static double seen(Scene scene, StallEntity stall, double[] eye) {
        Vec3 corner = Vec3.atLowerCornerOf(stall.getBlockPos()), from = StallSpace.toWorld(stall.facing(), eye[0], eye[1], eye[2]).add(corner), feet = stall.tier().keeper().orElseThrow();
        int hits = 0;
        for (int i = 0; i < GRID; i++) for (int k = 0; k < GRID; k++) {
            Vec3 to = StallSpace.toWorld(stall.facing(), feet.x - 4.8 + 9.6 * i / (GRID - 1), feet.y + 1 + 31 * k / (GRID - 1.0), feet.z - 4.9).add(corner);
            Vec3 end = from.add(to.subtract(from).normalize().scale(REACH));
            BlockHitResult hit = scene.level.clip(new ClipContext(from, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK && scene.level.getBlockState(hit.getBlockPos()).is(Stalls.block) && stall.tier().isAtKeeper(stall.look().data(), stall.facing(), hit.getLocation().subtract(corner))) hits++;
        }
        return hits / (double) (GRID * GRID);
    }

    /** Points on the counter, on a post, on the roof and at the back. */
    private static List<BlockHitResult> beside(StallEntity stall) {
        List<BlockHitResult> hits = new ArrayList<>();
        for (double[] point : new double[][] {{0, 14, -16}, {-20, 15, -10}, {20, 30, -12}, {0, 60, 0}, {-12, 10, 15}, {0, 16.5, -8}}) {
            Vec3 at = StallSpace.toWorld(stall.facing(), point[0], point[1], point[2]).add(Vec3.atLowerCornerOf(stall.getBlockPos()));
            BlockPos part = stall.getBlockPos().offset(StallSpace.offset(stall.facing(), StallSpace.partAt(point[0], point[1], point[2])));
            hits.add(new BlockHitResult(at, Direction.UP, part, false));
        }
        return hits;
    }

    private static void besideOwner(Scene scene) {
        Market market = new Market(scene, 5);
        Bot owner = market.owner, customer = scene.bot();
        try {
            for (Bot bot : new Bot[] {owner, customer}) {
                bot.close();
                bot.player().getInventory().selected = 0;
                bot.player().teleportTo(scene.level, market.main.getX() + 0.5, market.main.getY(), market.main.getZ() - 1.5, 0, 0);
                for (ItemStack hand : new ItemStack[] {ItemStack.EMPTY, new ItemStack(Items.COBBLESTONE, 5), new ItemStack(Items.BREAD, 5), new ItemStack(Items.WATER_BUCKET), new ItemStack(Stalls.item)}) {
                    bot.set(0, hand.copy());
                    for (BlockHitResult hit : beside(market.stall())) {
                        bot.use(hit);
                        check(bot.player().containerMenu == bot.player().inventoryMenu, "a window opens with " + hand + " at " + hit.getLocation());
                        check(ItemStack.matches(bot.item(0), hand), hand + " was used at the counter: " + bot.item(0));
                    }
                    StallTests.standing(scene.level, market.main, "after clicks with " + hand);
                    check(scene.level.getBlockState(market.main.above(5)).isAir() && scene.level.getBlockState(market.main.north()).isAir(), "something was placed");
                    bot.use(market.main);
                    check(bot == owner ? bot.player().containerMenu instanceof OwnStallMenu : bot.player().containerMenu instanceof StallMenu, "no window at the owner with " + hand);
                    bot.close();
                }
                bot.set(0, ItemStack.EMPTY);
            }
        } finally {
            market.end();
        }
    }

    private static void besideVillager(StallStaffTests.Stand stand) {
        Villager villager = stand.villager(VillagerProfession.FARMER, 4);
        stand.takesIn(villager);
        stand.owner.close();
        for (BlockHitResult hit : beside(stand.stall())) {
            stand.owner.use(hit);
            check(stand.owner.player().containerMenu == stand.owner.player().inventoryMenu, "a window opens at " + hit.getLocation());
        }
        stand.open(stand.owner);
        check(stand.owner.player().containerMenu instanceof StallWorkerMenu, "no trade window at the villager");
        stand.owner.close();
        // Nobody can be seen if what everybody gets to know is missing: then any part will do, or nobody would ever get at it
        StallEntity stall = stand.stall();
        Mods.set(stall, StallEntity.class, "look", new StallEntity.Look(stall.look().data(), false));
        check(!stall.isSomebodyThere() && stall.isMeantAt(Vec3.atCenterOf(stall.getBlockPos().above(4))), "the merchant cannot be seen, but has to be clicked");
        Mods.call(stall, "workerSettledIn");
        check(stall.isSomebodyThere(), "it is not back");
    }

    private static void nobody(Scene scene) {
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        Bot owner = scene.bot();
        try {
            StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withTier(5).withOwner(owner.player().getGameProfile()));
            owner.player().teleportTo(scene.level, main.getX() + 0.5, main.getY(), main.getZ() - 1.5, 0, 0);
            for (BlockHitResult hit : beside(stall)) {
                owner.use(hit);
                check(owner.player().containerMenu instanceof OwnStallMenu, "the owner does not get at the empty stall at " + hit.getLocation());
                owner.close();
            }
        } finally {
            StallTests.sweep(scene.level, main);
        }
    }

    /** Whoever had turned it off sees them again. */
    private static void distance(Scene scene) {
        var spec = com.drehverschluss.tradescope.config.ClientConfig.STALL_FIGURE_DISTANCE.getSpec();
        for (int old : new int[] {0, 7, -5}) same(spec.correct(old), 8, "an old setting of " + old);
        for (int fine : new int[] {8, 32, 128}) check(spec.test(fine), fine + " is refused");
        same(spec.getDefault(), 32, "the usual setting");
    }
}
