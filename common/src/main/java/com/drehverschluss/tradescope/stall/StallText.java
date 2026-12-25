package com.drehverschluss.tradescope.stall;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringUtil;
import net.minecraft.world.item.DyeColor;

/** The own text of the owner above the stall: plain text and a color for each line, never a component from a client. Without any letter the usual text is shown. */
public record StallText(List<Line> lines) {
    public static final int LINES = 4;
    /** More than the narrowest letters need for a whole line. The server knows no fonts, the client cuts at {@link #WIDTH}. */
    public static final int MAX_LENGTH = 64;
    /** Pixels, the same as on a sign of the game: SignBlockEntity.getMaxTextLineWidth. */
    public static final int WIDTH = 90;
    private static final int ZERO_WIDTH_JOINER = 0x200D;

    public record Line(String text, DyeColor color, boolean bold, boolean italic) {
        public static final Line EMPTY = new Line("", DyeColor.WHITE, false, false);
        static final Codec<Line> CODEC = RecordCodecBuilder.create(line -> line.group(
            Codec.string(0, MAX_LENGTH).optionalFieldOf("text", "").forGetter(Line::text), DyeColor.CODEC.optionalFieldOf("color", DyeColor.WHITE).forGetter(Line::color),
            Codec.BOOL.optionalFieldOf("bold", false).forGetter(Line::bold), Codec.BOOL.optionalFieldOf("italic", false).forGetter(Line::italic)).apply(line, Line::new));
        static final StreamCodec<ByteBuf, Line> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(MAX_LENGTH), Line::text, DyeColor.STREAM_CODEC, Line::color, ByteBufCodecs.BOOL, Line::bold, ByteBufCodecs.BOOL, Line::italic, Line::new);

        public Component component() {
            return Component.literal(text).withStyle(style -> style.withColor(color.getTextColor()).withBold(bold).withItalic(italic));
        }

        public Line withText(String text) {
            return new Line(text, color, bold, italic);
        }

        /** Without color codes, control characters and marks that turn the direction of writing. */
        private Line clean() {
            String clean = StringUtil.filterText(text).codePoints().filter(c -> switch (Character.getType(c)) {
                case Character.CONTROL, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SURROGATE -> false;
                case Character.FORMAT -> c == ZERO_WIDTH_JOINER;
                default -> true;
            }).mapToObj(Character::toString).collect(Collectors.joining());
            return withText(StringUtil.isBlank(clean) ? "" : clean);
        }
    }

    public static final StallText EMPTY = new StallText(List.of());
    public static final Codec<StallText> CODEC = Line.CODEC.listOf(0, LINES).xmap(StallText::new, StallText::lines);
    public static final StreamCodec<ByteBuf, StallText> STREAM_CODEC = Line.STREAM_CODEC.apply(ByteBufCodecs.list(LINES)).map(StallText::new, StallText::lines);

    public StallText {
        lines = List.copyOf(lines);
    }

    public Line line(int index) {
        return index < lines.size() ? lines.get(index) : Line.EMPTY;
    }

    public boolean isEmpty() {
        return lines.stream().allMatch(line -> line.text.isEmpty());
    }

    /** What the server keeps of what a client has sent. */
    public StallText clean() {
        StallText clean = new StallText(lines.stream().map(Line::clean).toList());
        return clean.isEmpty() ? EMPTY : clean;
    }

    /** From the first to the last line with letters. An empty one in between stays, like on a sign. */
    public List<Line> shown() {
        int first = 0, last = lines.size();
        while (first < last && lines.get(first).text.isEmpty()) first++;
        while (last > first && lines.get(last - 1).text.isEmpty()) last--;
        return lines.subList(first, last);
    }
}
