package forge.gui.card.creator;

/** What sets an ability off. */
public enum Trigger {
    ENTERS("enters the battlefield", Shape.SUBJECT, "Mode$ ChangesZone | Origin$ Any | Destination$ Battlefield | ValidCard$ %s",
        "enters", "TriggeredCardLKICopy", null, null),
    DIES("dies", Shape.SUBJECT, "Mode$ ChangesZone | Origin$ Battlefield | Destination$ Graveyard | ValidCard$ %s",
        "dies", "TriggeredCardLKICopy", null, null),
    LEAVES("leaves the battlefield", Shape.SUBJECT, "Mode$ ChangesZone | Origin$ Battlefield | Destination$ Any | ValidCard$ %s",
        "leaves the battlefield", "TriggeredCardLKICopy", null, null),
    ATTACKS("attacks", Shape.SUBJECT, "Mode$ Attacks | ValidCard$ %s", "attacks", "TriggeredAttackerLKICopy", null, null),
    BLOCKS("blocks", Shape.SUBJECT, "Mode$ Blocks | ValidCard$ %s", "blocks", "TriggeredBlockerLKICopy", null, null),
    BLOCKED("becomes blocked", Shape.SUBJECT, "Mode$ AttackerBlocked | ValidCard$ %s", "becomes blocked",
        "TriggeredAttackerLKICopy", null, null),
    COMBAT_DAMAGE("deals combat damage to a player", Shape.SUBJECT,
        "Mode$ DamageDone | ValidSource$ %s | ValidTarget$ Player | CombatDamage$ True", "deals combat damage to a player",
        "TriggeredSourceLKICopy", "TriggeredTarget", "TriggerCount$DamageAmount"),
    DEALS_DAMAGE("deals damage", Shape.SUBJECT, "Mode$ DamageDealtOnce | ValidSource$ %s", "deals damage",
        "TriggeredSourceLKICopy", null, "TriggerCount$DamageAmount"),
    IS_DAMAGED("is dealt damage", Shape.SUBJECT, "Mode$ DamageDoneOnce | ValidTarget$ %s", "is dealt damage",
        "TriggeredTargetLKICopy", null, "TriggerCount$DamageAmount"),
    TAPPED("becomes tapped", Shape.SUBJECT, "Mode$ Taps | ValidCard$ %s", "becomes tapped", "TriggeredCardLKICopy", null, null),
    TARGETED("becomes the target of a spell or ability", Shape.SUBJECT, "Mode$ BecomesTarget | ValidTarget$ %s",
        "becomes the target of a spell or ability", "TriggeredTargetLKICopy", null, null),
    CAST_THIS("you cast this card", Shape.NONE, "Mode$ SpellCast | ValidCard$ Card.Self", "When you cast this spell", null, null, null),
    CASTS("a player casts a … spell", Shape.PLAYER_CARD, "Mode$ SpellCast | ValidCard$ %s | ValidActivatingPlayer$ %p",
        "cast|casts", null, "TriggeredActivator", null),
    SACRIFICES("a player sacrifices a …", Shape.PLAYER_CARD, "Mode$ Sacrificed | ValidPlayer$ %p | ValidCard$ %s",
        "sacrifice|sacrifices", null, null, null),
    DRAWS("a player draws a card", Shape.PLAYER, "Mode$ Drawn | ValidCard$ Card.%o", "draw a card|draws a card", null, "TriggeredPlayer", null),
    DISCARDS("a player discards a card", Shape.PLAYER, "Mode$ Discarded | ValidCard$ Card.%o", "discard a card|discards a card", null, null, null),
    GAINS_LIFE("a player gains life", Shape.PLAYER, "Mode$ LifeGained | ValidPlayer$ %p", "gain life|gains life",
        null, "TriggeredPlayer", "TriggerCount$LifeAmount"),
    LOSES_LIFE("a player loses life", Shape.PLAYER, "Mode$ LifeLost | ValidPlayer$ %p", "lose life|loses life",
        null, "TriggeredPlayer", "TriggerCount$LifeAmount"),
    YOU_ATTACK("you attack with one or more creatures", Shape.NONE, "Mode$ AttackersDeclared | AttackingPlayer$ You",
        "Whenever you attack", null, null, null),
    UPKEEP("the upkeep begins", Shape.TURN, "Mode$ Phase | Phase$ Upkeep | ValidPlayer$ %p", "upkeep", null, "TriggeredPlayer", null),
    DRAW_STEP("the draw step begins", Shape.TURN, "Mode$ Phase | Phase$ Draw | ValidPlayer$ %p", "draw step", null, "TriggeredPlayer", null),
    COMBAT("combat begins", Shape.TURN, "Mode$ Phase | Phase$ BeginCombat | ValidPlayer$ %p", "combat", null, "TriggeredPlayer", null),
    END_STEP("the end step begins", Shape.TURN, "Mode$ Phase | Phase$ End of Turn | ValidPlayer$ %p", "end step", null, "TriggeredPlayer", null);

