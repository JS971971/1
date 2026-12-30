package forge.gui.card.creator;

import forge.StaticData;
import forge.card.CardDb;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.card.CardType;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.keyword.Keyword;
import forge.gui.card.CardScriptLinter;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.util.Lang;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The player's own cards on disk and in the running game.
 * <p>
 * Everything is kept under the custom folder: scripts in cards, tokens in tokens, pictures in art, and rarity and artist
 * in a set file. Cards show up right away, without a restart.
 */
public final class CustomCards {
    private static final Pattern SET_LINE = Pattern.compile("(\\S+) ([A-Z]) (.+?)(?: @(.*))?");

    private CustomCards() { }

    /** Everything wrong with a script, in words. Empty when it can be saved. */
    public static List<String> check(final String script) {
        final List<String> problems = new ArrayList<>();
        for (final CardScriptLinter.Finding f : new CardScriptLinter().lint(script)) {
            if (f.severity() == CardScriptLinter.Severity.ERROR) {
                problems.add("Script line " + f.line() + ": " + f.message());
            }
        }
        if (!problems.isEmpty()) {
            return problems;
        }
        try {
            final CardRules rules = parse(script);
            if (isRealCard(rules.getName())) {
                problems.add("There is already a Magic card called " + rules.getName() + ". Pick another name.");
            } else {
                rules.setCustom();
                Card.fromPaperCard(new PaperCard(rules, CardEdition.CUSTOM_CODE, CardRarity.Common), null);
            }
        } catch (final RuntimeException e) {
            problems.add("Forge can't read this card: " + (e.getMessage() == null ? e.toString() : e.getMessage()));
        }
        return problems;
    }

    public static CardRules parse(final String script) {
        return new CardRules.Reader().readCard(Arrays.asList(script.replace("\r", "").split("\n")));
    }

    public static boolean isRealCard(final String name) {
        final StaticData data = FModel.getMagicDb();
        data.attemptToLoadCard(name);
        for (final CardDb db : List.of(data.getCommonCards(), data.getVariantCards())) {
            final CardRules rules = db.getRules(name, false);
            if (rules != null && !rules.isCustom()) {
                return true;
            }
        }
        return false;
    }

    public static boolean exists(final String name) {
        final CardRules rules = FModel.getMagicDb().getCommonCards().getRules(name, false);
        return rules != null && rules.isCustom();
    }

    /** Writes the card and puts it in the game. The script has to pass {@link #check} first. */
    public static PaperCard save(final String script, final Map<String, String> tokens, final CardRarity rarity,
                                 final String artist) throws IOException {
        final Map<String, String> newTypes = newTypes(script);
        tokens.values().forEach(t -> newTypes.putAll(newTypes(t)));
        newTypes.forEach((type, section) -> CardType.Helper.addType(section, type, Lang.getPlural(type)));
        final CardRules rules = parse(script); // after its types are known, or they would be dropped
        final String name = rules.getName();

        for (final Map.Entry<String, String> token : tokens.entrySet()) {
            write(Paths.get(ForgeConstants.USER_CUSTOM_TOKENS_DIR, token.getKey() + ".txt"), token.getValue());
            final CardRules tokenRules = new CardRules.Reader().readCard(Arrays.asList(token.getValue().split("\n")), token.getKey());
            tokenRules.setCustom();
            FModel.getMagicDb().getAllTokens().getRules().put(token.getKey(), tokenRules);
        }

        final Path existing = scriptFile(name);
        final Path file = existing != null ? existing : newScriptFile(name);
        write(file, script);
        final String number = writeSetLine(name, rarity, artist, newTypes);

        rules.setCustom();
        rules.setPath(file.toString());
        final PaperCard print = FModel.getMagicDb().getCommonCards().putCustomCard(rules, rarity, number, artist);
        Keyword.forgetKeywordSet(name);
        Card.updateCard(print);
        FModel.refreshCardPools();
        allowInDecks();
        return print;
    }

