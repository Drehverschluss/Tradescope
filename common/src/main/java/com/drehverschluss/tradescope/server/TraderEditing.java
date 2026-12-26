package com.drehverschluss.tradescope.server;

import com.drehverschluss.tradescope.network.EditorDraft;
import com.drehverschluss.tradescope.network.EditorRequest;
import com.drehverschluss.tradescope.network.PropertyRequest;
import com.drehverschluss.tradescope.network.TemplateRequest;
import com.drehverschluss.tradescope.platform.Services;
import com.drehverschluss.tradescope.trade.TradeReason;
import com.drehverschluss.tradescope.trader.EditorFile;
import com.drehverschluss.tradescope.trader.EditorFiles;
import com.drehverschluss.tradescope.trader.EditorFiles.Kind;
import com.drehverschluss.tradescope.trader.EditorFiles.Result;
import com.drehverschluss.tradescope.trader.RollOrders;
import com.drehverschluss.tradescope.trader.Traders;
import com.drehverschluss.tradescope.wanted.PropertyFiles;
import com.drehverschluss.tradescope.wanted.TemplateFiles;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.Merchant;

/**
 * The server side of the editor. Every single request is checked: creative mode, the setting for operators, the open menu and the
 * merchant behind it. A client never names a trader or a path, it always gets the file of the merchant in front of the player.
 */
public final class TraderEditing {
    private static final int OPERATOR = 2;

    /** The parts of a draft that have arrived. */
    private static final class Upload {
        private final ByteArrayOutputStream content = new ByteArrayOutputStream();
        private int parts;
    }

    private static final Map<MerchantMenu, Upload> UPLOADS = new WeakHashMap<>();

    private TraderEditing() {}

    /** Why there is no editor for this player and this merchant, apart from the game mode. */
    @Nullable
    public static Component refusal(ServerPlayer player, Merchant merchant) {
        if (!EditorFiles.isSupported(merchant)) return Component.translatable("tradescope.editor.answer.not_supported");
        if (Services.CONFIG.editorOperatorsOnly() && !player.hasPermissions(OPERATOR)) return Component.translatable("tradescope.editor.answer.operators_only");
        return null;
    }

    @Nullable
    private static Component refusal(ServerPlayer player, int containerId) {
        TradeReason reason = MerchantSession.check(player, containerId);
        if (!reason.ok()) return reason.message();
        if (!player.isCreative()) return Component.translatable("tradescope.editor.answer.not_creative");
        return refusal(player, ((MerchantMenu) player.containerMenu).trader);
    }

    private static Result rolled(Optional<Component> news) {
        return new Result(Kind.ROLLED, news, Optional.empty(), false);
    }

    public static Result execute(ServerPlayer player, EditorRequest request) {
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) return Result.refused(refusal);
        MerchantMenu menu = (MerchantMenu) player.containerMenu;
        return switch (request.action()) {
            case OPEN -> EditorFiles.open(player, Traders.idOf(menu.trader));
            case RESTORE -> EditorFiles.restore(player, menu.trader, Traders.idOf(menu.trader), request.base());
            case ROLL -> {
                Reroll.everything(player, menu);
                yield rolled(Optional.empty());
            }
            case ROLL_CHANGED -> {
                Reroll.changed(player, menu);
                yield rolled(Optional.empty());
            }
            case ROLL_EVERYBODY -> {
                if (!EditorFiles.mayRollEverybody(player)) yield Result.refused(Component.translatable("tradescope.editor.answer.not_everybody"));
                RollOrders.Done done = RollOrders.give(player, Traders.idOf(menu.trader));
                Component news = Component.translatable("tradescope.editor.answer.everybody", done.rolled());
                yield rolled(Optional.of(done.unclear() == 0 ? news : Component.empty().append(news).append("\n").append(Component.translatable("tradescope.editor.answer.unclear", done.unclear()))));
            }
        };
    }

    /** Has this player a merchant in front of them whose editor they may use? */
    public static boolean isPossible(ServerPlayer player) {
        return player.containerMenu instanceof MerchantMenu menu && player.isCreative() && refusal(player, menu.trader) == null;
    }

    /** Templates belong to everybody, so the same rule counts as for a trader. Null if it was done. */
    @Nullable
    public static Component template(ServerPlayer player, TemplateRequest request) {
        Component refusal = refusal(player, request.containerId());
        if (refusal != null) return refusal;
        return request.action() == TemplateRequest.Action.DELETE ? TemplateFiles.delete(request.name())
            : TemplateFiles.save(request.name(), EditorFiles.parse(request.with().getBytes(StandardCharsets.UTF_8)), request.action() == TemplateRequest.Action.OVERWRITE);
    }

    /** A name for a value of a mod. Null if it was done. */
    @Nullable
    public static Component property(ServerPlayer player, PropertyRequest request) {
        Component refusal = refusal(player, request.containerId());
        return refusal != null ? refusal : PropertyFiles.write(player.server, request.component(), request.path(), request.name(), request.text().orElse(null), request.several());
    }

    /** Empty as long as parts are missing. */
    public static Optional<Result> receive(ServerPlayer player, EditorDraft part) {
        boolean last = part.part() == part.parts() - 1;
        Component refusal = refusal(player, part.containerId());
        if (refusal != null) {
            if (player.containerMenu instanceof MerchantMenu menu) UPLOADS.remove(menu);
            return last ? Optional.of(Result.refused(refusal)) : Optional.empty();
        }
        MerchantMenu menu = (MerchantMenu) player.containerMenu;
        if (part.part() == 0) UPLOADS.put(menu, new Upload());
        Upload upload = UPLOADS.get(menu);
        if (upload == null || part.part() != upload.parts || part.parts() < 1 || part.parts() > EditorDraft.MAX_PARTS || part.part() >= part.parts()
            || upload.content.size() + part.content().length > EditorFile.MAX_SIZE) {
            UPLOADS.remove(menu);
            return last || part.parts() < 1 || part.part() >= part.parts() ? Optional.of(Result.refused(Component.translatable("tradescope.editor.answer.no_draft"))) : Optional.empty();
        }
        upload.content.writeBytes(part.content());
        upload.parts++;
        if (!last) return Optional.empty();
        UPLOADS.remove(menu);
        return Optional.of(EditorFiles.save(player, menu.trader, Traders.idOf(menu.trader), part.base(), part.confirmed(), upload.content.toByteArray()));
    }

    public static void closed(MerchantMenu menu) {
        UPLOADS.remove(menu);
    }
}