    /** What the form has to ask for: a card, a player, both, or whose turn. */
    public enum Shape { SUBJECT, PLAYER, PLAYER_CARD, TURN, NONE }

    /** Which card a SUBJECT trigger watches. */
    public enum Who {
        THIS("this card"), ANOTHER_YOURS("another … you control"), ANY_YOURS("any … you control"),
        OPPONENTS("a … an opponent controls"), ANOTHER("any other …"), ANY("any …"), ATTACHED("the creature this is attached to");

        private final String label;

        Who(final String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Player {
        YOU("you", "You", "YouOwn"), OPPONENT("an opponent", "Player.Opponent", "OppOwn"), ANYONE("any player", "Player", "");

        private final String label;
        final String valid;
        final String owns;

        Player(final String label, final String valid, final String owns) {
            this.label = label;
            this.valid = valid;
            this.owns = owns;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final String label;
    public final Shape shape;
    private final String script;
    private final String verb;
    /** How an effect refers to the card or player that set it off, and to the amount of damage or life. */
    public final String cardRef;
    public final String playerRef;
    public final String amountRef;

    Trigger(final String label, final Shape shape, final String script, final String verb, final String cardRef,
            final String playerRef, final String amountRef) {
        this.label = label;
        this.shape = shape;
        this.script = script;
        this.verb = verb;
        this.cardRef = cardRef;
        this.playerRef = playerRef;
        this.amountRef = amountRef;
    }

    @Override
    public String toString() {
        return label;
    }

    String toScript(final Who who, final Player player, final String filter) {
        String valid = "";
        if (shape == Shape.SUBJECT) {
            valid = validFor(who, filter);
        } else if (shape == Shape.PLAYER_CARD) {
            valid = CardFilter.parse(filter).toValid(this == SACRIFICES);
        }
        String s = script.replace("%s", valid).replace("%p", player.valid)
            .replace("Card.%o", player.owns.isEmpty() ? "Card" : "Card." + player.owns);
        if (!(shape == Shape.SUBJECT && who == Who.THIS) && this != CAST_THIS) {
            s += " | TriggerZones$ Battlefield";
        }
        return s;
    }

    static String validFor(final Who who, final String filter) {
        final CardFilter f = CardFilter.parse(filter);
        return switch (who) {
            case THIS -> "Card.Self";
            case ANOTHER_YOURS -> f.toValid(true, "Other", "YouCtrl");
            case ANY_YOURS -> f.toValid(true, "YouCtrl");
            case OPPONENTS -> f.toValid(true, "OppCtrl");
            case ANOTHER -> f.toValid(true, "Other");
            case ANY -> f.toValid(true);
            case ATTACHED -> "Card.AttachedBy";
        };
    }

    /** "Whenever another creature you control dies". */
    String toText(final Who who, final Player player, final String filter) {
        final CardFilter f = CardFilter.parse(filter);
        final String[] verbs = verb.split("\\|");
        return switch (shape) {
            case NONE -> verb;
            case SUBJECT -> {
                final String subject = switch (who) {
                    case THIS -> "CARDNAME";
                    case ANOTHER_YOURS -> "another " + f.singularText() + " you control";
                    case ANY_YOURS -> f.withArticle() + " you control";
                    case OPPONENTS -> f.withArticle() + " an opponent controls";
                    case ANOTHER -> "another " + f.singularText();
                    case ANY -> f.withArticle();
                    case ATTACHED -> "the attached creature";
                };
                final boolean once = who == Who.THIS && (this == ENTERS || this == DIES || this == LEAVES);
                yield (once ? "When " : "Whenever ") + subject + " " + verb;
            }
            case PLAYER -> "Whenever " + subjectText(player) + " " + (player == Player.YOU ? verbs[0] : verbs[1]);
            case PLAYER_CARD -> {
                final String noun = this == CASTS && !f.singularText().endsWith("spell")
                    ? ("card".equals(f.singularText()) ? "a spell" : f.withArticle() + " spell") : f.withArticle();
                yield "Whenever " + subjectText(player) + " " + (player == Player.YOU ? verbs[0] : verbs[1]) + " " + noun;
            }
            case TURN -> {
                final String whose = switch (player) {
                    case YOU -> "your";
                    case OPPONENT -> "each opponent's";
                    case ANYONE -> "each player's";
                };
                yield this == COMBAT ? "At the beginning of combat on " + whose + " turn"
                    : "At the beginning of " + whose + " " + verb;
            }
        };
    }

    private static String subjectText(final Player player) {
        return switch (player) {
            case YOU -> "you";
            case OPPONENT -> "an opponent";
            case ANYONE -> "a player";
        };
    }
}
