package com.drehverschluss.tradescope.stall;

import com.drehverschluss.tradescope.stall.StallForm.Control;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * The parts of one stall somebody can click. Both sides know which switches are off, and only that is ever saved: whatever is not named here is on. The server knows until when
 * a part takes no click, a client what has been clicked while it was looking.
 */
public final class ControlLog {
    /** Ticks between two clicks on something that does not move by itself. */
    static final int PRESSES = 5;
    private static final String OFF = "off";

    /**
     * @param number counts everything that has happened at this stall, @param on false: switched off
     * @param atOnce the client has not seen how it happened, @param at seconds on its clock
     */
    public record Moved(int number, boolean on, boolean atOnce, double at) {}

    private final Set<String> off = new TreeSet<>();
    /** Server only: name to the time of the game. Not saved. */
    private final Map<String, Long> busy = new HashMap<>();
    /** Client only: the last thing that has happened to each. */
    private final Map<String, Moved> moved = new HashMap<>();
    private int count;

    public boolean isOn(String control) {
        return !off.contains(control);
    }

    // ---------------------------------------------------------------- server

    /** @return false: it is still moving, so this click does nothing */
    boolean click(String name, Control control, long now) {
        long until = busy.getOrDefault(name, now), length = length(control, isOn(name));
        if (now < until && until - now <= 20 * 3600) return false;
        busy.put(name, now + length);
        if (control.isSwitch() && !off.remove(name)) off.add(name);
        return true;
    }

    private static long length(Control control, boolean isOn) {
        if (!control.isSwitch() && !control.moves()) return PRESSES;
        return Math.max(PRESSES, (long) Math.ceil((control.isSwitch() && isOn ? control.off().get() : control.on()) * 20));
    }

    /** It is another stall to look at now. A switch only stays off if the new one has a switch with the same name. */
    void keepOnly(Map<String, Control> controls) {
        busy.clear();
        off.removeIf(name -> !controls.containsKey(name) || !controls.get(name).isSwitch());
    }

    /** The stall was built again somewhere else. */
    void moveFrom(ControlLog old) {
        off.clear();
        off.addAll(old.off);
    }

    // ---------------------------------------------------------------- client

    /** The server says that somebody has clicked. @param isSwitch otherwise nothing stays */
    public void happened(String name, boolean on, boolean isSwitch, double at) {
        if (isSwitch && on) off.remove(name);
        else if (isSwitch) off.add(name);
        moved.put(name, new Moved(++count, on, false, at));
    }

    public Map<String, Moved> moved() {
        return moved;
    }

    public int count() {
        return count;
    }

    // ---------------------------------------------------------------- saving

    void save(CompoundTag tag) {
        if (off.isEmpty()) return;
        ListTag names = new ListTag();
        for (String name : off) names.add(StringTag.valueOf(name));
        tag.put(OFF, names);
    }

    /** @param same it still looks like the same stall. Then a client that has missed a click shows it as it is now */
    void load(CompoundTag tag, boolean same) {
        Collection<String> before = Set.copyOf(off);
        off.clear();
        for (Tag name : tag.getList(OFF, Tag.TAG_STRING)) off.add(name.getAsString());
        if (!same) {
            moved.clear();
            return;
        }
        for (String name : before) if (isOn(name)) moved.put(name, new Moved(++count, true, true, 0));
        for (String name : off) if (!before.contains(name)) moved.put(name, new Moved(++count, false, true, 0));
    }
}
