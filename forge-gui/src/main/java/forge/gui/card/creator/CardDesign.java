package forge.gui.card.creator;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import forge.card.CardType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A card as filled in on the card creator's form. It writes a normal Forge card script, and reads one back.
 * <p>
 * Each ability made on the form is saved with a comment line holding the choices behind it, so the card opens on the
 * form again. Script the form didn't write, or that was changed by hand since, is kept word for word in {@link #extra}.
 */
public final class CardDesign {
    private static final String ABILITY_MARK = "#@ability ";
    private static final String END_MARK = "#@end";
    private static final String DESCRIPTION = "(?:SpellDescription|TriggerDescription|Description)\\$ ([^|]*)";
    private static final Gson GSON = new Gson();

    public String name = "";
    public String manaCost = "";
    public Set<String> supertypes = new LinkedHashSet<>();
    public Set<String> types = new LinkedHashSet<>();
    public String subtypes = "";
    public String power = "";
    public String toughness = "";
    public String loyalty = "";
    /** K: lines, without the prefix. */
    public List<String> keywords = new ArrayList<>();
    public List<AbilityDesign> abilities = new ArrayList<>();
    /** Script lines the form has no boxes for. */
    public String extra = "";

    public boolean isCreature() {
        return types.contains("Creature");
    }

    public boolean isSpell() {
        return types.contains("Instant") || types.contains("Sorcery");
    }

    public boolean hasSize() {
        return isCreature() || subtypes.toLowerCase(java.util.Locale.ROOT).contains("vehicle");
    }

    /** Everything a card needs on disk: its script, and the scripts of tokens Forge doesn't have. */
    public record Script(String text, Map<String, String> tokens) { }

    public Script toScript() {
        useOwnTypes();
        final Map<String, String> tokens = new TreeMap<>();
        final List<String> blocks = new ArrayList<>();
        final List<String> oracle = new ArrayList<>();
        final String cost = ManaText.toScript(manaCost);
        boolean usesX = cost != null && (" " + cost + " ").contains(" X ");
        boolean setsSize = false;

        if (!keywords.isEmpty()) {
            oracle.add(String.join(isSpell() ? "\\n" : ", ", keywordTexts()));
        }
        for (int i = 0; i < abilities.size(); i++) {
            final AbilityDesign a = abilities.get(i);
            final AbilityDesign.Written w = a.write(i + 1, tokens);
            blocks.add(ABILITY_MARK + toJson(a));
            w.lines().forEach(l -> blocks.add(attachedText(l)));
            blocks.add(END_MARK);
            oracle.add(attachedText(w.text()));
            usesX |= w.usesX() || (" " + a.mana.toUpperCase(java.util.Locale.ROOT) + " ").contains("X");
            setsSize |= w.setsSize();
        }

        final String extraText = extra.strip();
        for (final String line : extraText.split("\n")) {
            if (line.startsWith("ALTERNATE")) {
                break; // the other face has an Oracle line of its own
            }
            final Matcher m = Pattern.compile(DESCRIPTION).matcher(line);
            if (line.matches("[ATSR]:.*") && m.find() && !m.group(1).isBlank()) {
                oracle.add(m.group(1).trim());
            }
        }

        final StringBuilder sb = new StringBuilder();
        sb.append("Name:").append(cleanName()).append('\n');
        sb.append("ManaCost:").append(cost == null || cost.isEmpty() ? "no cost" : cost).append('\n');
        sb.append("Types:").append(typeLine()).append('\n');
        if (hasSize()) {
            sb.append("PT:").append(setsSize ? "*/*" : stat(power) + "/" + stat(toughness)).append('\n');
        }
        if (types.contains("Planeswalker")) {
            sb.append("Loyalty:").append(stat(loyalty)).append('\n');
        }
        keywords.stream().filter(KeywordChoice::isKnown).forEach(k -> sb.append("K:").append(k).append('\n'));
        blocks.forEach(b -> sb.append(b).append('\n'));
        if (usesX && !extraText.contains("SVar:X:")) {
            sb.append("SVar:X:Count$xPaid\n");
        }
        final int otherFace = extraText.startsWith("ALTERNATE") ? 0 : extraText.indexOf("\nALTERNATE");
        final String mine = otherFace < 0 ? extraText : extraText.substring(0, otherFace).strip();
        if (!mine.isEmpty()) {
            sb.append(mine).append('\n');
        }
        sb.append("Oracle:").append(String.join("\\n", oracle).replace("CARDNAME", cleanName())).append('\n');
        if (otherFace >= 0) {
            sb.append('\n').append(extraText.substring(otherFace).strip()).append('\n');
        }
        return new Script(sb.toString(), tokens);
    }

    /** Says "equipped creature" on an Equipment and "enchanted creature" on anything else that goes on a creature. */
    public String attachedText(final String text) {
        final String word = subtypes.toLowerCase(java.util.Locale.ROOT).contains("equipment") ? "quipped" : "nchanted";
        return text.replace("The attached creature", "E" + word + " creature").replace("the attached creature", "e" + word + " creature");
    }

