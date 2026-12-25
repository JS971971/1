package forge.gui.card.creator;

import java.util.List;

/** A number on a card: fixed, or counted while the game is running. */
public final class Amount {
    public enum Kind {
        NUMBER("a set number", false),
        X_PAID("X, from the mana cost", false),
        YOU_CONTROL("the number of … you control", true),
        OPPONENTS_CONTROL("the number of … your opponents control", true),
        BATTLEFIELD("the number of … on the battlefield", true),
        GRAVEYARD("the number of … in your graveyard", true),
        HAND("the number of cards in your hand", false),
        LIFE("your life total", false),
        OPPONENTS("the number of opponents you have", false),
        POWER("this card's power", false),
        TOUGHNESS("this card's toughness", false),
        COUNTERS("the number of +1/+1 counters on this card", false),
        THAT_MUCH("that much (the damage or life that set this off)", false),
        THAT_POWER("the power of the creature that set this off", false);

        private final String label;
        public final boolean usesFilter;

        Kind(final String label, final boolean usesFilter) {
            this.label = label;
            this.usesFilter = usesFilter;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public Kind kind = Kind.NUMBER;
    public int number = 1;
    public String filter = "creature";

    public Amount() { }

    public Amount(final int number) {
        this.number = number;
    }

    public Amount(final Kind kind, final String filter) {
        this.kind = kind;
        this.filter = filter;
    }

    public boolean isNumber() {
        return kind == Kind.NUMBER;
    }

    /** What the engine counts, or null for a fixed number and for X, which it asks the player for. */
    String count(final Trigger trigger) {
        return switch (kind) {
            case NUMBER, X_PAID -> null;
            case YOU_CONTROL -> "Count$Valid " + CardFilter.parse(filter).toValid(true, "YouCtrl");
            case OPPONENTS_CONTROL -> "Count$Valid " + CardFilter.parse(filter).toValid(true, "OppCtrl");
            case BATTLEFIELD -> "Count$Valid " + CardFilter.parse(filter).toValid(true);
            case GRAVEYARD -> "Count$ValidGraveyard " + CardFilter.parse(filter).toValid(false, "YouOwn");
            case HAND -> "Count$ValidHand Card.YouOwn";
            case LIFE -> "Count$YourLifeTotal";
            case OPPONENTS -> "PlayerCountOpponents$Amount";
            case POWER -> "Count$CardPower";
            case TOUGHNESS -> "Count$CardToughness";
            case COUNTERS -> "Count$CardCounters.P1P1";
            case THAT_MUCH -> trigger == null || trigger.amountRef == null ? "Number$0" : trigger.amountRef;
            case THAT_POWER -> trigger == null || trigger.cardRef == null ? "Number$0"
                : trigger.cardRef.replace("LKICopy", "") + "$CardPower";
        };
    }

    /** "the number of artifacts you control", for the "where X is" part of the rules text. */
    String whereText() {
        final CardFilter f = CardFilter.parse(filter);
        return switch (kind) {
            case NUMBER, X_PAID -> null;
            case YOU_CONTROL -> "the number of " + f.pluralText() + " you control";
            case OPPONENTS_CONTROL -> "the number of " + f.pluralText() + " your opponents control";
            case BATTLEFIELD -> "the number of " + f.pluralText() + " on the battlefield";
            case GRAVEYARD -> "the number of " + (f.pluralText().endsWith("cards") ? f.pluralText() : f.singularText() + " cards")
                + " in your graveyard";
            case HAND -> "the number of cards in your hand";
            case LIFE -> "your life total";
            case OPPONENTS -> "the number of opponents you have";
            case POWER -> "CARDNAME's power";
            case TOUGHNESS -> "CARDNAME's toughness";
            case COUNTERS -> "the number of +1/+1 counters on CARDNAME";
            case THAT_MUCH -> "that much";
            case THAT_POWER -> "that creature's power";
        };
    }

    void check(final List<String> problems, final Trigger trigger, final String where) {
        if (kind.usesFilter) {
            CardDesign.checkFilter(filter, problems, where);
        }
        if (kind == Kind.THAT_MUCH && (trigger == null || trigger.amountRef == null)) {
            problems.add(where + ": \"that much\" only works when damage or life set the ability off.");
        }
        if (kind == Kind.THAT_POWER && (trigger == null || trigger.cardRef == null)) {
            problems.add(where + ": no creature sets this ability off, so there is no power to use.");
        }
    }
}
