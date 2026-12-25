package forge.gui.card.creator;

import forge.card.CardType;
import forge.game.keyword.Keyword;
import forge.util.Lang;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A plain description of cards, such as "legendary goblin with flying" or "artifact or enchantment", turned into the
 * engine's own Valid syntax ({@code Permanent.Goblin+Legendary+withFlying}).
 */
public final class CardFilter {
    private static final Map<String, String> TYPES = Map.of("creature", "Creature", "artifact", "Artifact",
        "enchantment", "Enchantment", "instant", "Instant", "sorcery", "Sorcery", "land", "Land",
        "planeswalker", "Planeswalker", "battle", "Battle", "kindred", "Kindred");
    private static final Map<String, String> PROPERTIES = Map.ofEntries(
        Map.entry("white", "White"), Map.entry("blue", "Blue"), Map.entry("black", "Black"), Map.entry("red", "Red"),
        Map.entry("green", "Green"), Map.entry("colorless", "Colorless"), Map.entry("multicolored", "MultiColor"),
        Map.entry("legendary", "Legendary"), Map.entry("basic", "Basic"), Map.entry("snow", "Snow"),
        Map.entry("token", "token"), Map.entry("tapped", "tapped"), Map.entry("untapped", "untapped"),
        Map.entry("attacking", "attacking"), Map.entry("blocking", "blocking"));
    /** Words that only say "a card", and add nothing to match on. */
    private static final Set<String> FILLER = Set.of("card", "cards", "permanent", "permanents", "spell", "spells",
        "a", "an", "any", "the", "target", "other", "another");

    private static final Pattern STAT = Pattern.compile(
        "with (power|toughness|mana value|cmc|mv) (\\d+)(?: or (greater|more|higher|less|lower|fewer))?");
    private static final Pattern COUNTERS = Pattern.compile("with (?:an? )?\\+1/\\+1 counters?(?: on (?:it|them))?");
    private static final Pattern KEYWORD = Pattern.compile("(with|without) ([a-z][a-z' -]*?)(?= with | without |$)");

    /** Types made up for the card on the form, which the game learns once it is saved. */
    private static volatile Set<String> newTypes = Set.of();

    static void setNewTypes(final Set<String> types) {
        newTypes = Set.copyOf(types);
    }

    private record Alternative(String base, List<String> properties) { }

    private final String text;
    private final List<Alternative> alternatives = new ArrayList<>();
    private final Set<String> unknown = new LinkedHashSet<>();

    private CardFilter(final String text) {
        this.text = text;
    }

    public static CardFilter parse(final String phrase) {
        final String cleaned = phrase == null ? "" : phrase.replaceAll("[|$:&@#\\\\]", " ").trim().replaceAll("\\s+", " ");
        final CardFilter filter = new CardFilter(cleaned.isEmpty() ? "card" : cleaned);
        for (final String part : filter.text.toLowerCase(Locale.ROOT).split("\\s*,\\s*(?:or |and )?|\\s+(?:and/or|or)\\s+(?!greater|more|higher|less|lower|fewer)")) {
            if (!part.isBlank()) {
                filter.alternatives.add(filter.parseOne(part.trim()));
            }
        }
        if (filter.alternatives.isEmpty()) {
            filter.alternatives.add(new Alternative("Card", List.of()));
        }
        return filter;
    }

    private Alternative parseOne(final String part) {
        final List<String> properties = new ArrayList<>();
        String rest = part;

        Matcher m = STAT.matcher(rest);
        while (m.find()) {
            final String stat = switch (m.group(1)) {
                case "power" -> "power";
                case "toughness" -> "toughness";
                default -> "cmc";
            };
            final String compare = m.group(3) == null ? "EQ" : m.group(3).matches("greater|more|higher") ? "GE" : "LE";
            properties.add(stat + compare + m.group(2));
        }
        rest = STAT.matcher(rest).replaceAll(" ");
        if (COUNTERS.matcher(rest).find()) {
            properties.add("counters_GE1_P1P1");
            rest = COUNTERS.matcher(rest).replaceAll(" ");
        }
        m = KEYWORD.matcher(rest);
        while (m.find()) {
            final Keyword keyword = Keyword.smartValueOf(m.group(2).trim());
            if (keyword == Keyword.UNDEFINED) {
                unknown.add(m.group(1) + " " + m.group(2).trim());
            } else {
                properties.add(m.group(1) + keyword);
            }
        }
        rest = KEYWORD.matcher(rest).replaceAll(" ").trim();

        String base = null;
        for (final String word : rest.split("\\s+")) {
            if (word.isEmpty() || FILLER.contains(word)) {
                continue;
            }
            final String type = typeOf(word);
            if (type != null && base == null) {
                base = type;
            } else if (type != null) {
                properties.add(type);
            } else if (propertyOf(word) != null) {
                properties.add(propertyOf(word));
            } else if (word.startsWith("non") && word.length() > 3) {
                final String inner = word.substring(3).replaceFirst("^-", "");
                final String of = typeOf(inner) != null ? typeOf(inner)
                    : propertyOf(inner) != null ? propertyOf(inner) : subtypeOf(inner);
                if (of == null) {
                    unknown.add(word);
                } else {
                    properties.add("token".equals(of) ? "!token" : "non" + of);
                }
            } else {
                final String subtype = subtypeOf(word);
                if (subtype == null) {
                    unknown.add(word);
                } else {
                    properties.add(subtype);
                }
            }
        }
        return new Alternative(base == null ? "Card" : base, properties);
    }

