package forge.gui.card.creator;

import forge.util.Lang;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** One thing an ability does, with its choices filled in. */
public final class EffectStep {
    public enum SearchTo {
        HAND("into your hand", "Hand", ""), BATTLEFIELD("onto the battlefield", "Battlefield", ""),
        BATTLEFIELD_TAPPED("onto the battlefield tapped", "Battlefield", " | Tapped$ True");

        private final String label;
        final String zone;
        final String extra;

        SearchTo(final String label, final String zone, final String extra) {
            this.label = label;
            this.zone = zone;
            this.extra = extra;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public Effect effect = Effect.DAMAGE;
    public Target target = Target.ANY_TARGET;
    public Target.Side side = Target.Side.ANYONE;
    /** What "target …" and "each …" look for. */
    public String filter = "creature";
    /** The card asked for by a search, a sacrifice, a return or a counterspell. */
    public String card = "";
    public Amount amount = new Amount(1);
    public Amount power = new Amount(1);
    public Amount toughness = new Amount(1);
    public List<String> keywords = new ArrayList<>();
    public String counter = "P1P1";
    public TokenSpec token = new TokenSpec();
    public SearchTo to = SearchTo.HAND;
    /** One of W U B R G C, or Any. */
    public String color = "Any";
    public boolean forever;
    public boolean random;
    public boolean upTo;

    public EffectStep() { }

    public EffectStep(final Effect effect, final Target target) {
        this.effect = effect;
        this.target = target;
    }

    /** Moves the choices to ones the effect allows, after the effect changes. */
    public void fitToEffect() {
        if (effect.targets != null && !effect.targets.contains(target)) {
            target = effect.targets.contains(Target.CHOSEN) ? Target.CHOSEN : effect.targets.iterator().next();
        }
        if (card == null || card.isBlank()) {
            card = effect == Effect.SEARCH ? "basic land" : effect == Effect.COUNTER_SPELL ? "" : "creature";
        }
    }

    /** What the steps of one ability share while it is written out. */
    static final class Writer {
        final int ability;
        final Trigger trigger;
        final List<String> svars = new ArrayList<>();
        /** The token scripts the card needs: file name, then script. */
        final java.util.Map<String, String> tokens;
        boolean usesX;
        private int counted;
        private int letters;
        private final List<String> where = new ArrayList<>();
        /** Letters the ability has already explained, so later steps can use them again. */
        private final List<String> explained = new ArrayList<>();

        Writer(final int ability, final Trigger trigger, final java.util.Map<String, String> tokens) {
            this.ability = ability;
            this.trigger = trigger;
            this.tokens = tokens;
        }

        String value(final Amount a) {
            if (a.kind == Amount.Kind.NUMBER) {
                return String.valueOf(a.number);
            }
            if (a.kind == Amount.Kind.X_PAID) {
                usesX = true;
                return "X";
            }
            final String name = "A" + ability + "N" + ++counted;
            svars.add("SVar:" + name + ":" + a.count(trigger));
            return name;
        }

        /** "3", "X" or "that much"; a counted number adds a "where X is …" to the end of the sentence. */
        String number(final Amount a) {
            if (a.kind == Amount.Kind.NUMBER) {
                return String.valueOf(a.number);
            } else if (a.kind == Amount.Kind.X_PAID) {
                letters = Math.max(letters, 1);
                return "X";
            } else if (a.kind == Amount.Kind.THAT_MUCH) {
                return "that much";
            }
            final String is = " is " + a.whereText();
            for (final String w : explained) {
                if (w.endsWith(is)) {
                    return w.substring(0, 1);
                }
            }
            final String letter = String.valueOf("XYZVW".charAt(Math.min(letters++, 4)));
            where.add(letter + is);
            explained.add(letter + is);
            return letter;
        }

        /** "a card", "two cards", "X cards", "that many cards". */
        String count(final Amount a, final String noun, final String plural) {
            final String n = number(a);
            if ("that much".equals(n)) {
                return "that many " + plural;
            } else if ("1".equals(n)) {
                return (noun.matches("(?i)(?:[aeio]|un).*") ? "an " : "a ") + noun;
            } else if (n.matches("\\d+")) {
                return Lang.getNumeral(Integer.parseInt(n)) + " " + plural;
            }
            return n + " " + plural;
        }

        String takeWhere() {
            final String s = where.isEmpty() ? "" : ", where " + String.join(" and ", where);
            where.clear();
            return s;
        }
    }

    /** A sentence kept in parts, so it can also be written as "you may have …". No subject means "you", left unsaid. */
    record Phrase(String subject, String verb, String verbs, String rest) {
        String plain() {
            return subject == null ? verb + rest : subject + " " + ("you".equals(subject) || subject.startsWith("+") ? verb : verbs) + rest;
        }

        String optional() {
            return subject == null || "you".equals(subject) ? "you may " + verb + rest : "you may have " + subject + " " + verb + rest;
        }
    }

    private String valid() {
        return CardFilter.parse(filter).toValid(true, side.property);
    }

    private String targetScript(final Writer w) {
        final String upToScript = upTo ? " | TargetMin$ 0 | TargetMax$ 1" : "";
        return switch (target) {
            case ANY_TARGET -> "ValidTgts$ Any" + upToScript;
            case CHOSEN -> "ValidTgts$ " + valid() + " | TgtPrompt$ Select " + targetText() + upToScript;
            case THIS -> "Defined$ Self";
            case THAT_CARD -> "Defined$ " + (w.trigger == null || w.trigger.cardRef == null ? "Self" : w.trigger.cardRef);
            case SAME -> "Defined$ Targeted";
            case ATTACHED -> "Defined$ AttachedBy Self";
            case YOU -> "Defined$ You";
            case TARGET_PLAYER -> "ValidTgts$ Player" + upToScript;
            case TARGET_OPPONENT -> "ValidTgts$ Opponent" + upToScript;
            case EACH_OPPONENT -> "Defined$ Player.Opponent";
            case EACH_PLAYER -> "Defined$ Player";
            case THAT_PLAYER -> "Defined$ " + (w.trigger == null || w.trigger.playerRef == null ? "You" : w.trigger.playerRef);
            case EACH -> throw new IllegalStateException("EACH has scripts of its own");
        };
    }

    String targetText() {
        final CardFilter f = CardFilter.parse(filter);
        final String upToText = upTo ? "up to one " : "";
        return switch (target) {
            case ANY_TARGET -> upToText + "any target";
            case CHOSEN -> upToText + (side.before + "target " + f.singularText() + side.after).trim();
            case EACH -> "each " + (side.before.isEmpty() ? "" : "other ") + f.singularText()
                + (side == Target.Side.OPPONENTS ? " your opponents control" : side.after);
            case THIS -> "CARDNAME";
            case THAT_CARD -> "that creature";
            case SAME -> "it";
            case ATTACHED -> "the attached creature";
            case YOU -> "you";
            case TARGET_PLAYER -> upToText + "target player";
            case TARGET_OPPONENT -> upToText + "target opponent";
            case EACH_OPPONENT -> "each opponent";
            case EACH_PLAYER -> "each player";
            case THAT_PLAYER -> "that player";
        };
    }

    /** The abilities this step runs, in order. Names of helper lines start with the ability's own prefix. */
    List<String> toScript(final Writer w, final String id) {
        final List<String> out = new ArrayList<>();
        final boolean each = target == Target.EACH && effect.targets != null;
        switch (effect) {
            case DAMAGE -> out.add(each ? "DamageAll | ValidCards$ " + valid() + " | NumDmg$ " + w.value(amount)
                + " | ValidDescription$ " + targetText() + "."
                : "DealDamage | " + targetScript(w) + " | NumDmg$ " + w.value(amount));
            case DESTROY -> out.add(each ? "DestroyAll | ValidCards$ " + valid() : "Destroy | " + targetScript(w));
            case EXILE -> out.add(move(w, each, "Exile", ""));
            case EXILE_UNTIL -> out.add(move(w, false, "Exile", " | Duration$ UntilHostLeavesPlay"));
            case BOUNCE -> out.add(move(w, each, "Hand", ""));
            case SACRIFICE -> out.add("Sacrifice | " + targetScript(w) + " | SacValid$ " + CardFilter.parse(card).toValid(true)
                + " | SacMessage$ " + CardFilter.parse(card).singularText() + " | Amount$ " + w.value(amount));
            case TAP -> out.add(each ? "TapAll | ValidCards$ " + valid() : "Tap | " + targetScript(w));
            case UNTAP -> out.add(each ? "UntapAll | ValidCards$ " + valid() : "Untap | " + targetScript(w));
            case STEAL -> out.add("GainControl | " + targetScript(w)
                + (forever ? "" : " | LoseControl$ EOT | Untap$ True | AddKWs$ Haste"));
            case FIGHT -> out.add("Fight | Defined$ Self | " + targetScript(w));
            case COUNTER_SPELL -> out.add("Counter | TargetType$ Spell | ValidTgts$ " + CardFilter.parse(card).toValid(false)
                + " | TgtPrompt$ Select target spell");
            case LOSE_LIFE -> out.add("LoseLife | " + targetScript(w) + " | LifeAmount$ " + w.value(amount));
            case GAIN_LIFE -> out.add("GainLife | " + targetScript(w) + " | LifeAmount$ " + w.value(amount));
            case POISON -> out.add("Poison | " + targetScript(w) + " | Num$ " + w.value(amount));
            case DISCARD -> out.add("Discard | " + targetScript(w) + " | NumCards$ " + w.value(amount)
                + " | Mode$ " + (random ? "Random" : "TgtChoose"));
            case MILL -> out.add("Mill | " + targetScript(w) + " | NumCards$ " + w.value(amount));
            case DRAW -> out.add("Draw | " + targetScript(w) + " | NumCards$ " + w.value(amount));
            case BOOST -> {
                final String kw = keywords.isEmpty() ? "" : " | KW$ " + KeywordChoice.join(keywords);
                final String stats = hasStats() ? " | NumAtt$ " + signed(w, power) + " | NumDef$ " + signed(w, toughness) : "";
                out.add((each ? "PumpAll | ValidCards$ " + valid() : "Pump | " + targetScript(w)) + stats + kw);
            }
            case COUNTERS -> out.add((each ? "PutCounterAll | ValidCards$ " + valid() : "PutCounter | " + targetScript(w))
                + " | CounterType$ " + counter + " | CounterNum$ " + w.value(amount));
            case UNBLOCKABLE -> {
                w.svars.add("SVar:" + id + "Static:Mode$ CantBlockBy | ValidAttacker$ Card.IsRemembered"
                    + " | Description$ This creature can't be blocked this turn.");
                final String remember = target == Target.CHOSEN ? targetScript(w) + " | RememberObjects$ Targeted"
                    : "RememberObjects$ " + targetScript(w).replace("Defined$ ", "");
                out.add("Effect | " + remember + " | ExileOnMoved$ Battlefield | StaticAbilities$ " + id + "Static");
            }
            case FLICKER -> {
                out.add("ChangeZone | " + targetScript(w) + " | Origin$ Battlefield | Destination$ Exile | RememberTargets$ True");
                out.add("ChangeZone | Defined$ Remembered | Origin$ All | Destination$ Battlefield");
                out.add("Cleanup | ClearRemembered$ True");
            }
            case COPY -> out.add("CopyPermanent | " + targetScript(w) + " | NumCopies$ " + w.value(amount));
            case TOKEN -> {
                final String custom = token.customScript();
                if (custom != null) {
                    w.tokens.put(token.scriptName(), custom);
                }
                out.add("Token | TokenAmount$ " + w.value(amount) + " | TokenScript$ " + token.scriptName() + " | TokenOwner$ You");
            }
            case SCRY -> out.add("Scry | ScryNum$ " + w.value(amount));
            case SURVEIL -> out.add("Surveil | Amount$ " + w.value(amount));
            case IMPULSE -> {
                w.svars.add("SVar:" + id + "Play:Mode$ Continuous | MayPlay$ True | Affected$ Card.IsRemembered"
                    + " | AffectedZone$ Exile | Description$ You may play the exiled cards this turn.");
                out.add("Dig | Defined$ You | DigNum$ " + w.value(amount)
                    + " | ChangeNum$ All | DestinationZone$ Exile | RememberChanged$ True");
                out.add("Effect | RememberObjects$ RememberedCard | StaticAbilities$ " + id + "Play | ForgetOnMoved$ Exile");
                out.add("Cleanup | ClearRemembered$ True");
            }
            case SEARCH -> out.add("ChangeZone | Origin$ Library | Destination$ " + to.zone + " | ChangeType$ "
                + CardFilter.parse(card).toValid(false) + " | ChangeTypeDesc$ " + CardFilter.parse(card).singularText()
                + " | ChangeNum$ " + w.value(amount) + to.extra);
            case REGROW -> out.add("ChangeZone | Origin$ Graveyard | Destination$ " + to.zone + " | ValidTgts$ "
                + CardFilter.parse(card).toValid(false, "YouOwn") + " | TgtPrompt$ Select target " + cardNoun(false)
                + " in your graveyard" + to.extra);
            case ADD_MANA -> out.add("Mana | Produced$ " + color + " | Amount$ " + w.value(amount));
            case PROLIFERATE -> out.add("Proliferate");
            case EXTRA_COMBAT -> out.add("AddPhase | ExtraPhase$ Combat | AfterPhase$ EndCombat");
            case EXTRA_TURN -> out.add("AddTurn | Defined$ You | NumTurns$ 1");
            case FOG -> out.add("Fog");
            case SACRIFICE_THIS -> out.add("Sacrifice | SacValid$ Self");
            case WIN -> out.add("WinsGame | Defined$ You");
            case LOSE -> out.add("LosesGame | " + targetScript(w));
        }
        return out;
    }

    private String move(final Writer w, final boolean each, final String to0, final String extra) {
        return each ? "ChangeZoneAll | ChangeType$ " + valid() + " | Origin$ Battlefield | Destination$ " + to0
            : "ChangeZone | " + targetScript(w) + " | Origin$ Battlefield | Destination$ " + to0 + extra;
    }

    boolean hasStats() {
        return !(power.isNumber() && power.number == 0 && toughness.isNumber() && toughness.number == 0);
    }

    static String signed(final Writer w, final Amount a) {
        final String v = w.value(a);
        return v.startsWith("-") ? v : "+" + v;
    }

    static String signedText(final Writer w, final Amount a) {
        final String v = w.number(a);
        return v.startsWith("-") ? v : "+" + ("that much".equals(v) ? "X" : v);
    }

    private String cardNoun(final boolean plural) {
        final String s = CardFilter.parse(card).singularText();
        return s.endsWith("card") ? s + (plural ? "s" : "") : s + (plural ? " cards" : " card");
    }

    Phrase toPhrase(final Writer w) {
        final String t = effect.targets == null ? "" : targetText();
        final boolean toYou = target == Target.YOU;
        final String who = toYou ? null : t;
        return switch (effect) {
            case DAMAGE -> new Phrase("CARDNAME", "deal", "deals", " " + w.number(amount) + " damage to " + t);
            case DESTROY -> new Phrase(null, "destroy", "", " " + t);
            case EXILE -> new Phrase(null, "exile", "", " " + t);
            case EXILE_UNTIL -> new Phrase(null, "exile", "", " " + t + " until CARDNAME leaves the battlefield");
            case BOUNCE -> new Phrase(null, "return", "", " " + t + " to its owner's hand");
            case SACRIFICE -> new Phrase(who, "sacrifice", "sacrifices", " " + w.count(amount, CardFilter.parse(card).singularText(),
                CardFilter.parse(card).pluralText()));
            case TAP -> new Phrase(null, "tap", "", " " + t);
            case UNTAP -> new Phrase(null, "untap", "", " " + t);
            case STEAL -> new Phrase(null, "gain", "", " control of " + t
                + (forever ? "" : " until end of turn. Untap it. It gains haste until end of turn"));
            case FIGHT -> new Phrase("CARDNAME", "fight", "fights", " " + t);
            case COUNTER_SPELL -> {
                final String s = CardFilter.parse(card).singularText();
                yield new Phrase(null, "counter", "", " target " + (s.equals("card") || s.equals("spell") ? "" : s + " ") + "spell");
            }
            case LOSE_LIFE -> new Phrase(t, "lose", "loses", " " + w.number(amount) + " life");
            case GAIN_LIFE -> new Phrase(t, "gain", "gains", " " + w.number(amount) + " life");
            case POISON -> new Phrase(t, "get", "gets", " " + w.count(amount, "poison counter", "poison counters"));
            case DISCARD -> new Phrase(who, "discard", "discards", " " + w.count(amount, "card", "cards") + (random ? " at random" : ""));
            case MILL -> new Phrase(who, "mill", "mills", " " + w.count(amount, "card", "cards"));
            case DRAW -> new Phrase(who, "draw", "draws", " " + w.count(amount, "card", "cards"));
            case BOOST -> {
                final String gained = keywordText(keywords);
                if (!hasStats()) {
                    yield new Phrase(t, "gain", "gains", " " + gained + " until end of turn");
                }
                yield new Phrase(t, "get", "gets", " " + signedText(w, power) + "/" + signedText(w, toughness)
                    + (keywords.isEmpty() ? "" : " and gains " + gained) + " until end of turn");
            }
            case COUNTERS -> new Phrase(null, "put", "", " " + w.count(amount, CounterKind.textOf(counter) + " counter",
                CounterKind.textOf(counter) + " counters") + " on " + t);
            case UNBLOCKABLE -> new Phrase(t, "be unblockable", "can't be blocked", " this turn");
            case FLICKER -> new Phrase(null, "exile", "", " " + t + ", then return it to the battlefield under its owner's control");
            case COPY -> new Phrase(null, "create", "", " " + w.count(amount, "token that's a copy", "tokens that are copies") + " of " + t);
            case TOKEN -> {
                final String one = token.text();
                yield new Phrase(null, "create", "", " " + w.count(amount, one, one.replaceFirst(" token(?= |$)", " tokens")));
            }
            case SCRY -> new Phrase(null, "scry", "", " " + w.number(amount));
            case SURVEIL -> new Phrase(null, "surveil", "", " " + w.number(amount));
            case IMPULSE -> {
                final String n = w.number(amount);
                yield new Phrase(null, "exile", "", "1".equals(n) ? " the top card of your library. You may play it this turn"
                    : " the top " + (n.matches("\\d+") ? Lang.getNumeral(Integer.parseInt(n)) : n) + " cards of your library. You may play them this turn");
            }
            case SEARCH -> {
                final boolean one = amount.isNumber() && amount.number == 1;
                final String n = one ? "" : "up to " + w.count(amount, cardNoun(false), cardNoun(true));
                yield new Phrase(null, "search", "", " your library for " + (one ? w.count(amount, cardNoun(false), "") : n)
                    + ", put " + (one ? "it " : "them ") + to + ", then shuffle");
            }
            case REGROW -> new Phrase(null, "return", "", " target " + cardNoun(false) + " from your graveyard "
                + (to == SearchTo.HAND ? "to your hand" : to.toString().replace("onto", "to")));
            case ADD_MANA -> {
                final String n = w.number(amount);
                if ("Any".equals(color)) {
                    yield new Phrase(null, "add", "", "1".equals(n) ? " one mana of any color"
                        : " " + (n.matches("\\d+") ? Lang.getNumeral(Integer.parseInt(n)) : n) + " mana of any one color");
                }
                final String symbol = "{" + color + "}";
                yield new Phrase(null, "add", "", " " + (n.matches("[1-6]") ? symbol.repeat(Integer.parseInt(n)) : n + " " + symbol));
            }
            case PROLIFERATE -> new Phrase(null, "proliferate", "", "");
            case EXTRA_COMBAT -> new Phrase("you", "get", "gets", " an additional combat phase after this phase");
            case EXTRA_TURN -> new Phrase(null, "take", "", " an extra turn after this one");
            case FOG -> new Phrase(null, "prevent", "", " all combat damage that would be dealt this turn");
            case SACRIFICE_THIS -> new Phrase(null, "sacrifice", "", " CARDNAME");
            case WIN -> new Phrase("you", "win", "wins", " the game");
            case LOSE -> new Phrase(t, "lose", "loses", " the game");
        };
    }

    static String keywordText(final List<String> keywords) {
        return Lang.joinHomogenous(keywords.stream().filter(KeywordChoice::isKnown).map(k -> KeywordChoice.textOf(k).toLowerCase(Locale.ROOT)).collect(Collectors.toList()));
    }

    void check(final List<String> problems, final Trigger trigger, final boolean somethingChosen, final String where) {
        if (effect.targets != null) {
            if (target.usesFilter()) {
                CardDesign.checkFilter(filter, problems, where);
            }
            if (target == Target.THAT_CARD && (trigger == null || trigger.cardRef == null)) {
                problems.add(where + ": no card sets this ability off, so \"" + target + "\" means nothing here.");
            }
            if (target == Target.THAT_PLAYER && (trigger == null || trigger.playerRef == null)) {
                problems.add(where + ": no player sets this ability off, so \"" + target + "\" means nothing here.");
            }
            if (target == Target.SAME && !somethingChosen) {
                problems.add(where + ": \"" + target + "\" needs an earlier step that targets something.");
            }
        }
        if (effect.uses(Effect.Field.CARD)) {
            CardDesign.checkFilter(card, problems, where);
        }
        if (effect.uses(Effect.Field.AMOUNT)) {
            amount.check(problems, trigger, where);
            if (amount.isNumber() && amount.number < 1) {
                problems.add(where + ": the number must be at least 1.");
            }
        }
        if (effect == Effect.BOOST) {
            power.check(problems, trigger, where);
            toughness.check(problems, trigger, where);
            KeywordChoice.check(keywords, problems, where);
            if (!hasStats() && keywords.isEmpty()) {
                problems.add(where + ": give it a bonus, an ability, or both.");
            }
        }
        if (effect == Effect.TOKEN) {
            token.check(problems, where);
        }
    }
}