    private List<String> keywordTexts() {
        final List<String> out = new ArrayList<>();
        for (final String k : keywords.stream().filter(KeywordChoice::isKnown).collect(Collectors.toList())) {
            final String s = KeywordChoice.textOf(k);
            out.add(out.isEmpty() || isSpell() ? s : s.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + s.substring(1));
        }
        return out;
    }

    public String cleanName() {
        return name.replaceAll("[|$:\\\\#\\r\\n]", "").trim().replaceAll("\\s+", " ");
    }

    private static String stat(final String s) {
        return s == null || s.isBlank() ? "0" : s.trim();
    }

    private String typeLine() {
        final List<String> out = new ArrayList<>(supertypes);
        for (final String t : List.of("Kindred", "Battle", "Artifact", "Enchantment", "Land", "Planeswalker", "Creature", "Instant", "Sorcery")) {
            if (types.contains(t)) {
                out.add(t);
            }
        }
        types.stream().filter(t -> !out.contains(t)).forEach(out::add);
        out.addAll(CardFilter.subtypesOf(subtypes));
        return String.join(" ", out);
    }

    /** Lets the card's rules use types made up on the card itself: "other Weasels you control". */
    private void useOwnTypes() {
        CardFilter.setNewTypes(Set.of());
        final Set<String> made = new LinkedHashSet<>(CardFilter.subtypesOf(subtypes));
        for (final AbilityDesign a : abilities) {
            for (final EffectStep s : a.steps) {
                if (s.effect == Effect.TOKEN && s.token.preset == TokenSpec.Preset.CREATURE) {
                    made.addAll(s.token.subtypes());
                }
            }
        }
        made.removeIf(t -> CardType.isASubType(t) || CardType.isACardType(t) || CardType.isASupertype(t));
        CardFilter.setNewTypes(made);
    }

    /** What stops the card from working, in words to show beside the form. Empty when it's ready to save. */
    public List<String> check() {
        useOwnTypes();
        final List<String> problems = new ArrayList<>();
        for (final String t : CardFilter.subtypesOf(subtypes)) {
            if (CardType.isACardType(t) || CardType.isASupertype(t)) {
                problems.add("\"" + t + "\" goes with the tick boxes, not under Subtypes.");
            }
        }
        if (cleanName().isEmpty()) {
            problems.add("Give the card a name.");
        }
        if (types.isEmpty()) {
            problems.add("Tick at least one type, such as Creature.");
        }
        if (ManaText.toScript(manaCost) == null) {
            problems.add("\"" + manaCost + "\" isn't a mana cost. Try something like 2 R R.");
        }
        if (isSpell() && types.stream().anyMatch(t -> !t.matches("Instant|Sorcery|Kindred"))) {
            problems.add("An instant or sorcery can't also be a creature or other permanent.");
        }
        final boolean setsSize = abilities.stream().anyMatch(a -> a.kind == AbilityDesign.Kind.ALWAYS && a.always == AbilityDesign.Always.SIZE);
        if (hasSize() && !setsSize && !(stat2(power) && stat2(toughness))) {
            problems.add("Give it a power and toughness, such as 2 and 2.");
        }
        if (types.contains("Planeswalker") && !loyalty.trim().matches("\\d+|X")) {
            problems.add("Give the planeswalker a starting loyalty.");
        }
        final boolean aura = subtypes.toLowerCase(java.util.Locale.ROOT).contains("aura");
        if (aura && keywords.stream().noneMatch(k -> k.startsWith("Enchant")) && !extra.contains("K:Enchant")) {
            problems.add("An Aura needs the Enchant ability, to say what it goes on. Type \"enchant creature\" in the box beside Others.");
        }
        KeywordChoice.check(keywords, problems, "Abilities by name");
        for (int i = 0; i < abilities.size(); i++) {
            final AbilityDesign a = abilities.get(i);
            a.check(problems, i + 1);
            if (a.kind == AbilityDesign.Kind.SPELL && !isSpell()) {
                problems.add("Ability " + (i + 1) + ": \"" + a.kind + "\" is for instants and sorceries. Use \"" + AbilityDesign.Kind.TRIGGERED + "\" instead.");
            }
            if (a.kind == AbilityDesign.Kind.ACTIVATED && a.usesLoyalty && !types.contains("Planeswalker")) {
                problems.add("Ability " + (i + 1) + ": only planeswalkers can use loyalty.");
            }
        }
        return problems;
    }

    private static boolean stat2(final String s) {
        return s != null && s.trim().matches("-?\\d+|\\*|\\d\\+\\*");
    }

