package com.drehverschluss.tradescope.client.config;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;

/**
 * One value on a {@link SettingsScreen}: its texts, how to read and write it, its default and when it is locked. Knows
 * nothing about where the value is stored.
 *
 * @param <T> must be immutable and have a useful equals
 */
public final class Setting<T> {
    /** How long a value the screen wrote earlier may show up again before it counts: the file is then just being read behind it. */
    private static final int ECHO_TICKS = 20;

    private final Component name;
    private final Component summary;
    private final Component details;
    private final Supplier<T> reader;
    private final Consumer<T> writer;
    private final Runnable saver;
    private final T defaultValue;
    private Supplier<Component> noEffect = () -> null;
    private Supplier<Component> notAllowed = () -> null;
    private Supplier<Component> note = () -> null;

    private T shown;
    // What Cancel goes back to.
    private T opened;
    private final Set<T> written = new HashSet<>();
    private int echoTicks;

    /**
     * @param name    short name of the row
     * @param summary a few words below the name, cut off if there is no room
     * @param details the whole explanation for the tooltip
     * @param writer  changes the value in memory, so it takes effect at once; must not save
     * @param saver   writes the file; settings of the same file share the same object, so they are saved together
     */
    public Setting(Component name, Component summary, Component details, Supplier<T> reader, Consumer<T> writer, Runnable saver, T defaultValue) {
        this.name = name;
        this.summary = summary;
        this.details = details;
        this.reader = reader;
        this.writer = writer;
        this.saver = saver;
        this.defaultValue = defaultValue;
        this.shown = reader.get();
        this.opened = this.shown;
    }

    /**
     * Locks the row while the value has no effect, for example because what it belongs to is turned off. Defaults still resets it.
     *
     * @param reason asked all the time; why it has no effect now, or null if it has
     */
    public Setting<T> lockedWhile(Supplier<Component> reason) {
        this.noEffect = reason;
        return this;
    }

    /**
     * Locks the row while this player may not change the value, for example because it belongs to the server. Nothing writes it then.
     *
     * @param reason asked all the time; why it may not be changed now, or null if it may
     */
    public Setting<T> deniedWhile(Supplier<Component> reason) {
        this.notAllowed = reason;
        return this;
    }

    /**
     * Something the player has to know right now, in place of the summary.
     *
     * @param note asked all the time; null for nothing
     */
    public Setting<T> noteWhile(Supplier<Component> note) {
        this.note = note;
        return this;
    }

    @Nullable
    Component note() {
        return this.note.get();
    }

    /** Is the value another one than when the screen was opened? */
    public boolean isChanged() {
        return !Objects.equals(this.shown, this.opened);
    }

    public Component name() {
        return this.name;
    }

    public Component summary() {
        return this.summary;
    }

    public Component details() {
        return this.details;
    }

    public T value() {
        return this.shown;
    }

    @Nullable
    public Component lockReason() {
        Component denied = this.notAllowed.get();
        return denied != null ? denied : this.noEffect.get();
    }

    /** The player changed the value: in effect and saved at once. */
    public void change(T value) {
        if (this.write(value)) {
            this.saver.run();
        }
    }

    Runnable saver() {
        return this.saver;
    }

    /** @return whether the value was another one before and now has to be saved */
    boolean write(T value) {
        if (Objects.equals(value, this.shown) && Objects.equals(value, this.reader.get())) {
            return false;
        }
        this.shown = value;
        this.written.add(value);
        this.echoTicks = 0;
        this.writer.accept(value);
        return true;
    }

    boolean writeDefault() {
        return this.notAllowed.get() == null && this.write(this.defaultValue);
    }

    boolean writeOpened() {
        return this.notAllowed.get() == null && this.write(this.opened);
    }

    /**
     * Once per tick: notices values that were changed somewhere else, such as by hand in the file. They are shown, and Cancel
     * keeps them. Config libraries often read the file again right after it was saved, and while the player goes on changing
     * things, that can briefly bring back an older value of this screen; such an echo is ignored.
     */
    void checkOutside() {
        T now = this.reader.get();
        if (Objects.equals(now, this.shown)) {
            this.echoTicks = 0;
            return;
        }
        boolean ownValue = this.written.contains(now) || (!this.written.isEmpty() && Objects.equals(now, this.opened));
        if (ownValue && ++this.echoTicks < ECHO_TICKS) {
            return;
        }
        this.echoTicks = 0;
        this.shown = now;
        if (!ownValue) {
            this.opened = now;
        }
    }
}
