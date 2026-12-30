package forge.gui.card.creator;

import forge.game.keyword.Keyword;
import forge.game.keyword.KeywordWithAmount;
import forge.game.keyword.KeywordWithCost;
import forge.game.keyword.KeywordWithCostAndAmount;
import forge.game.keyword.KeywordWithCostAndType;
import forge.game.keyword.KeywordWithType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** A keyword the form can add, with what has to be typed beside it. */
public final class KeywordChoice {
    /** What goes after the keyword's name in the script. */
    public enum Needs {
        NOTHING("", ""), AMOUNT("Number", "1"), COST("Cost", "2"), TYPE("What", "creature"),
        AMOUNT_COST("Number, then cost", "2 1R"), TYPE_COST("What, then cost", "land 2"), COLOR("From what", "red");

        public final String label;
        public final String example;

        Needs(final String label, final String example) {
            this.label = label;
            this.example = example;
        }
    }

    /** Keywords that only work beside a second face or extra script lines the form doesn't write. */
    private static final EnumSet<Keyword> LEFT_OUT = EnumSet.of(Keyword.UNDEFINED, Keyword.AFTERMATH, Keyword.AMPLIFY,
        Keyword.BACKUP, Keyword.BANDSWITH, Keyword.BEAM_ME_UP, Keyword.CHOOSE_A_BACKGROUND, Keyword.CIPHER, Keyword.COMPANION,
        Keyword.COMPLEATED, Keyword.CRAFT, Keyword.DAYBOUND, Keyword.DISTURB, Keyword.DOCTORS_COMPANION, Keyword.DOUBLE_AGENDA,
        Keyword.ENTWINE, Keyword.ESCALATE, Keyword.FUSE, Keyword.GIFT, Keyword.HAUNT, Keyword.HIDDEN_AGENDA, Keyword.LEVEL_UP,
        Keyword.MAYFLASHCOST, Keyword.MAYFLASHSAC, Keyword.MORE_THAN_MEETS_THE_EYE, Keyword.MUTATE, Keyword.NIGHTBOUND,
        Keyword.OVERLOAD, Keyword.PARADIGM, Keyword.PARTNER_WITH, Keyword.PROTOTYPE, Keyword.READ_AHEAD, Keyword.SPACE_SCULPTOR,
        Keyword.SPECIALIZE, Keyword.SPLICE, Keyword.SPREE, Keyword.STARTING_INTENSITY, Keyword.STATION, Keyword.STRIVE, Keyword.TIERED);

    /** The ones shown first, since most cards use nothing else. */
    public static final List<Keyword> COMMON = List.of(Keyword.FLYING, Keyword.FIRST_STRIKE, Keyword.DOUBLE_STRIKE,
        Keyword.TRAMPLE, Keyword.HASTE, Keyword.VIGILANCE, Keyword.LIFELINK, Keyword.DEATHTOUCH, Keyword.MENACE,
        Keyword.REACH, Keyword.HEXPROOF, Keyword.INDESTRUCTIBLE, Keyword.FLASH, Keyword.DEFENDER, Keyword.PROWESS);

    public final Keyword keyword;
    public final Needs needs;

    private KeywordChoice(final Keyword keyword) {
        this.keyword = keyword;
        this.needs = needsOf(keyword);
    }

