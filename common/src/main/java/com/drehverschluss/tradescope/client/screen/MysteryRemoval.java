package com.drehverschluss.tradescope.client.screen;

import static com.drehverschluss.tradescope.client.screen.Hints.text;

import com.drehverschluss.tradescope.client.ClientMysteries;
import com.drehverschluss.tradescope.client.screen.EditorDialog.Choice;
import com.drehverschluss.tradescope.mystery.MysteryFiles;
import com.drehverschluss.tradescope.mystery.MysteryView;
import com.drehverschluss.tradescope.mystery.MysteryView.Origin;
import com.drehverschluss.tradescope.network.MysteryAnswer;
import com.drehverschluss.tradescope.network.MysteryRequest;
import com.drehverschluss.tradescope.network.MysteryShelf;
import com.drehverschluss.tradescope.platform.Services;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;

/**
 * The cross behind own mystery goods in a list. It does the same as the button in their window: a question that says which traders sell them, and the server keeps a copy. The server wants to know
 * what they looked like when somebody asked for that, so they are looked at first.
 */
final class MysteryRemoval {
    private final String id;
    private final ItemWindow<?> window;
    private final BiConsumer<Component, Choice[]> ask;
    private final Runnable closeDialog;
    /** What they were when the question was asked, null before that. */
    @Nullable
    private MysteryView view;
    private boolean waiting;

    MysteryRemoval(String id, ItemWindow<?> window, BiConsumer<Component, Choice[]> ask, Runnable closeDialog) {
        this.id = id;
        this.window = window;
        this.ask = ask;
        this.closeDialog = closeDialog;
        waiting = Services.NETWORK.sendToServer(MysteryRequest.open(id));
    }

    /** Only what somebody has made on this server. Whatever a mod or a data pack brings along can be put back in its window, but it is never gone. */
    static boolean isOwn(String id) {
        return id.startsWith(MysteryFiles.OWN + ":");
    }

    boolean isWaiting() {
        return waiting;
    }

    /** The question before anything is gone, the same everywhere. */
    static Component question(MysteryView view) {
        int sold = view.sold().size();
        Component more = view.origin() != Origin.OWN ? text("mystery.window.ask.restore") : sold == 0 ? text("mystery.window.ask.delete") : text(sold == 1 ? "mystery.window.ask.delete_sold_one" : "mystery.window.ask.delete_sold", sold);
        MutableComponent all = text("editor.roll.sure").withStyle(ChatFormatting.BOLD).append(Component.literal("\n").append(more).withStyle(style -> style.withBold(false)));
        MysteryShelf.Entry entry = ClientMysteries.find(view.id());
        if (view.origin() != Origin.OWN || entry == null || entry.sellers().isEmpty()) return all;
        return all.append(Component.literal("\n").append(text("editor.hint.mystery_sold_by", ComponentUtils.formatList(entry.sellers(), Component.literal(", ")))).withStyle(style -> style.withBold(false)));
    }

    /** True: the answer was about this and nothing else. */
    boolean receive(MysteryAnswer answer) {
        if (!waiting) return false;
        String about = answer.view().map(MysteryView::id).orElse("");
        switch (answer.kind()) {
            case OPENED -> {
                if (view != null || !about.isEmpty() && !about.equals(id)) return false;
                waiting = false;
                ask(answer.view().orElseThrow());
            }
            case CHANGED -> { // somebody else was faster: the question is about what there is now
                if (view == null) return false;
                waiting = false;
                window.play(SoundEvents.VILLAGER_NO);
                ask(answer.view().orElseThrow());
            }
            case DELETED, RESTORED -> {
                if (view == null) return false;
                waiting = false;
                window.play(SoundEvents.VILLAGER_YES);
                window.showNotice(text(answer.kind() == MysteryAnswer.Kind.DELETED ? "mystery.window.deleted" : "editor.answer.restored"), ChatFormatting.GREEN);
            }
            case REFUSED -> {
                waiting = false;
                window.play(SoundEvents.VILLAGER_NO);
                ask.accept(answer.message().orElse(Component.empty()), new Choice[] {new Choice(text("editor.ok"), closeDialog)});
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void ask(MysteryView now) {
        if (now.id().isEmpty()) {
            window.showNotice(text("mystery.window.deleted"), ChatFormatting.GREEN); // somebody else was faster
            return;
        }
        view = now;
        ask.accept(question(now), new Choice[] {new Choice(text(now.origin() == Origin.OWN ? "editor.delete" : "mystery.window.restore"), () -> {
            closeDialog.run();
            waiting = Services.NETWORK.sendToServer(new MysteryRequest(MysteryRequest.Action.DELETE, id, false, "", "", "", now.base()));
        }), new Choice(text("editor.cancel"), closeDialog)});
    }
}
