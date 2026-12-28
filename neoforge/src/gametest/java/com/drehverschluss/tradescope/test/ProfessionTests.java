package com.drehverschluss.tradescope.test;

import static com.drehverschluss.tradescope.test.Scene.check;
import static com.drehverschluss.tradescope.test.Scene.same;

import com.drehverschluss.tradescope.stall.Shine;
import com.drehverschluss.tradescope.stall.StallBlock;
import com.drehverschluss.tradescope.stall.StallData;
import com.drehverschluss.tradescope.stall.StallEntity;
import com.drehverschluss.tradescope.stall.StallForm;
import com.drehverschluss.tradescope.stall.StallSpace;
import com.drehverschluss.tradescope.stall.StallWorkerMenu;
import com.drehverschluss.tradescope.stall.Stalls;
import com.drehverschluss.tradescope.trade.TradeLine;
import com.drehverschluss.tradescope.trade.TradeReason;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;

/** V15: the stalls for professions of other mods. Each of them is only there with its own mod, and whoever stands at a market stall already gets the new one. */
final class ProfessionTests {
    /** Light of their own on the levels 1 to 5, besides candles and lanterns. */
    static final Map<ResourceLocation, List<List<Integer>>> LIGHTS = new TreeMap<>();
    /** Those that only shine in the evening. */
    private static final Set<String> EVENING = Set.of("woodworker", "wizard_merchant", "jeweler", "innkeeper");

    static {
        List<Integer> no = List.of(), window = List.of(12), gem = List.of(6);
        for (String dark : List.of("miner", "iceman", "florist", "explorer", "hunter", "enderian")) add("morevillagers", dark, no, no, no, no, no);
        add("morevillagers", "oceanographer", List.of(15), no, no, no, List.of(15));
        add("morevillagers", "woodworker", no, no, no, no, window);
        add("morevillagers", "engineer", List.of(7), List.of(7, 15), List.of(7, 15), List.of(7, 15), List.of(7, 15));
        add("morevillagers", "netherian", no, List.of(15), List.of(15), List.of(15), List.of(15));
        add("wizards", "wizard_merchant", no, no, window, window, window);
        add("paladins", "monk", no, no, no, no, no);
        add("archers", "archery_artisan", no, no, no, no, no);
        add("rogues", "arms_merchant", no, no, no, no, no);
        add("bards_rpg", "luthier", no, no, no, no, no);
        add("jewelry", "jeweler", no, no, no, gem, gem);
        add("loot_n_explore", "innkeeper", no, no, window, window, window);
    }

    private ProfessionTests() {}

    @SafeVarargs
    private static void add(String mod, String name, List<Integer>... lights) {
        LIGHTS.put(ResourceLocation.fromNamespaceAndPath(mod, name), List.of(lights));
    }

    static Set<String> mods() {
        return LIGHTS.keySet().stream().map(ResourceLocation::getNamespace).collect(Collectors.toCollection(TreeSet::new));
    }

    static List<ResourceLocation> of(String mod) {
        return LIGHTS.keySet().stream().filter(id -> id.getNamespace().equals(mod)).toList();
    }

    /** Forms for merchants: 15 of Tradescope, and those of every mod that is there. */
    static int forms() {
        return 15 + (int) LIGHTS.keySet().stream().filter(id -> Mods.loaded(id.getNamespace())).count();
    }

    static void register() {
        for (String mod : mods()) {
            TestList.addWith(mod, "v15_own_stall_for_every_profession_" + mod, scene -> StallStaffTests.with(scene, stand -> ownStall(stand, of(mod))));
            TestList.addWith(mod, "v15_from_the_market_stall_" + mod, scene -> StallStaffTests.with(scene, stand -> upgraded(stand, mod.equals("morevillagers") ? of(mod).stream().filter(id -> Set.of("miner", "netherian").contains(id.getPath())).toList() : of(mod))));
            TestList.addWith(mod, "v15_what_shines_" + mod, scene -> lights(scene, of(mod)));
            if (!Mods.loaded(mod)) TestList.add("v15_nothing_without_the_mod_" + mod, scene -> missing(scene, mod));
        }
    }

    private static VillagerProfession profession(ResourceLocation id) {
        check(BuiltInRegistries.VILLAGER_PROFESSION.containsKey(id), "there is no " + id);
        return BuiltInRegistries.VILLAGER_PROFESSION.get(id);
    }

    private static List<String> offers(Villager villager) {
        return villager.getOffers().stream().map(offer -> offer.getBaseCostA() + " " + offer.getCostB() + " " + offer.getResult() + " " + offer.getMaxUses() + " " + offer.getXp()).toList();
    }