    /** Every keyword the form can add, by name. */
    public static List<KeywordChoice> all() {
        final List<KeywordChoice> out = new ArrayList<>();
        for (final Keyword k : Keyword.getAllKeywords()) {
            if (!LEFT_OUT.contains(k)) {
                out.add(new KeywordChoice(k));
            }
        }
        out.sort(Comparator.comparing(k -> k.keyword.toString(), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    static Needs needsOf(final Keyword k) {
        switch (k) {
            case PROTECTION: return Needs.COLOR;
            case AFFINITY: case LANDWALK: return Needs.TYPE;
            case EQUIP: case KICKER: case WARD: case NINJUTSU: case MAYHEM: case EMERGE: return Needs.COST;
            case FIREBENDING: case MODULAR: case DEVOUR: case VANISHING: return Needs.AMOUNT;
            case SUSPEND: return Needs.AMOUNT_COST;
            case HEXPROOF: case TRAMPLE: case PARTNER: return Needs.NOTHING;
            default: break;
        }
        final Class<?> type = k.getType();
        if (type == KeywordWithCostAndAmount.class) {
            return Needs.AMOUNT_COST;
        } else if (type == KeywordWithCostAndType.class) {
            return Needs.TYPE_COST;
        } else if (type == KeywordWithAmount.class) {
            return Needs.AMOUNT;
        } else if (type == KeywordWithCost.class) {
            return Needs.COST;
        } else if (type == KeywordWithType.class) {
            return Needs.TYPE;
        }
        return Needs.NOTHING;
    }

    /** Something to type for this keyword, whole: "ward 2", "protection from red". */
    public String getExample() {
        final String example = switch (keyword) {
            case LANDWALK -> "islandwalk";
            case TYPECYCLING -> "islandcycling 2";
            case AFFINITY -> "affinity for artifacts";
            case OFFERING -> "offering goblin";
            default -> null;
        };
        return example != null ? example : (keyword + " " + (needs == Needs.COLOR ? "from " : "") + needs.example).trim().toLowerCase(Locale.ROOT);
    }

    /** Marks something typed that isn't a keyword, so it can stay in the box and be pointed out. */
    private static final String UNKNOWN = "?";

    static boolean isKnown(final String script) {
        return !script.startsWith(UNKNOWN);
    }

    static String join(final List<String> scripts) {
        return String.join(" & ", scripts.stream().filter(KeywordChoice::isKnown).collect(Collectors.toList()));
    }

    static void check(final List<String> scripts, final List<String> problems, final String where) {
        for (final String s : scripts) {
            if (!isKnown(s)) {
                String why = "Forge has no ability called \"" + s.substring(1) + "\".";
                try {
                    fromText(s.substring(1));
                } catch (final IllegalArgumentException e) {
                    why = e.getMessage();
                }
                problems.add(where + ": " + why);
            }
        }
    }

    /** The K: line for a keyword as typed: "ward 2", "swampwalk", "protection from red". Script is taken as it is. */
    public static String fromText(final String typed) {
        final String text = typed.trim().replaceAll("\\s+", " ");
        if (text.contains(":")) {
            return text;
        }
        final String lower = text.toLowerCase(Locale.ROOT);
        KeywordChoice found = null;
        for (final KeywordChoice k : all()) {
            final String name = k.keyword.toString().toLowerCase(Locale.ROOT);
            // the longest name wins, so "partner with" isn't read as "partner"
            if ((lower.equals(name) || lower.startsWith(name + " ")) && (found == null || name.length() > found.keyword.toString().length())) {
                found = k;
            }
        }
        if (found != null) {
            return found.toScript(text.substring(found.keyword.toString().length()).trim());
        }
        if (lower.matches("[a-z]+walk")) {
            return new KeywordChoice(Keyword.LANDWALK).toScript(lower.replaceFirst("walk$", ""));
        }
        if (lower.matches("[a-z]+cycling .+")) {
            return new KeywordChoice(Keyword.TYPECYCLING).toScript(lower.replaceFirst("cycling ", " "));
        }
        throw new IllegalArgumentException("Forge has no ability called \"" + text + "\".");
    }

    /** A box of keywords with commas between them. Ones that make no sense are kept, for {@link #check} to point out. */
    public static List<String> listFromText(final String typed) {
        final List<String> out = new ArrayList<>();
        for (final String part : typed.split(typed.contains(":") ? "\\s*;\\s*|,\\s+(?=[A-Za-z])" : "\\s*,\\s*")) {
            if (!part.isBlank()) {
                try {
                    out.add(fromText(part));
                } catch (final IllegalArgumentException e) {
                    out.add(UNKNOWN + part.trim());
                }
            }
        }
        return out;
    }

    public static String listToText(final List<String> scripts) {
        final List<String> out = new ArrayList<>();
        for (final String s : scripts) {
            String text = isKnown(s) ? textOf(s).replaceAll("[{}]+", " ").replace("—", " ").trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT) : s.substring(1);
            try {
                if (isKnown(s) && !fromText(text).equals(s)) {
                    text = s;
                }
            } catch (final IllegalArgumentException e) {
                text = s;
            }
            out.add(text);
        }
        return String.join(", ", out);
    }

    /** The reminder text with its blanks shown as X. */
    public String getHelp() {
        return keyword.getReminderText().replaceAll("\\{%?(?:\\d\\$)?%?d?:?([^{}%]*)\\}", "$1").replaceAll("%(?:\\d\\$)?[sd]", "X")
            .replace("CARDNAME", "This card");
    }

    /**
     * The script's K: line for what was typed, such as "Ward:2" or "Protection from red".
     *
     * @throws IllegalArgumentException with a message to show, if the typed part can't be used
     */
    public String toScript(final String typed) {
        final String name = keyword.toString();
        final String value = typed == null ? "" : typed.trim();
        switch (needs) {
            case AMOUNT:
                return name + ":" + amount(value);
            case COST:
                return name + ":" + cost(value);
            case TYPE:
                if (keyword == Keyword.LANDWALK || keyword == Keyword.OFFERING) {
                    return name + ":" + subtypeOrType(value);
                }
                return name + ":" + filter(value.replaceFirst("(?i)^for ", "")).toValid(false);
            case COLOR: {
                final String color = value.toLowerCase(Locale.ROOT).replaceFirst("^from ", "");
                if (color.matches("white|blue|black|red|green")) {
                    return "Protection from " + color;
                }
                final CardFilter f = filter(color);
                return "Protection:" + f.toValid(false) + ":" + f.pluralText();
            }
            case AMOUNT_COST: case TYPE_COST: {
                final String[] parts = value.split("\\s*[, —]\\s*", 2);
                if (parts.length < 2) {
                    throw new IllegalArgumentException(name + " needs two things after it, like: " + getExample());
                }
                return name + ":" + (needs == Needs.AMOUNT_COST ? amount(parts[0]) : subtypeOrType(parts[0])) + ":" + cost(parts[1]);
            }
            default:
                return name;
        }
    }

    private String amount(final String s) {
        if (!s.matches("\\d{1,3}")) {
            throw new IllegalArgumentException(keyword + " needs a whole number.");
        }
        return s;
    }

    private String cost(final String s) {
        final String cost = ManaText.toScript(s);
        if (cost == null || cost.isEmpty()) {
            throw new IllegalArgumentException(keyword + " needs a mana cost, such as 2 or 1 R.");
        }
        return cost;
    }

    private CardFilter filter(final String s) {
        final CardFilter f = CardFilter.parse(s);
        if (s.isEmpty() || !f.getUnknownWords().isEmpty()) {
            throw new IllegalArgumentException(s.isEmpty() ? keyword + " needs a type, such as creature."
                : "Forge doesn't know the word \"" + f.getUnknownWords().iterator().next() + "\".");
        }
        return f;
    }

    private String subtypeOrType(final String s) {
        final String valid = filter(s).toValid(false);
        return valid.startsWith("Card.") && !valid.contains("+") ? valid.substring("Card.".length()) : valid;
    }

    @Override
    public String toString() {
        return keyword.toString();
    }

    /** How a K: line reads on the card: "Ward:2" is "Ward {2}". */
    public static String textOf(final String script) {
        final String[] p = script.split(":");
        if (p.length == 1) {
            return capitalised(script);
        }
        final Keyword k = Keyword.smartValueOf(p[0]);
        if (k == Keyword.PROTECTION) {
            return "Protection from " + (p.length > 2 ? p[2] : p[1].toLowerCase(Locale.ROOT));
        }
        if (k == Keyword.LANDWALK) {
            return p[1] + "walk";
        }
        if (k == Keyword.AFFINITY) {
            return "Affinity for " + (p.length > 2 ? p[2] : CardFilter.parse(p[1]).pluralText());
        }
        if ("etbCounter".equals(p[0])) {
            return p.length > 4 ? p[4].replace("CARDNAME", "This card") : "Enters with " + p[2] + " " + CounterKind.textOf(p[1]) + " counters";
        }
        return switch (needsOf(k)) {
            case COST -> capitalised(p[0]) + " " + ManaText.toSymbols(p[1]);
            case AMOUNT_COST -> capitalised(p[0]) + " " + p[1] + "—" + (p.length > 2 ? ManaText.toSymbols(p[2]) : "");
            case TYPE_COST -> k == Keyword.TYPECYCLING ? p[1] + "cycling " + (p.length > 2 ? ManaText.toSymbols(p[2]) : "")
                : capitalised(p[0]) + " " + p[1] + " " + (p.length > 2 ? ManaText.toSymbols(p[2]) : "");
            case TYPE -> capitalised(p[0]) + " " + (p.length > 2 ? p[2] : p[1].toLowerCase(Locale.ROOT));
            default -> capitalised(p[0]) + " " + p[1];
        };
    }

    private static String capitalised(final String s) {
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1).toLowerCase(Locale.ROOT);
    }
}
