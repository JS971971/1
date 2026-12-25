package forge.gui.card.creator;

import forge.util.Lang;

import java.util.List;

/** The "if …" part of an ability. */
public final class Condition {
    public enum Kind {
        NONE("(always)", false, false),
        YOU_CONTROL("you control at least # …", true, true),
        OPPONENTS_CONTROL("your opponents control at least # …", true, true),
        GRAVEYARD("your graveyard has at least # …", true, true),
        LIFE_AT_LEAST("your life is # or more", true, false),
        LIFE_AT_MOST("your life is # or less", true, false),
        HAND_AT_LEAST("your hand has # or more cards", true, false),
        HAND_AT_MOST("your hand has # or fewer cards", true, false),
        YOUR_TURN("it's your turn", false, false);

        private final String label;
        public final boolean usesNumber;
        public final boolean usesFilter;

        Kind(final String label, final boolean usesNumber, final boolean usesFilter) {
            this.label = label;
            this.usesNumber = usesNumber;
            this.usesFilter = usesFilter;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public Kind kind = Kind.NONE;
    public int number = 1;
    public String filter = "creature";

    public boolean isNone() {
        return kind == Kind.NONE;
    }

    /** The params that check it. On a step of a spell they have names of their own, starting with "Condition". */
    String toScript(final EffectStep.Writer w, final AbilityDesign.Kind ability) {
        final boolean spell = ability == AbilityDesign.Kind.SPELL;
        if (kind == Kind.NONE) {
            return "";
        } else if (kind == Kind.YOUR_TURN) {
            return switch (ability) {
                case ALWAYS -> " | Condition$ PlayerTurn";
                case SPELL -> " | ConditionPlayerTurn$ True";
                default -> " | PlayerTurn$ True";
            };
        }
        final CardFilter f = CardFilter.parse(filter);
        final String count = switch (kind) {
            case YOU_CONTROL -> "Count$Valid " + f.toValid(true, "YouCtrl");
            case OPPONENTS_CONTROL -> "Count$Valid " + f.toValid(true, "OppCtrl");
            case GRAVEYARD -> "Count$ValidGraveyard " + f.toValid(false, "YouOwn");
            case LIFE_AT_LEAST, LIFE_AT_MOST -> "Count$YourLifeTotal";
            default -> "Count$ValidHand Card.YouOwn";
        };
        final String name = "A" + w.ability + "If";
        final String line = "SVar:" + name + ":" + count;
        if (!w.svars.contains(line)) {
            w.svars.add(line);
        }
        final String compare = kind == Kind.LIFE_AT_MOST || kind == Kind.HAND_AT_MOST ? "LE" : "GE";
        return spell ? " | ConditionCheckSVar$ " + name + " | ConditionSVarCompare$ " + compare + number
            : " | CheckSVar$ " + name + " | SVarCompare$ " + compare + number;
    }

    /** "you control three or more artifacts". */
    String toText() {
        final CardFilter f = CardFilter.parse(filter);
        final String many = number == 1 ? f.withArticle() : Lang.getNumeral(number) + " or more " + f.pluralText();
        final String cards = f.singularText().endsWith("card") ? f.singularText() : f.singularText() + " card";
        return switch (kind) {
            case NONE -> "";
            case YOU_CONTROL -> "you control " + many;
            case OPPONENTS_CONTROL -> number == 1 ? "an opponent controls " + many : "your opponents control " + many;
            case GRAVEYARD -> "there " + (number == 1 ? "is a " + cards : "are " + Lang.getNumeral(number) + " or more " + cards + "s")
                + " in your graveyard";
            case LIFE_AT_LEAST -> "you have " + number + " or more life";
            case LIFE_AT_MOST -> "you have " + number + " or less life";
            case HAND_AT_LEAST -> "you have " + number + " or more cards in hand";
            case HAND_AT_MOST -> number == 0 ? "you have no cards in hand" : "you have " + number + " or fewer cards in hand";
            case YOUR_TURN -> "it's your turn";
        };
    }

    void check(final List<String> problems, final String where) {
        if (kind.usesFilter) {
            CardDesign.checkFilter(filter, problems, where + ", the \"if\" part");
        }
    }
}