    /** Comes in, trades, goes out: its own stall on its level, and nothing about its offers changes. */
    private static void ownStall(StallStaffTests.Stand stand, List<ResourceLocation> professions) {
        int next = professions.size() == 1 ? 2 : 0, traded = 0;
        for (ResourceLocation name : professions) {
            int merchantLevel = 1 + next++ % 5;
            Villager villager = stand.villager(profession(name), merchantLevel);
            List<String> before = offers(villager);
            check(!before.isEmpty(), name + " has no offers");
            CompoundTag data = StallStaffTests.data(villager);
            stand.takesIn(villager);
            same(stand.stall().look().data().form(), name, "form of " + name);
            same(stand.stall().look().data().tier(), merchantLevel, "level of " + name);
            StallStaffTests.sameData(StallStaffTests.data(stand.worker()), data, name + " behind the counter");
            StallStaffTests.restart(stand);
            StallStaffTests.sameData(StallStaffTests.data(stand.worker()), data, name + " after a restart");
            Bot customer = stand.scene.bot();
            stand.open(customer);
            check(customer.player().containerMenu instanceof StallWorkerMenu, name + " does not trade");
            for (int i = 0; i < customer.offers().size(); i++) {
                MerchantOffer offer = customer.offers().get(i);
                if (!offer.getCostA().is(Items.EMERALD) || !offer.getCostB().isEmpty() || offer.getResult().is(Items.EMERALD)) continue;
                customer.set(9, new net.minecraft.world.item.ItemStack(Items.EMERALD, 64));
                same(customer.trade(TradeLine.of(i, offer, offer.getResult().getCount(), List.of())), TradeReason.OK, "buying from " + name);
                traded++;
                break;
            }
            customer.close();
            Villager out = stand.dismisses();
            same(offers(out), before, "offers of " + name);
            same(out.getVillagerData().getLevel(), merchantLevel, "level of " + name + " outside");
            same(out.getVillagerData().getProfession(), profession(name), "profession");
            same(stand.stall().look().data().form(), StallData.MARKET, "the stall after " + name);
            out.discard();
        }
        check(traded >= (professions.size() + 1) / 2, "only " + traded + " of them had something to sell for emeralds");
        TestMod.LOG.info("[INFO] v15: {} of {} have sold something", traded, professions);
    }

    /** The data of a stall from before this version: its merchant stands at a market stall. */
    private static void upgraded(StallStaffTests.Stand stand, List<ResourceLocation> professions) {
        for (ResourceLocation name : professions) {
            Villager villager = stand.villager(profession(name), 4);
            ((com.drehverschluss.tradescope.mixin.VillagerAccessor) villager).tradescope$decayGossip(); // it was in the world for a while, its clock runs
            CompoundTag before = StallStaffTests.data(villager);
            stand.takesIn(villager);
            StallEntity stall = stand.stall();
            CompoundTag old = CopyTests.saved(stall);
            old.getCompound("stall").remove("form"); // the market stall is not written
            var chunk = stand.level.getChunkAt(stand.main);
            chunk.removeBlockEntity(stand.main);
            chunk.setBlockEntity(CopyTests.loaded(stall, old));
            same(stand.stall().look().data().form(), StallData.MARKET, "as it was saved");
            Mods.call(StallEntity.class, "tick", stand.level, stand.main, stand.level.getBlockState(stand.main), stand.stall());
            same(stand.stall().look().data().form(), name, "one tick later");
            same(stand.stall().look().data().tier(), 4, "level");
            same(stand.stall().look().data().keeper(), StallData.Keeper.VILLAGER, "who is there");
            StallStaffTests.sameData(StallStaffTests.data(stand.worker()), before, name + " with the new stall");
            int version = stand.stall().version();
            Mods.call(StallEntity.class, "tick", stand.level, stand.main, stand.level.getBlockState(stand.main), stand.stall());
            check(stand.stall().version() - version <= 1, "it changes again and again");
            Villager out = stand.dismisses();
            StallStaffTests.sameData(StallStaffTests.data(out), before, name + " outside");
            same(stand.stall().look().data().form(), StallData.MARKET, "the stall is a market stall again");
            out.discard();
        }
    }

    private static int[] lit(Scene scene, BlockPos main) {
        int[] light = new int[StallSpace.PARTS];
        for (int part = 0; part < light.length; part++) light[part] = scene.level.getBlockState(main.offset(StallSpace.offset(Direction.NORTH, part))).getValue(StallBlock.LIGHT);
        return light;
    }

