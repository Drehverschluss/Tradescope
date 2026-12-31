package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.coin.Coins;
import com.drehverschluss.tradescope.client.items.ItemLists;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.MysteryScreen;
import com.drehverschluss.tradescope.mystery.Mystery;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryAnswer.Kind;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.network.MysteryShelf;
import com.drehverschluss.tradescope.network.MysteryShelf.Entry;
import com.drehverschluss.tradescope.platform.Services;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;

/** All mystery goods this player may take and change: for the creative inventory, lists of items, the editor and their own window. Empty for everybody else. */
public final class ClientMysteries {
    public static final ResourceKey<CreativeModeTab> TAB = ResourceKey.create(Registries.CREATIVE_MODE_TAB, ResourceLocation.fromNamespaceAndPath(com.drehverschluss.tradescope.Constants.MOD_ID, com.drehverschluss.tradescope.Constants.MOD_ID));

    private static MysteryShelf shelf = MysteryShelf.NOTHING;
    /** The editor has asked, not an item in the hand: whoever wants to know the name of new goods made there. */
    @Nullable
    private static Consumer<String> asked;

    private ClientMysteries() {}

    public static void clear() {
        shelf = MysteryShelf.NOTHING;
        asked = null;
    }

    public static List<Entry> all() {
        return shelf.entries();
    }

    /** Null if this player does not know them, or if they are gone. */
    @Nullable
    public static Entry find(String goods) {
        return shelf.entries().stream().filter(entry -> entry.item().goods().equals(goods)).findFirst().orElse(null);
    }

    public static ItemStack item(Entry entry) {
        ItemStack stack = new ItemStack(Mystery.item);
        stack.set(Mystery.DATA, entry.item());
        return stack;
    }

    /** What lies in the creative inventory: the empty one first. */
    public static List<ItemStack> items() {
        List<ItemStack> items = new ArrayList<>();
        if (!shelf.open()) return items;
        items.add(new ItemStack(Mystery.item));
        shelf.entries().forEach(entry -> items.add(item(entry)));
        return items;
    }

    static void receive(MysteryShelf now) {
        if (now.equals(shelf)) return;
        List<ItemStack> before = items();
        shelf = now;
        rebuildTabs();
        ItemLists.changed(before, items());
    }

    /** The game only makes them again if it notices a change, and it knows nothing about this one. */
    static void rebuildTabs() {
        Minecraft minecraft = Minecraft.getInstance();
        CreativeModeTab own = BuiltInRegistries.CREATIVE_MODE_TAB.get(TAB), search = CreativeModeTabs.searchTab();
        ClientPacketListener connection = minecraft.getConnection();
        if (own == null || connection == null || minecraft.player == null || search.getDisplayItems().isEmpty()) return; // nobody has opened it yet
        var parameters = new CreativeModeTab.ItemDisplayParameters(connection.enabledFeatures(), minecraft.player.canUseGameMasterBlocks() && minecraft.options.operatorItemsTab().get(), connection.registryAccess());
        List<ItemStack> coins = Coins.listed();
        own.buildContents(parameters);
        Coins.listed(coins);
        search.buildContents(parameters);
        List<ItemStack> all = List.copyOf(search.getDisplayItems());
        connection.searchTrees().updateCreativeTooltips(connection.registryAccess(), all);
        connection.searchTrees().updateCreativeTags(all);
    }

    /** Every kind with its picture and its name, for a list in a window. */
    public static ItemStack picture(String goods) {
        Entry entry = find(goods);
        return entry == null ? new ItemStack(Mystery.item) : item(entry);
    }

    // ---------------------------------------------------------------- the window

    /** Out of the editor, without the item in the hand. */
    public static void open(String goods, Consumer<String> becomes) {
        if (Services.NETWORK.sendToServer(MysteryRequest.open(goods))) asked = becomes;
    }

    static void receive(MysteryAnswer answer) {
        Minecraft minecraft = Minecraft.getInstance();
        Consumer<String> becomes = asked;
        if (minecraft.screen instanceof MysteryScreen window) {
            window.receive(answer);
            return;
        }
        if (minecraft.screen instanceof EditorScreen window && window.receive(answer)) return;
        if (MysteryScreen.receiveBehind(answer)) return;
        if (!answer.hand()) asked = null;
        if (minecraft.player == null || answer.kind() != Kind.OPENED && answer.kind() != Kind.REFUSED) return;
        EditorScreen editor = minecraft.screen instanceof EditorScreen screen ? screen : null;
        if (answer.kind() == Kind.REFUSED) {
            if (editor != null) answer.message().ifPresent(editor::showNotice);
        } else if (answer.hand() ? minecraft.screen == null : editor != null && becomes != null) answer.view().ifPresent(view -> {
            if (editor != null) editor.putBackHand();
            minecraft.setScreen(new MysteryScreen(answer.hand() ? null : editor, view, answer.hand() ? name -> {} : becomes));
        });
    }
}