    private static String typeOf(final String word) {
        final String exact = TYPES.get(word);
        return exact != null ? exact : TYPES.get(singular(word));
    }

    private static String propertyOf(final String word) {
        final String exact = PROPERTIES.get(word);
        return exact != null ? exact : PROPERTIES.get(singular(word));
    }

    private static String singular(final String word) {
        return word.endsWith("ies") ? word.substring(0, word.length() - 3) + "y"
            : word.endsWith("s") ? word.substring(0, word.length() - 1) : word;
    }

    /** The subtype as the game spells it, accepting any case and simple plurals, or null. */
    public static String subtypeOf(final String word) {
        final List<String> tries = new ArrayList<>(List.of(word, singular(word)));
        if (word.endsWith("ves")) {
            tries.add(word.substring(0, word.length() - 3) + "f");
        }
        if (word.endsWith("es")) {
            tries.add(word.substring(0, word.length() - 2));
        }
        if (word.endsWith("men")) {
            tries.add(word.substring(0, word.length() - 3) + "man");
        }
        for (final String wanted : tries) {
            for (final String known : CardType.getSortedSubTypes()) {
                if (known.equalsIgnoreCase(wanted)) {
                    return known;
                }
            }
            for (final String made : newTypes) {
                if (made.equalsIgnoreCase(wanted)) {
                    return made;
                }
            }
        }
        return null;
    }

    /** The words of a type box as the game spells them, with ones it doesn't know kept as typed. */
    static List<String> subtypesOf(final String typed) {
        final List<String> out = new ArrayList<>();
        for (final String word : typed.replaceAll("[^\\p{L}' -]", " ").trim().split("\\s+")) {
            if (!word.isEmpty()) {
                final String known = subtypeOf(word.toLowerCase(Locale.ROOT));
                out.add(known != null ? known : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1));
            }
        }
        return out;
    }

    /** Words the game has no meaning for: a card using them would quietly match nothing. */
    public Set<String> getUnknownWords() {
        return unknown;
    }

    /** The Valid expression, with extra properties such as YouCtrl added to every alternative. */
    public String toValid(final boolean onBattlefield, final String... extra) {
        final List<String> out = new ArrayList<>();
        for (final Alternative a : alternatives) {
            final List<String> properties = new ArrayList<>(a.properties());
            for (final String e : extra) {
                if (e != null && !e.isEmpty()) {
                    properties.add(e);
                }
            }
            final String base = "Card".equals(a.base()) && onBattlefield ? "Permanent" : a.base();
            out.add(properties.isEmpty() ? base : base + "." + String.join("+", properties));
        }
        return String.join(",", out);
    }

    /** "goblin with flying" → "Goblin with flying": subtypes are capitalised in rules text. */
    public String singularText() {
        final StringBuilder sb = new StringBuilder();
        for (final String word : text.split(" ")) {
            final String lower = word.toLowerCase(Locale.ROOT);
            final boolean known = typeOf(lower) != null || propertyOf(lower) != null || FILLER.contains(lower)
                || lower.startsWith("non") || lower.matches("with|without|or|and|and/or|.*\\d.*");
            final String subtype = known || Keyword.smartValueOf(lower) != Keyword.UNDEFINED ? null : subtypeOf(lower);
            sb.append(sb.length() == 0 ? "" : " ").append(subtype != null ? subtype : lower);
        }
        return sb.toString();
    }

    public String pluralText() {
        final String[] parts = singularText().split("(?= or )|(?=, )");
        final StringBuilder sb = new StringBuilder();
        for (final String part : parts) {
            final Matcher m = Pattern.compile("^((?:, )?(?: or )?)(.*?)( with .*| without .*)?$").matcher(part);
            if (!m.matches() || m.group(2).isBlank() || m.group(2).matches("(greater|more|higher|less|lower|fewer).*")) {
                sb.append(part);
                continue;
            }
            final int lastSpace = m.group(2).lastIndexOf(' ');
            final String noun = m.group(2).substring(lastSpace + 1);
            sb.append(m.group(1)).append(m.group(2), 0, lastSpace + 1).append(plural(noun))
                .append(m.group(3) == null ? "" : m.group(3));
        }
        return sb.toString();
    }

    private static String plural(final String noun) {
        if (noun.endsWith("s") && !noun.endsWith("ss")) {
            return noun;
        }
        return switch (noun) {
            case "Elf" -> "Elves";
            case "Dwarf" -> "Dwarves";
            case "Wolf" -> "Wolves";
            case "Werewolf" -> "Werewolves";
            case "Merfolk", "Kithkin", "Treefolk", "Eldrazi", "Samurai", "Fish", "Sheep" -> noun;
            default -> Lang.getPlural(noun);
        };
    }

    /** "a creature", "an artifact". */
    public String withArticle() {
        final String s = singularText();
        return (s.matches("(?i)[aeiou].*") ? "an " : "a ") + s;
    }
}
