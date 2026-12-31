package forge.gamemodes.nights;

/** The talk before the first game of a season: how strong the decks are, and from which turn a combo is fair play. */
public enum RuleZero {
    KITCHEN_TABLE("Kitchen Table", "Precon-strength decks. Nobody plays a game-winning combo.", 2, 99),
    TUNED("Tuned Decks", "Upgraded decks. Combos are fine once everybody has had a game (from turn seven).", 3, 7),
    NO_HOLDS_BARRED("No Holds Barred", "The best cards, tutors, and combos as soon as somebody has them.", 5, 0);

    private final String title;
    private final String text;
    private final int bracket;
    private final int comboFromTurn;

    RuleZero(final String title, final String text, final int bracket, final int comboFromTurn) {
        this.title = title;
        this.text = text;
        this.bracket = bracket;
        this.comboFromTurn = comboFromTurn;
    }

    public String title() {
        return title;
    }

    public String text() {
        return text;
    }

    /** The highest Commander bracket a rival's deck is built for. */
    public int bracket() {
        return bracket;
    }

    /** The first own turn on which the AI players go for a combo; 99 = never. */
    public int comboFromTurn() {
        return comboFromTurn;
    }

    public boolean combos() {
        return comboFromTurn < 99;
    }

    @Override
    public String toString() {
        return title;
    }
}