    private static void lights(Scene scene, List<ResourceLocation> professions) {
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        long day = scene.level.getDayTime();
        try {
            for (ResourceLocation name : professions) for (int tier = 1; tier <= StallData.TIERS; tier++) {
                String what = name + " " + tier;
                StallForm.Tier size = StallForm.get(scene.level.registryAccess(), name).tiers().get(tier - 1);
                same(size.lights().stream().map(StallForm.Light::level).distinct().sorted().toList(), LIGHTS.get(name).get(tier - 1), "light of " + what);
                for (StallForm.Light one : size.lights()) same(one.night(), EVENING.contains(name.getPath()), "only in the evening, " + what);
                if (size.lights().isEmpty()) continue;
                for (boolean night : new boolean[] {false, true}) for (StallData.Light light : StallData.Light.values()) {
                    scene.level.setDayTime(night ? 18_000 : 6_000);
                    scene.level.updateSkyBrightness();
                    same(scene.level.isDay(), !night, "day");
                    Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withForm(name).withTier(tier).withLight(light));
                    int[] found = lit(scene, main);
                    Shine shine = Shine.of(light, night);
                    if (light == StallData.Light.OFF) same(Arrays.stream(found).sum(), 0, what + ": light that is turned off");
                    for (StallForm.Light one : size.lights()) {
                        if (shine.lights(one.night())) check(found[one.part()] >= one.level(), what + ": too dark at " + one + ", " + light + ", night " + night);
                        else if (size.lamps().stream().noneMatch(lamp -> lamp.part() == one.part())) same(found[one.part()], 0, what + ": it burns at " + one + ", " + light + ", night " + night);
                    }
                    StallTests.sweep(scene.level, main);
                    StallTests.floor(scene.level, scene.origin);
                }
            }
        } finally {
            scene.level.setDayTime(day);
            scene.level.updateSkyBrightness();
            StallTests.sweep(scene.level, main);
        }
    }

    /** Nobody finds one of them, and a stall that had one shows the market stall. */
    private static void missing(Scene scene, String mod) {
        var registries = scene.level.registryAccess();
        List<ResourceLocation> all = StallForm.all(registries);
        same(all.size(), forms(), "forms to choose from");
        check(all.stream().noneMatch(form -> form.getNamespace().equals(mod)), "a stall of " + mod + ": " + all);
        BlockPos main = StallTests.floor(scene.level, scene.origin);
        try {
            for (ResourceLocation name : of(mod)) {
                same(StallForm.known(registries, name), StallData.MARKET, "form of " + name);
                StallEntity stall = Stalls.place(scene.level, main, Direction.NORTH, StallData.NEW.withForm(name).withTier(5));
                check(stall.tier() == StallForm.get(registries, StallData.MARKET).tiers().get(4), name + " is no market stall");
                // It stood here with its merchant, then the mod was taken away
                CompoundTag tag = CopyTests.saved(stall), worker = new CompoundTag(), villager = new CompoundTag(), data = new CompoundTag();
                data.putString("profession", name.toString());
                data.putString("type", "minecraft:plains");
                data.putInt("level", 5);
                villager.put("VillagerData", data);
                villager.putUUID("UUID", java.util.UUID.randomUUID());
                worker.put("villager", villager);
                worker.putString("form", StallData.MARKET.toString());
                tag.put("worker", worker);
                tag.getCompound("stall").putString("keeper", "villager");
                var chunk = scene.level.getChunkAt(main);
                chunk.removeBlockEntity(main);
                chunk.setBlockEntity(CopyTests.loaded(stall, tag));
                StallEntity again = (StallEntity) scene.level.getBlockEntity(main);
                for (int i = 0; i < 3; i++) Mods.call(StallEntity.class, "tick", scene.level, main, scene.level.getBlockState(main), again);
                check(again.tier() == StallForm.get(registries, StallData.MARKET).tiers().get(again.look().data().tier() - 1), name + " is no market stall after loading");
                same(again.worker().missing(), name, "the mod of its profession");
                check(!again.worker().works() && !again.isSomebodyThere(), name + " stands there without its mod");
                again.getUpdateTag(registries);
                same(CopyTests.saved(again).getCompound("worker").getCompound("villager"), villager, "data of the " + name + " without its mod");
                StallTests.sweep(scene.level, main);
                StallTests.floor(scene.level, scene.origin);
            }
        } finally {
            StallTests.sweep(scene.level, main);
        }
    }
}
