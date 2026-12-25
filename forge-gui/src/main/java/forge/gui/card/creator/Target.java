package forge.gui.card.creator;

import java.util.EnumSet;

/** Who or what an effect applies to. */
public enum Target {
    ANY_TARGET("any target"),
    CHOSEN("target …"),
    EACH("each …"),
    THIS("this card"),
    THAT_CARD("the card that set this off"),
    SAME("the same target as before"),
    ATTACHED("the creature this is attached to"),
    YOU("you"),
    TARGET_PLAYER("target player"),
    TARGET_OPPONENT("target opponent"),
    EACH_OPPONENT("each opponent"),
    EACH_PLAYER("each player"),
    THAT_PLAYER("the player who set this off");

    public static final EnumSet<Target> CARDS = EnumSet.of(CHOSEN, EACH, THIS, THAT_CARD, SAME, ATTACHED);
    public static final EnumSet<Target> ONE_CARD = EnumSet.of(CHOSEN, THIS, THAT_CARD, SAME, ATTACHED);
    public static final EnumSet<Target> PLAYERS = EnumSet.of(YOU, TARGET_PLAYER, TARGET_OPPONENT, EACH_OPPONENT, EACH_PLAYER, THAT_PLAYER);
    public static final EnumSet<Target> CHOSEN_ONLY = EnumSet.of(CHOSEN);

    /** Whose cards "target …" and "each …" may be. */
    public enum Side {
        ANYONE("(anyone's)", "", "", ""),
        YOURS("you control", "YouCtrl", " you control", ""),
        ANOTHER_YOURS("you control, but not this card", "Other+YouCtrl", " you control", "another "),
        OPPONENTS("an opponent controls", "OppCtrl", " an opponent controls", ""),
        ANOTHER("except this card", "Other", "", "another ");

        private final String label;
        final String property;
        final String after;
        final String before;

        Side(final String label, final String property, final String after, final String before) {
            this.label = label;
            this.property = property;
            this.after = after;
            this.before = before;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final String label;

    Target(final String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }

    public boolean usesFilter() {
        return this == CHOSEN || this == EACH;
    }

    public boolean isChosen() {
        return this == ANY_TARGET || this == CHOSEN || this == TARGET_PLAYER || this == TARGET_OPPONENT;
    }
}