    /** Decks with custom cards count as illegal unless this is on, which would make the cards useless. */
    private static void allowInDecks() {
        if (!FModel.getPreferences().getPrefBoolean(FPref.ALLOW_CUSTOM_CARDS_IN_DECKS_CONFORMANCE)) {
            FModel.getPreferences().setPref(FPref.ALLOW_CUSTOM_CARDS_IN_DECKS_CONFORMANCE, true);
            FModel.getPreferences().save();
        }
        FModel.getMagicDb().setAllowCustomCardsInDecksConformance(true);
    }

    public static void delete(final String name) throws IOException {
        final Path file = scriptFile(name);
        if (file != null) {
            Files.deleteIfExists(file);
        }
        Files.deleteIfExists(artFile(name));
        final Path set = setFile();
        if (Files.exists(set)) {
            final Map<String, List<String>> sections = readSet(set);
            sections.get("cards").removeIf(l -> isLineFor(l, name));
            writeSet(set, sections);
        }
        FModel.getMagicDb().getCommonCards().removeCustomCard(name);
        FModel.refreshCardPools();
    }

    public static String readScript(final String name) throws IOException {
        final Path file = scriptFile(name);
        return file == null ? null : new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    /** Where a card's picture goes, whether or not there is one. */
    public static Path artFile(final String name) {
        return Paths.get(ForgeConstants.USER_CUSTOM_ART_DIR, fileName(name) + ".jpg");
    }

    /** The file that holds a custom card, wherever in the folder it was put, or null. */
    private static Path scriptFile(final String name) throws IOException {
        final Path expected = newScriptFile(name);
        if (Files.exists(expected) && holds(expected, name)) {
            return expected;
        }
        final Path root = Paths.get(ForgeConstants.USER_CUSTOM_CARDS_DIR);
        if (!Files.isDirectory(root)) {
            return null;
        }
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(p -> p.toString().endsWith(".txt") && holds(p, name)).findFirst().orElse(null);
        }
    }

    private static boolean holds(final Path file, final String name) {
        try (Stream<String> lines = Files.lines(file, StandardCharsets.UTF_8)) {
            return lines.limit(5).anyMatch(("Name:" + name)::equals);
        } catch (final IOException | java.io.UncheckedIOException e) {
            return false;
        }
    }

    private static Path newScriptFile(final String name) {
        final String file = fileName(name);
        return Paths.get(ForgeConstants.USER_CUSTOM_CARDS_DIR, file.substring(0, 1), file + ".txt");
    }

    /** The same rule Forge's other tools look card files up by, with a stand-in for names that have no plain letters. */
    static String fileName(final String name) {
        final String plain = StringUtils.stripAccents(name).toLowerCase(Locale.ROOT).replaceAll("[^-a-z0-9_\\s]", "").trim()
            .replaceAll("[-\\s]", "_").replaceAll("_+", "_");
        return plain.replace("_", "").isEmpty() ? "card_" + Integer.toHexString(name.hashCode()) : plain;
    }

