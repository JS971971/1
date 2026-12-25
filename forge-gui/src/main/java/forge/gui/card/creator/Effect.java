package forge.gui.card.creator;

import java.util.EnumSet;

/** Something a card can do. The scripts and wording live in {@link EffectStep}. */
public enum Effect {
    DAMAGE("Deal damage", Group.HURT, damageTargets(), "amount"),
    DESTROY("Destroy", Group.HURT, Target.CARDS),
    EXILE("Exile", Group.HURT, Target.CARDS),
    EXILE_UNTIL("Exile until this card leaves", Group.HURT, Target.CHOSEN_ONLY),
    BOUNCE("Return to hand from the battlefield", Group.HURT, Target.CARDS),
    SACRIFICE("Make a player sacrifice", Group.HURT, Target.PLAYERS, "amount", "card"),
    TAP("Tap", Group.HURT, Target.CARDS),
    STEAL("Gain control", Group.HURT, Target.CHOSEN_ONLY, "duration"),
    FIGHT("Fight with this card", Group.HURT, Target.CHOSEN_ONLY),
    COUNTER_SPELL("Counter target spell", Group.HURT, null, "card"),
    LOSE_LIFE("Lose life", Group.HURT, Target.PLAYERS, "amount"),
    POISON("Give poison counters", Group.HURT, Target.PLAYERS, "amount"),
    DISCARD("Discard cards", Group.HURT, Target.PLAYERS, "amount", "random"),
    MILL("Mill cards", Group.HURT, Target.PLAYERS, "amount"),

    BOOST("Give +X/+X or abilities until end of turn", Group.HELP, Target.CARDS, "stats", "keywords"),
    COUNTERS("Put counters on", Group.HELP, Target.CARDS, "amount", "counter"),
    UNBLOCKABLE("Can't be blocked this turn", Group.HELP, Target.ONE_CARD),
    UNTAP("Untap", Group.HELP, Target.CARDS),
    FLICKER("Exile, then bring straight back", Group.HELP, Target.CHOSEN_ONLY),
    COPY("Create token copies of", Group.HELP, Target.ONE_CARD, "amount"),
    TOKEN("Create tokens", Group.HELP, null, "amount", "token"),
    GAIN_LIFE("Gain life", Group.HELP, Target.PLAYERS, "amount"),

    DRAW("Draw cards", Group.CARDS, Target.PLAYERS, "amount"),
    SCRY("Scry", Group.CARDS, null, "amount"),
    SURVEIL("Surveil", Group.CARDS, null, "amount"),
    IMPULSE("Exile the top cards and play them this turn", Group.CARDS, null, "amount"),
    SEARCH("Search your library", Group.CARDS, null, "amount", "card", "searchTo"),
    REGROW("Return from your graveyard", Group.CARDS, null, "card", "returnTo"),
    ADD_MANA("Add mana", Group.CARDS, null, "amount", "color"),

    PROLIFERATE("Proliferate", Group.OTHER, null),
    EXTRA_COMBAT("Extra combat phase", Group.OTHER, null),
    EXTRA_TURN("Extra turn", Group.OTHER, null),
    FOG("Prevent all combat damage this turn", Group.OTHER, null),
    SACRIFICE_THIS("Sacrifice this card", Group.OTHER, null),
    WIN("Win the game", Group.OTHER, null),
    LOSE("Lose the game", Group.OTHER, Target.PLAYERS);

    public enum Group { HURT, HELP, CARDS, OTHER }

    private final String label;
    public final Group group;
    /** What it can apply to, or null when there is nothing to choose. */
    public final EnumSet<Target> targets;
    private final EnumSet<Field> fields = EnumSet.noneOf(Field.class);

    /** The extra boxes the form shows. */
    public enum Field { AMOUNT, CARD, STATS, KEYWORDS, COUNTER, TOKEN, SEARCHTO, RETURNTO, COLOR, DURATION, RANDOM }

    Effect(final String label, final Group group, final EnumSet<Target> targets, final String... fields) {
        this.label = label;
        this.group = group;
        this.targets = targets;
        for (final String f : fields) {
            this.fields.add(Field.valueOf(f.toUpperCase(java.util.Locale.ROOT)));
        }
    }

    private static EnumSet<Target> damageTargets() {
        return EnumSet.allOf(Target.class);
    }

    public boolean uses(final Field field) {
        return fields.contains(field);
    }

    @Override
    public String toString() {
        return label;
    }
}
