package forge.gui.card.creator;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Mana costs as people type them ("3RR", "{2}{W/U}", "x r") and as scripts write them ("3 R R", "2 WU", "X R"). */
public final class ManaText {
    private static final Pattern SYMBOL = Pattern.compile("\\{([^{}]+)\\}|([0-9]*[WUBRGCPS](?:/[WUBRGCP])+|2/[WUBRG])|(\\d+)|([WUBRGCXS])");

    private ManaText() { }

    /** The script form, "" for a blank cost, or null if part of it isn't mana. */
    public static String toScript(final String typed) {
        final String s = typed == null ? "" : typed.trim().toUpperCase(Locale.ROOT);
        if (s.isEmpty() || "NO COST".equals(s)) {
            return "";
        }
        final List<String> generic = new ArrayList<>();
        final List<String> rest = new ArrayList<>();
        final Matcher m = SYMBOL.matcher(s);
        int at = 0;
        // a script already writes hybrid mana as one word: "WU"
        if (s.matches("(?:(?:\\d+|X|[WUBRGCPS2]{1,3})(?: |$))+") && s.matches(".*\\b[WUBRGCPS2][WUBRGCP]\\b.*") && s.contains(" ")) {
            return s;
        }
        while (m.find()) {
            if (!s.substring(at, m.start()).isBlank()) {
                return null;
            }
            at = m.end();
            final String symbol = (m.group(1) != null ? m.group(1) : m.group()).replace("/", "").trim();
            if (!symbol.matches("\\d+|X|[WUBRGCS]|2[WUBRG]|[WUBRGCP]{2,3}")) {
                return null;
            }
            (symbol.matches("\\d+|X") ? generic : rest).add(symbol);
        }
        if (!s.substring(at).isBlank()) {
            return null;
        }
        generic.sort((a, b) -> Boolean.compare(!a.equals("X"), !b.equals("X")));
        generic.addAll(rest);
        return String.join(" ", generic);
    }

    /** "2 R" → "{2}{R}". Other costs, such as life or discards, are left out. */
    public static String toSymbols(final String script) {
        final StringBuilder sb = new StringBuilder();
        for (final String symbol : script.trim().split("\\s+")) {
            if (symbol.matches("[0-9WUBRGCXSPTQ]+")) {
                sb.append('{').append(symbol.length() == 2 && !symbol.matches("\\d+") ? symbol.charAt(0) + "/" + symbol.charAt(1) : symbol).append('}');
            } else {
                sb.append(symbol);
            }
        }
        return sb.toString();
    }
}
