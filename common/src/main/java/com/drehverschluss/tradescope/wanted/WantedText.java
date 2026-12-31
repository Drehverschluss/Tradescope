package com.drehverschluss.tradescope.wanted;

import com.drehverschluss.tradescope.Percent;
import com.drehverschluss.tradescope.wanted.Condition.AtLeast;
import com.drehverschluss.tradescope.wanted.Condition.Exactly;
import com.drehverschluss.tradescope.wanted.Condition.Is;
import com.drehverschluss.tradescope.wanted.Condition.None;
import com.drehverschluss.tradescope.wanted.Condition.Parts;
import com.drehverschluss.tradescope.wanted.Condition.Range;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;

/** What a condition says, for players. */
final class WantedText {
    private WantedText() {}

    static Component of(Condition condition, @Nullable Property property) {
        return switch (condition) {
            case Condition.Filter filter -> filter.name() == null ? Component.translatable("tradescope.wanted.filter") : Component.literal(filter.name());
            case None none -> text("none");
            case Is is -> text(is.on() ? "yes" : "no");
            case Exactly exactly when exactly.range() != null && (property == null || property.known().isEmpty()) -> range(exactly.range(), property != null && property.isDurability());
            case Exactly exactly -> name(exactly.names().getFirst(), property);
            case AtLeast least when least.of().isEmpty() -> least.min() == 1 ? text("any") : text("some", least.min());
            case AtLeast least when least.min() == least.of().size() -> list(least.of(), property, ", ");
            case AtLeast least when least.min() == 1 -> list(least.of(), property, " / ");
            case AtLeast least -> text("least", least.min(), list(least.of(), property, ", "));
            case Parts parts -> ComponentUtils.formatList(parts.all().entrySet(), Component.literal(", "), part -> part(part, property));
        };
    }

    /** The same in a few letters: "4-7", "4+", "Epic". */
    static Component brief(Condition condition, Property property) {
        return switch (condition) {
            case Exactly exactly when exactly.range() != null && property.known().isEmpty() -> brief(exactly.range(), property.isDurability() ? "%" : "");
            case None none when property.several() -> Component.literal("0");
            case AtLeast least when least.of().isEmpty() -> least.min() == 1 ? property.title() : Component.literal(least.min() + "+");
            case AtLeast least when least.of().size() == 1 -> brief(least.of().getFirst(), property);
            case Parts parts when parts.all().size() == 1 && parts.all().values().iterator().next() instanceof Exactly exactly && exactly.range() != null ->
                Component.empty().append(name(parts.all().keySet().iterator().next(), property)).append(" ").append(brief(exactly.range(), ""));
            case AtLeast least when least.of().size() > 1 && least.min() < least.of().size() && least.min() > 1 -> Component.literal(least.min() + "/" + least.of().size());
            default -> of(condition, property);
        };
    }

    private static Component brief(Range range, String end) {
        return Component.literal(range.max() == null ? Value.text(range.min()) + end + "+" : range.max() == range.min() ? Value.text(range.min()) + end : Value.text(range.min()) + "-" + Value.text(range.max()) + end);
    }

    private static Component part(Map.Entry<String, Condition> part, @Nullable Property property) {
        return Component.empty().append(name(part.getKey(), property)).append(" ").append(of(part.getValue(), null));
    }

    private static Component list(List<Condition> all, @Nullable Property property, String between) {
        return ComponentUtils.formatList(all, Component.literal(between), one -> of(one, property));
    }

    private static Component name(String name, @Nullable Property property) {
        return property == null ? Component.literal(name) : property.nameOf(name);
    }

    private static Component range(Range range, boolean percent) {
        Component min = number(range.min(), percent);
        if (range.max() == null) return text("from", min);
        return range.min() == range.max() ? min : text("range", Value.text(range.min()), number(range.max(), percent));
    }

    private static Component number(double number, boolean percent) {
        return percent ? Percent.of(Value.text(number)) : Component.literal(Value.text(number));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("tradescope.wanted." + key, args);
    }
}