    private static Path setFile() throws IOException {
        final Path folder = Paths.get(ForgeConstants.USER_CUSTOM_EDITIONS_DIR);
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                final Path found = files.filter(p -> p.toString().endsWith(".txt")).filter(p -> {
                    try (Stream<String> lines = Files.lines(p, StandardCharsets.UTF_8)) {
                        return lines.limit(20).anyMatch(l -> l.replace(" ", "").equalsIgnoreCase("Code=" + CardEdition.CUSTOM_CODE));
                    } catch (final IOException | java.io.UncheckedIOException e) {
                        return false;
                    }
                }).findFirst().orElse(null);
                if (found != null) {
                    return found;
                }
            }
        }
        return folder.resolve("My Cards.txt");
    }

    private static boolean isLineFor(final String line, final String name) {
        final Matcher m = SET_LINE.matcher(line);
        return m.matches() && m.group(3).equals(name);
    }

    /** The set file, by section and in order, starting with an empty one if there is none yet. */
    private static Map<String, List<String>> readSet(final Path set) throws IOException {
        final Map<String, List<String>> sections = new LinkedHashMap<>();
        if (Files.exists(set)) {
            String section = "";
            for (final String line : Files.readAllLines(set, StandardCharsets.UTF_8)) {
                if (line.startsWith("[") && line.contains("]")) {
                    section = line.substring(1, line.indexOf(']'));
                    sections.putIfAbsent(section, new ArrayList<>());
                } else if (!line.isBlank()) {
                    sections.computeIfAbsent(section, k -> new ArrayList<>()).add(line);
                }
            }
        }
        sections.computeIfAbsent("metadata", k -> new ArrayList<>(List.of("Code=" + CardEdition.CUSTOM_CODE, "Date=2990-01-01", "Name=My Cards")));
        sections.computeIfAbsent("cards", k -> new ArrayList<>());
        return sections;
    }

    private static void writeSet(final Path set, final Map<String, List<String>> sections) throws IOException {
        final StringBuilder sb = new StringBuilder();
        sections.forEach((name, lines) -> {
            if (!name.isEmpty()) {
                sb.append('[').append(name).append("]\n");
            }
            lines.forEach(l -> sb.append(l).append('\n'));
            sb.append('\n');
        });
        write(set, sb.toString().strip() + "\n");
    }

    /** Records the rarity and artist, and gives back the card's number in the set. */
    private static String writeSetLine(final String name, final CardRarity rarity, final String artist,
                                       final Map<String, String> newTypes) throws IOException {
        final Path set = setFile();
        final Map<String, List<String>> sections = readSet(set);
        final List<String> lines = sections.get("cards");
        int number = 0;
        int at = -1;
        for (int i = 0; i < lines.size() && at < 0; i++) {
            final Matcher m = SET_LINE.matcher(lines.get(i));
            if (m.matches() && m.group(1).matches("\\d+")) {
                at = m.group(3).equals(name) ? i : -1;
                number = at >= 0 ? Integer.parseInt(m.group(1)) : Math.max(number, Integer.parseInt(m.group(1)));
            }
        }
        if (at < 0) {
            number++;
        }
        final String line = number + " " + rarity.toString() + " " + name + (artist.isBlank() ? "" : " @" + artist.trim());
        if (at < 0) {
            lines.add(line);
        } else {
            lines.set(at, line);
        }
        newTypes.forEach((type, section) -> sections.computeIfAbsent(section, k -> new ArrayList<>()).add(type + ":" + Lang.getPlural(type)));
        writeSet(set, sections);
        return String.valueOf(number);
    }

    /** Subtypes in a script that the game doesn't know yet, with the list each belongs on. */
    private static Map<String, String> newTypes(final String script) {
        final Map<String, String> out = new LinkedHashMap<>();
        for (final String line : script.split("\n")) {
            if (!line.startsWith("Types:")) {
                continue;
            }
            final List<String> words = List.of(line.substring("Types:".length()).trim().split("\\s+"));
            final String section = words.contains("Creature") || words.contains("Kindred") ? "CreatureTypes"
                : words.contains("Planeswalker") ? "WalkerTypes" : words.contains("Land") ? "LandTypes"
                : words.contains("Artifact") ? "ArtifactTypes" : words.contains("Enchantment") ? "EnchantmentTypes"
                : words.contains("Battle") ? "BattleTypes" : "SpellTypes";
            for (final String word : words) {
                if (!word.isEmpty() && !CardType.isACardType(word) && !CardType.isASupertype(word) && !CardType.isASubType(word)) {
                    out.put(word, section);
                }
            }
        }
        return out;
    }

    /**
     * Reads a script as {@link #parse} does, but shows types that were only just made up. Reading drops types the game
     * doesn't know, and it isn't told about them until the card is saved.
     */
    public static CardView preview(final String script, final CardRarity rarity) {
        final CardRules rules = parse(script);
        rules.setCustom();
        final Card card = Card.fromPaperCard(new PaperCard(rules, CardEdition.CUSTOM_CODE, rarity), null);
        newTypes(script).keySet().forEach(card::addType);
        return card.getView();
    }

    private static void write(final Path file, final String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }
}