    static void checkFilter(final String phrase, final List<String> problems, final String where) {
        for (final String word : CardFilter.parse(phrase).getUnknownWords()) {
            problems.add(where + ": Forge doesn't know \"" + word + "\". Use card types, creature types, colors, or words like \"with flying\".");
        }
    }

    public static CardDesign fromScript(final String script) {
        final CardDesign d = new CardDesign();
        final List<String> rest = new ArrayList<>();
        final String[] lines = script.replace("\r", "").split("\n");
        boolean firstFace = true;
        for (int i = 0; i < lines.length; i++) {
            final String line = lines[i];
            final int colon = line.indexOf(':');
            final String key = colon > 0 ? line.substring(0, colon) : line;
            final String value = colon > 0 ? line.substring(colon + 1).trim() : "";
            if (line.startsWith("ALTERNATE") || line.startsWith("SPECIALIZE")) {
                firstFace = false;
            }
            if (!firstFace) {
                rest.add(line);
                continue;
            }
            if (line.startsWith(ABILITY_MARK)) {
                final List<String> block = new ArrayList<>();
                int end = i + 1;
                while (end < lines.length && !lines[end].startsWith("#@")) {
                    block.add(lines[end++]);
                }
                final AbilityDesign a = readAbility(line.substring(ABILITY_MARK.length()), block);
                if (a != null) {
                    d.abilities.add(a);
                } else {
                    rest.addAll(block);
                }
                i = end < lines.length && lines[end].startsWith(END_MARK) ? end : end - 1;
                continue;
            }
            switch (key) {
                case "Name" -> d.name = value;
                case "ManaCost" -> d.manaCost = "no cost".equals(value) ? "" : value;
                case "Types" -> d.readTypes(value);
                case "PT" -> {
                    final int slash = value.indexOf('/');
                    d.power = slash < 0 ? value : value.substring(0, slash);
                    d.toughness = slash < 0 ? "" : value.substring(slash + 1);
                }
                case "Loyalty" -> d.loyalty = value;
                case "K" -> d.keywords.add(value);
                case "Oracle" -> { }
                default -> {
                    if (!line.isBlank() && !line.equals("SVar:X:Count$xPaid") && !line.startsWith("#@")) {
                        rest.add(line);
                    }
                }
            }
        }
        d.extra = String.join("\n", rest).strip();
        // written by the form only when a cost has X; anything else that reads X still needs it
        if (script.contains("SVar:X:Count$xPaid") && Pattern.compile("\\$ X\\b").matcher(d.extra).find()) {
            d.extra = "SVar:X:Count$xPaid\n" + d.extra;
        }
        return d;
    }

    /** The choices behind an ability, leaving out the ones still at their starting value to keep the file readable. */
    private static String toJson(final AbilityDesign a) {
        final JsonObject json = GSON.toJsonTree(a).getAsJsonObject();
        final JsonObject blankStep = GSON.toJsonTree(new EffectStep()).getAsJsonObject();
        json.getAsJsonArray("steps").forEach(s -> leaveOutDefaults(s.getAsJsonObject(), blankStep));
        leaveOutDefaults(json, GSON.toJsonTree(new AbilityDesign()).getAsJsonObject());
        return json.toString();
    }

    private static void leaveOutDefaults(final JsonObject json, final JsonObject defaults) {
        for (final String key : List.copyOf(json.keySet())) {
            if (json.get(key).equals(defaults.get(key))) {
                json.remove(key);
            } else if (json.get(key).isJsonObject() && defaults.get(key) != null && defaults.get(key).isJsonObject()) {
                leaveOutDefaults(json.getAsJsonObject(key), defaults.getAsJsonObject(key));
            }
        }
    }

    /** The ability behind a saved comment line, or null if its script was changed by hand since. */
    private static AbilityDesign readAbility(final String json, final List<String> block) {
        try {
            final AbilityDesign a = GSON.fromJson(json, AbilityDesign.class);
            if (a == null || a.kind == null) {
                return null;
            }
            return numberless(a.write(1, new TreeMap<>()).lines()).equals(numberless(block)) ? a : null;
        } catch (final JsonParseException | NullPointerException | IllegalStateException e) {
            return null;
        }
    }

    private static List<String> numberless(final List<String> lines) {
        return lines.stream().filter(l -> !l.isBlank())
            .map(l -> l.replaceAll("\\bA\\d+(?=N\\d|Do|M\\d|S\\d|If|Tap)", "A").stripTrailing()
                .replaceAll("(?i)(?:equipped|enchanted) creature|the attached creature", "the attached creature")).collect(Collectors.toList());
    }

    private void readTypes(final String value) {
        final List<String> subs = new ArrayList<>();
        for (final String word : value.split("\\s+")) {
            if (CardType.isASupertype(word)) {
                supertypes.add(word);
            } else if (CardType.isACardType(word)) {
                types.add(word);
            } else if (!word.isEmpty()) {
                subs.add(word);
            }
        }
        subtypes = String.join(" ", subs);
    }
}
