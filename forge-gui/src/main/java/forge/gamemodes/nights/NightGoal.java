package forge.gamemodes.nights;

/** What is worth extra points tonight, on top of the place at the table. Open to everybody, but only the person at the screen is told. */
public enum NightGoal {
    BOUNTY("Bounty", "Knock out %s yourself.", 2),
    SWORD("By the Sword", "Take somebody out with commander damage.", 2),
    LAST_TWO("Stay for the End", "Be one of the last two players.", 1),
    HUNTER("Clear the Table", "Knock out two players.", 2),
    BIG_FINISH("Big Finish", "Win, and take the last two players out in the same turn.", 3),
    EARLY("Home before Midnight", "Win by turn ten.", 3),
    HEALTHY("Barely a Scratch", "Win with 30 life or more.", 2);

    private final String title;
    private final String text;
    private final int points;

    NightGoal(final String title, final String text, final int points) {
        this.title = title;
        this.text = text;
        this.points = points;
    }

    public String title() {
        return title;
    }

    public String text(final String target) {
        return text.contains("%s") ? String.format(text, target) : text;
    }

    public int points() {
        return points;
    }

    boolean needsTarget() {
        return this == BOUNTY;
    }

    boolean reachedBy(final NightReport r, final NightReport.Seat me, final String target) {
        switch (this) {
            case BOUNTY:
                return r.seats.stream().anyMatch(s -> s.name.equals(target) && me.name.equals(s.knockedOutBy));
            case SWORD:
                return r.seats.stream().anyMatch(s -> s.commanderDamage && me.name.equals(s.knockedOutBy));
            case LAST_TWO:
                return me.place <= 2;
            case HUNTER:
                return r.knockouts(me.name) >= 2;
            case BIG_FINISH:
                return me.place == 1 && r.seats.stream().filter(s -> s.place > 1 && s.outOnTurn == r.turns && me.name.equals(s.knockedOutBy)).count() >= 2;
            case EARLY:
                return me.place == 1 && r.rounds <= 10;
            case HEALTHY:
                return me.place == 1 && me.life >= 30;
            default:
                return false;
        }
    }
}
