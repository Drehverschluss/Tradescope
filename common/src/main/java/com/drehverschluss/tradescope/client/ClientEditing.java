package com.drehverschluss.tradescope.client;

import com.drehverschluss.tradescope.client.editor.Draft;
import com.drehverschluss.tradescope.client.editor.MatchDraft;
import com.drehverschluss.tradescope.client.editor.TemplateStore;
import com.drehverschluss.tradescope.client.screen.EditorScreen;
import com.drehverschluss.tradescope.client.screen.TradeScreen;
import com.drehverschluss.tradescope.network.EditorAnswer;
import com.drehverschluss.tradescope.network.EditorDraft;
import com.drehverschluss.tradescope.network.EditorRequest;
import com.drehverschluss.tradescope.network.EditorRequest.Action;
import com.drehverschluss.tradescope.network.PropertyRequest;
import com.drehverschluss.tradescope.network.TemplateRequest;
import com.drehverschluss.tradescope.network.TraderState;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.wanted.ClientProperties;
import com.drehverschluss.tradescope.wanted.Template;
import com.google.gson.JsonObject;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.MerchantMenu;

/** The client side of the editor: requests, answers, and drafts whose window was closed before they were saved. */
public final class ClientEditing {
    /** Until the game is closed, by server and trader. */
    private static final Map<String, Draft> KEPT = new HashMap<>();
    private static WeakReference<MerchantMenu> asked = new WeakReference<>(null);
    /** The last editor that was in front. */
    private static WeakReference<EditorScreen> editor = new WeakReference<>(null);
    /** On its way to the server. */
    @Nullable
    private static Draft sent;

    private ClientEditing() {}

    /** Does the player see the button? The server checks everything again. */
    public static boolean isPossible(MerchantMenu menu) {
        var player = Minecraft.getInstance().player;
        return player != null && player.isCreative() && ClientTrading.state(menu).map(TraderState::editor).orElse(false);
    }

    /** The server has not answered yet. */
    public static boolean isWaiting(MerchantMenu menu) {
        return asked.get() == menu;
    }

    private static boolean ask(MerchantMenu menu, Action action, String base) {
        if (!Services.NETWORK.sendToServer(new EditorRequest(menu.containerId, action, base))) return false;
        asked = new WeakReference<>(menu);
        return true;
    }

    public static boolean open(MerchantMenu menu) {
        return ask(menu, Action.OPEN, "");
    }

    public static boolean restore(MerchantMenu menu, String base) {
        return ask(menu, Action.RESTORE, base);
    }

    public static boolean roll(MerchantMenu menu) {
        return ask(menu, Action.ROLL, "");
    }

    /** Only what has changed. @param everybody all merchants of this kind */
    public static boolean rollChanged(MerchantMenu menu, boolean everybody) {
        return ask(menu, everybody ? Action.ROLL_EVERYBODY : Action.ROLL_CHANGED, "");
    }

    /** False if the draft is too large. */
    public static boolean save(MerchantMenu menu, Draft draft, boolean confirmed) {
        List<EditorDraft> parts = EditorDraft.of(menu.containerId, draft.base(), confirmed, draft.write().toString());
        if (parts.isEmpty() || !parts.stream().allMatch(Services.NETWORK::sendToServer)) return false;
        asked = new WeakReference<>(menu);
        sent = draft;
        return true;
    }

    public static void receive(EditorAnswer answer) {
        Result result = answer.result();
        if (result.kind() == Kind.SAVED && sent != null) KEPT.values().remove(sent); // the window was closed in the meantime
        sent = null;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !(minecraft.player.containerMenu instanceof MerchantMenu menu) || menu.containerId != answer.containerId()) return;
        asked = new WeakReference<>(null);
        EditorScreen behind = ClientEditing.editor.get();
        if (minecraft.screen instanceof EditorScreen editor) editor.receive(result);
        else if (behind != null && behind.isBehind()) behind.receiveLater(result);
        else if (minecraft.screen instanceof TradeScreen window) {
            if (result.kind() == Kind.OPENED) result.file().ifPresent(file -> {
                window.putBackHand();
                minecraft.setScreen(new EditorScreen(window, file));
            });
            else result.message().ifPresent(message -> window.showNotice(message, result.kind() == Kind.ROLLED ? ChatFormatting.GREEN : ChatFormatting.RED));
        }
    }

    /** The same in every window of an editor: the server keeps them, and answers everybody with the new list. */
    public static TemplateStore templates(MerchantMenu menu) {
        return new TemplateStore() {
            @Override
            public List<Template> all() {
                return ClientProperties.templates();
            }

            @Override
            public void save(String name, JsonObject with, boolean overwrite) {
                Services.NETWORK.sendToServer(new TemplateRequest(menu.containerId, overwrite ? TemplateRequest.Action.OVERWRITE : TemplateRequest.Action.SAVE, name, with.toString()));
            }

            @Override
            public void delete(Template template) {
                Services.NETWORK.sendToServer(new TemplateRequest(menu.containerId, TemplateRequest.Action.DELETE, template.id(), ""));
            }
        };
    }

    /** Gives a value of a mod a name, for everybody. */
    public static void name(MerchantMenu menu, MatchDraft.Row row, String name) {
        String text = row.property.text();
        Services.NETWORK.sendToServer(new PropertyRequest(menu.containerId, row.property.components().getFirst(), row.place(), name, Optional.ofNullable(text != null && text.length() <= 256 ? text : null), row.asked instanceof MatchDraft.Names names && names.several));
    }

    public static void propertiesChanged() {
        if (editor.get() instanceof EditorScreen window) window.propertiesChanged();
    }

    // ---------------------------------------------------------------- drafts

    /** The config folder is the same for all worlds of this computer. */
    private static String key(ResourceLocation trader) {
        var server = Minecraft.getInstance().getCurrentServer();
        return (server == null ? "" : server.ip) + " " + trader;
    }

    public static void keep(Draft draft) {
        KEPT.put(key(draft.file().trader()), draft);
    }

    /** The window of this draft is in front, for the first time or again. */
    public static void shown(EditorScreen window, Draft draft) {
        editor = new WeakReference<>(window);
        KEPT.values().remove(draft);
    }

    /** Takes the draft out, whoever asks decides what becomes of it. */
    public static Optional<Draft> takeKept(EditorFile file) {
        return Optional.ofNullable(KEPT.remove(key(file.trader())));
    }
}
