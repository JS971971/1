package forge.gui.card.creator;

import forge.StaticData;
import forge.card.CardType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A token an effect creates: one of the usual artifact tokens, or a creature made up on the spot. */
public final class TokenSpec {
    public enum Preset {
        CREATURE("creature token", null, null),
        TREASURE("Treasure", "c_a_treasure_sac", "Treasure token"),
        CLUE("Clue", "c_a_clue_draw", "Clue token"),
        FOOD("Food", "c_a_food_sac", "Food token"),
        BLOOD("Blood", "c_a_blood_draw", "Blood token"),
        MAP("Map", "c_a_map_sac_explore", "Map token");

        private final String label;
        final String script;
        final String text;

        Preset(final String label, final String script, final String text) {
            this.label = label;
            this.script = script;
            this.text = text;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public Preset preset = Preset.CREATURE;
    public String power = "1";
    public String toughness = "1";
    /** Any of WUBRG; empty is colorless. */
    public String colors = "R";
    public String type = "Goblin";
    public boolean artifact;
    public List<String> keywords = new ArrayList<>();

    /** The subtypes as the game spells them, with new ones kept as typed. */
    List<String> subtypes() {
        return CardFilter.subtypesOf(type);
    }

    private static String stat(final String s) {
        return s != null && s.trim().matches("\\d+") ? s.trim() : "1";
    }

    /** Named the way Forge names its own token files, so a token that already exists brings its picture along. */
    String scriptName() {
        if (preset.script != null) {
            return preset.script;
        }
        final StringBuilder sb = new StringBuilder(colors.isEmpty() ? "c" : colors.toLowerCase(Locale.ROOT));
        sb.append('_').append(stat(power)).append('_').append(stat(toughness));
        if (artifact) {
            sb.append("_a");
        }
        for (final String s : subtypes()) {
            sb.append('_').append(s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", ""));
        }
        for (final String k : keywords) {
            sb.append('_').append(k.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_"));
        }
        return sb.toString();
    }

    /** The token's own script, for one Forge doesn't already have; null for one it does. */
    String customScript() {
        if (preset.script != null || isStock()) {
            return null;
        }
        final List<String> types = subtypes();
        final StringBuilder sb = new StringBuilder("Name:")
            .append(types.isEmpty() ? "Custom" : String.join(" ", types)).append(" Token\nManaCost:no cost\n");
        if (!colors.isEmpty()) {
            sb.append("Colors:").append(String.join(",", colorNames())).append('\n');
        }
        sb.append("Types:").append(artifact ? "Artifact " : "").append("Creature");
        types.forEach(t -> sb.append(' ').append(t));
        sb.append("\nPT:").append(stat(power)).append('/').append(stat(toughness)).append('\n');
        keywords.stream().filter(KeywordChoice::isKnown).forEach(k -> sb.append("K:").append(k).append('\n'));
        return sb.append("Oracle:").append(EffectStep.keywordText(keywords)).append('\n').toString();
    }

    private boolean isStock() {
        final StaticData data = StaticData.instance();
        if (data == null || data.getAllTokens() == null || !data.getAllTokens().containsRule(scriptName())) {
            return false;
        }
        return !data.getAllTokens().getRules().get(scriptName()).isCustom();
    }

    private List<String> colorNames() {
        final List<String> out = new ArrayList<>();
        for (final char c : colors.toCharArray()) {
            switch (c) {
                case 'W' -> out.add("white");
                case 'U' -> out.add("blue");
                case 'B' -> out.add("black");
                case 'R' -> out.add("red");
                case 'G' -> out.add("green");
                default -> { }
            }
        }
        return out;
    }

    /** "1/1 red Goblin creature token with haste". */
    String text() {
        if (preset.text != null) {
            return preset.text;
        }
        final String colorText = colors.isEmpty() ? "colorless" : String.join(" and ", colorNames());
        return stat(power) + "/" + stat(toughness) + " " + colorText + " " + String.join(" ", subtypes())
            + (artifact ? " artifact" : "") + " creature token"
            + (keywords.isEmpty() ? "" : " with " + EffectStep.keywordText(keywords));
    }

    void check(final List<String> problems, final String where) {
        if (preset != Preset.CREATURE) {
            return;
        }
        if (!power.trim().matches("\\d+") || !toughness.trim().matches("\\d+")) {
            problems.add(where + ": the token's power and toughness must be whole numbers.");
        }
        KeywordChoice.check(keywords, problems, where + ", the token");
        if (subtypes().isEmpty()) {
            problems.add(where + ": give the token a type, such as Goblin.");
        }
        for (final String s : subtypes()) {
            if (CardType.isACardType(s)) {
                problems.add(where + ": \"" + s + "\" is a card type. Type only the creature type, such as Goblin.");
            }
        }
    }
}
