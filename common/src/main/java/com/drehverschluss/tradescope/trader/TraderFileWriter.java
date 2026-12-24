package com.drehverschluss.tradescope.trader;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Iterator;
import java.util.Map;

/** Writes a trader file the way a person would: one line for each entry. Everything in it is kept, also what Tradescope does not know. */
public final class TraderFileWriter {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private TraderFileWriter() {}

    public static String write(JsonObject file) {
        StringBuilder out = new StringBuilder();
        write(out, file, 0, false);
        return out.append('\n').toString();
    }

    private static void write(StringBuilder out, JsonElement value, int depth, boolean entry) {
        if (value instanceof JsonObject object && !object.isEmpty()) {
            String separator = entry ? " " : "\n" + "  ".repeat(depth + 1);
            out.append('{');
            for (Iterator<Map.Entry<String, JsonElement>> i = object.entrySet().iterator(); i.hasNext(); ) {
                Map.Entry<String, JsonElement> next = i.next();
                out.append(separator).append(GSON.toJson(next.getKey())).append(": ");
                write(out, next.getValue(), depth + 1, entry);
                if (i.hasNext()) out.append(',');
            }
            out.append(entry ? " " : "\n" + "  ".repeat(depth)).append('}');
        } else if (value instanceof JsonArray array && !array.isEmpty()) {
            boolean lines = !entry && array.get(0) instanceof JsonObject;
            out.append('[');
            for (int i = 0; i < array.size(); i++) {
                if (lines) out.append('\n').append("  ".repeat(depth + 1));
                else if (i > 0) out.append(' ');
                write(out, array.get(i), depth + 1, true);
                if (i < array.size() - 1) out.append(',');
            }
            out.append(lines ? "\n" + "  ".repeat(depth) : "").append(']');
        } else {
            out.append(GSON.toJson(value));
        }
    }
}
