package forge.ai.politics;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import forge.util.FileUtil;

/**
 * What the characters remember of earlier games, and the switches of the politics, in one small text file in the user's
 * folder. Without a file (tests, simulations) nothing is remembered and nothing is written.
 */
public final class TableMemory {
    /** What one character remembers about one other player. */
    public static final class Record {
        public int games;
        /** Games the other one won. */
        public int theyWon;
        public int iWon;
        public int theyKilledMe;
        public int iKilledThem;
        public int theyBrokeTheirWord;
        /** How the character felt about them at the end of the last game, -100 (hate) to 100. */
        public int feeling;
        /** The most telling thing that happened in the last game, the name of one of {@link Lines.When}, or empty. */
        public String last = "";
        /** The commander they won with most recently, and how often in a row. */
        public String commander = "";
        public int commanderWins;

        private String write() {
            return String.join("\t", String.valueOf(games), String.valueOf(theyWon), String.valueOf(iWon), String.valueOf(theyKilledMe),
                    String.valueOf(iKilledThem), String.valueOf(theyBrokeTheirWord), String.valueOf(feeling), last, clean(commander),
                    String.valueOf(commanderWins));
        }

        private static Record read(final String[] f, final int from) {
            final Record r = new Record();
            r.games = Integer.parseInt(f[from]);
            r.theyWon = Integer.parseInt(f[from + 1]);
            r.iWon = Integer.parseInt(f[from + 2]);
            r.theyKilledMe = Integer.parseInt(f[from + 3]);
            r.iKilledThem = Integer.parseInt(f[from + 4]);
            r.theyBrokeTheirWord = Integer.parseInt(f[from + 5]);
            r.feeling = Math.max(-100, Math.min(100, Integer.parseInt(f[from + 6])));
            r.last = f[from + 7];
            r.commander = f[from + 8];
            r.commanderWins = Integer.parseInt(f[from + 9]);
            return r;
        }
    }

    private static final int FIELDS = 12;
    private static File file;
    private static boolean loaded;
    private static boolean politics = true;
    private static boolean remember = true;
    private static final Map<String, Map<String, Record>> RECORDS = new TreeMap<>();

    private TableMemory() {
    }

    /** Where to keep the memory. Null: nowhere. */
    public static synchronized void setFile(final File where) {
        file = where;
        loaded = false;
        politics = true;
        remember = true;
        RECORDS.clear();
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        if (file == null || !file.exists()) {
            return;
        }
        for (final String line : FileUtil.readFile(file)) {
            final String[] f = line.split("\t", -1);
            try {
                if (f.length == 2 && "politics".equals(f[0])) {
                    politics = Boolean.parseBoolean(f[1]);
                } else if (f.length == 2 && "memory".equals(f[0])) {
                    remember = Boolean.parseBoolean(f[1]);
                } else if (f.length == FIELDS) {
                    RECORDS.computeIfAbsent(f[0], k -> new TreeMap<>()).put(f[1], Record.read(f, 2));
                }
            } catch (final NumberFormatException e) {
                // a damaged line: that acquaintance starts over
            }
        }
    }

    private static void save() {
        if (file == null) {
            return;
        }
        final List<String> lines = new ArrayList<>();
        lines.add("politics\t" + politics);
        lines.add("memory\t" + remember);
        RECORDS.forEach((who, others) -> others.forEach((other, r) -> lines.add(who + "\t" + other + "\t" + r.write())));
        try {
            final File dir = file.getParentFile();
            if (dir != null) {
                dir.mkdirs();
            }
            FileUtil.writeFile(file, lines);
        } catch (final RuntimeException e) {
            System.err.println("The table's memory could not be saved: " + e);
        }
    }

    static String clean(final String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').trim();
    }

    public static synchronized boolean isPoliticsOn() {
        load();
        return politics;
    }

    public static synchronized void setPolitics(final boolean on) {
        load();
        politics = on;
        save();
        TableSigns.redraw();
    }

    /** Whether characters remember earlier games. */
    public static synchronized boolean isMemoryOn() {
        load();
        return remember && file != null;
    }

    public static synchronized void setMemory(final boolean on) {
        load();
        remember = on;
        save();
    }

    /** What a character remembers about somebody, null when they never met or memory is off. */
    static synchronized Record get(final String character, final String other) {
        return isMemoryOn() ? RECORDS.getOrDefault(clean(character), Map.of()).get(clean(other)) : null;
    }

    static synchronized void put(final String character, final String other, final Record r) {
        if (isMemoryOn()) {
            RECORDS.computeIfAbsent(clean(character), k -> new TreeMap<>()).put(clean(other), r);
        }
    }

    static synchronized void flush() {
        if (isMemoryOn()) {
            save();
        }
    }

    public static synchronized void forgetEverything() {
        load();
        RECORDS.clear();
        save();
    }

    /** What the characters remember, for people to read. */
    public static synchronized List<String> describe() {
        load();
        final List<String> out = new ArrayList<>();
        RECORDS.forEach((who, others) -> others.forEach((other, r) -> {
            final StringBuilder sb = new StringBuilder(who + " about " + other + ": " + r.games + (r.games == 1 ? " game" : " games"));
            sb.append(", ").append(other).append(" won ").append(r.theyWon).append(", ").append(who).append(" won ").append(r.iWon);
            if (r.theyKilledMe > 0) {
                sb.append(", knocked out by ").append(other).append(" ").append(times(r.theyKilledMe));
            }
            if (r.iKilledThem > 0) {
                sb.append(", knocked ").append(other).append(" out ").append(times(r.iKilledThem));
            }
            if (r.theyBrokeTheirWord > 0) {
                sb.append(", lied to ").append(times(r.theyBrokeTheirWord));
            }
            out.add(sb.append(". ").append(TablePolitics.mood(r.feeling)).append(".").toString());
        }));
        return out;
    }

    private static String times(final int n) {
        return n == 1 ? "once" : n == 2 ? "twice" : n + " times";
    }
}
