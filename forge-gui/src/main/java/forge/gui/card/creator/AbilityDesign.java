package forge.gui.card.creator;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One ability as filled in on the form. It writes both its script lines and its rules text. */
public final class AbilityDesign {
    public enum Kind {
        TRIGGERED("When something happens"), ACTIVATED("Pay a cost to use it"), SPELL("When this spell resolves"),
        ALWAYS("Always on");

        private final String label;

        Kind(final String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** What an "always on" ability does. */
    public enum Always {
        BUFF("Give +X/+X or abilities to", true),
        SIZE("This card's power and toughness are each", false),
        CHEAPER("Spells cost less", false),
        DEARER("Spells cost more", false),
        THIS_CHEAPER("This card costs less", false),
        CANT_ATTACK("Can't attack", true),
        CANT_BLOCK("Can't block", true),
        CANT_BE_BLOCKED("Can't be blocked", true),
        MUST_ATTACK("Must attack each combat", true),
        ENTERS_TAPPED("This card enters tapped", false),
        ENTERS_WITH_COUNTERS("This card enters with counters", false),
        EXTRA_LAND("You may play an extra land each turn", false),
        NO_MAX_HAND("You have no maximum hand size", false);

        private final String label;
        public final boolean picksCards;

        Always(final String label, final boolean picksCards) {
            this.label = label;
            this.picksCards = picksCards;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** The cards an "always on" ability covers. */
    public enum Cover {
        THIS("this card"), YOURS("… you control"), OTHER_YOURS("other … you control"), OPPONENTS("… your opponents control"),
        ALL("all …"), ATTACHED("the creature this is attached to");

        private final String label;

        Cover(final String label) {
            this.label = label;
        }

        public boolean usesFilter() {
            return this != THIS && this != ATTACHED;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Choose {
        ALL("Do all of these, in order"), ONE("Choose one of these"), TWO("Choose two of these");

        private final String label;

        Choose(final String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public Kind kind = Kind.TRIGGERED;
    public Condition condition = new Condition();
    public List<EffectStep> steps = new ArrayList<>();
    public Choose choose = Choose.ALL;

    // triggered
    public Trigger trigger = Trigger.ENTERS;
    public Trigger.Who who = Trigger.Who.THIS;
    public Trigger.Player player = Trigger.Player.YOU;
    public String filter = "creature";
    public boolean optional;
    public boolean oncePerTurn;

    // activated
    public String mana = "";
    public boolean tap;
    public boolean sacrificeThis;
    public String sacrificeOther = "";
    public int payLife;
    public int discard;
    public boolean sorcerySpeed;
    /** A planeswalker ability: loyalty up or down, and no other cost. */
    public boolean usesLoyalty;
    public int loyalty = 1;

    // always on
    public Always always = Always.BUFF;
    public Cover cover = Cover.THIS;
    public Amount power = new Amount(1);
    public Amount toughness = new Amount(1);
    public Amount amount = new Amount(1);
    public List<String> keywords = new ArrayList<>();

    public AbilityDesign() { }

    public AbilityDesign(final Kind kind) {
        this.kind = kind;
        if (kind != Kind.ALWAYS) {
            steps.add(new EffectStep());
        }
    }

    /** Script lines and rules text, built together so they can't disagree. */
    record Written(List<String> lines, String text, boolean usesX, boolean setsSize) { }

    Written write(final int index, final Map<String, String> tokens) {
        final EffectStep.Writer w = new EffectStep.Writer(index, kind == Kind.TRIGGERED ? trigger : null, tokens);
        final List<String> lines = new ArrayList<>();
        final String text = kind == Kind.ALWAYS ? writeAlways(w, lines) : writeSteps(w, lines);
        lines.addAll(w.svars);
        return new Written(lines, text, w.usesX, kind == Kind.ALWAYS && always == Always.SIZE);
    }

    private String writeSteps(final EffectStep.Writer w, final List<String> lines) {
        final String id = "A" + w.ability;
        final List<String> helpers = new ArrayList<>();
        final String stepCondition = kind == Kind.SPELL ? condition.toScript(w, kind) : "";
        String first;
        final String body;

        if (choose != Choose.ALL && steps.size() > 1) {
            final List<String> modes = new ArrayList<>();
            final StringBuilder sb = new StringBuilder(choose == Choose.ONE ? "choose one —" : "choose two —");
            for (int i = 0; i < steps.size(); i++) {
                final String name = id + "M" + (i + 1);
                final String text = sentence(steps.get(i).toPhrase(w).plain() + w.takeWhere());
                chain(steps.get(i).toScript(w, name), name, " | SpellDescription$ " + text, stepCondition, helpers);
                modes.add(name);
                sb.append("\\n• ").append(text);
            }
            first = "Charm | Choices$ " + String.join(",", modes) + (choose == Choose.TWO ? " | CharmNum$ 2" : "");
            body = sb.toString();
        } else {
            final List<String> scripts = new ArrayList<>();
            final StringBuilder sb = new StringBuilder();
            for (int i = 0; i < steps.size(); i++) {
                scripts.addAll(steps.get(i).toScript(w, id + "S" + (i + 1)));
                final EffectStep.Phrase phrase = steps.get(i).toPhrase(w);
                if (i == 0) {
                    sb.append(optional && kind == Kind.TRIGGERED ? phrase.optional() : phrase.plain());
                } else {
                    sb.append(i == 1 && optional && kind == Kind.TRIGGERED ? "If you do, " + phrase.plain() : capital(phrase.plain()));
                }
                sb.append(w.takeWhere()).append(i < steps.size() - 1 ? ". " : ".");
            }
            body = sb.toString();
            final List<String> named = new ArrayList<>();
            chain(scripts, id + "Do", "", stepCondition, named);
            // the first one is written on the A: or T: line itself, or is what the trigger runs
            first = named.get(0).substring(named.get(0).indexOf("DB$ ") + 4);
            helpers.addAll(named.subList(1, named.size()));
        }

        final boolean modal = choose != Choose.ALL && steps.size() > 1;
        final String result = switch (kind) {
            case TRIGGERED -> {
                final String when = trigger.toText(who, player, filter) + ", "
                    + (condition.isNone() ? "" : "if " + condition.toText() + ", ");
                final String limit = oncePerTurn ? " This ability triggers only once each turn." : "";
                lines.add("T:" + trigger.toScript(who, player, filter) + condition.toScript(w, kind)
                    + (optional ? " | OptionalDecider$ You" : "") + (oncePerTurn ? " | ActivationLimit$ 1" : "")
                    + " | Execute$ " + id + "Do | TriggerDescription$ " + when + (modal ? "ABILITY" : body) + limit);
                lines.add("SVar:" + id + "Do:DB$ " + first);
                yield when + body + limit;
            }
            case ACTIVATED -> {
                String after = "";
                if (!condition.isNone()) {
                    after += " Activate only if " + condition.toText() + ".";
                }
                if (sorcerySpeed && !usesLoyalty) {
                    after += " Activate only as a sorcery.";
                }
                if (oncePerTurn && !usesLoyalty) {
                    after += " Activate only once each turn.";
                }
                lines.add("A:AB$ " + insertCost(first) + condition.toScript(w, kind)
                    + (sorcerySpeed && !usesLoyalty ? " | SorcerySpeed$ True" : "")
                    + (oncePerTurn && !usesLoyalty ? " | ActivationLimit$ 1" : "")
                    + (modal ? "" : " | SpellDescription$ " + capital(body) + after));
                yield costText() + ": " + capital(body) + after;
            }
            default -> {
                final String text = condition.isNone() ? capital(body) : "If " + condition.toText() + ", " + body;
                lines.add("A:SP$ " + first + (modal ? "" : " | SpellDescription$ " + text));
                yield text;
            }
        };
        lines.addAll(helpers);
        return result;
    }

    /** Writes each script as a named line that leads to the next one. */
    private static void chain(final List<String> scripts, final String name, final String firstExtra, final String everyExtra,
                              final List<String> out) {
        for (int i = 0; i < scripts.size(); i++) {
            final String next = i < scripts.size() - 1 ? " | SubAbility$ " + name + (i + 2) : "";
            out.add("SVar:" + name + (i == 0 ? "" : i + 1) + ":DB$ " + scripts.get(i) + everyExtra + next + (i == 0 ? firstExtra : ""));
        }
    }

    private String insertCost(final String script) {
        final int bar = script.indexOf(" | ");
        final String api = bar < 0 ? script : script.substring(0, bar);
        final String rest = bar < 0 ? "" : script.substring(bar);
        return api + " | Cost$ " + costScript() + (usesLoyalty ? " | Planeswalker$ True" : "") + rest;
    }

    private String costScript() {
        if (usesLoyalty) {
            return (loyalty < 0 ? "SubCounter<" : "AddCounter<") + Math.abs(loyalty) + "/LOYALTY>";
        }
        final List<String> out = new ArrayList<>();
        final String m = ManaText.toScript(mana);
        if (m != null && !m.isEmpty()) {
            out.add(m);
        }
        if (tap) {
            out.add("T");
        }
        if (sacrificeThis) {
            out.add("Sac<1/CARDNAME>");
        }
        if (!sacrificeOther.isBlank()) {
            final CardFilter f = CardFilter.parse(sacrificeOther);
            out.add("Sac<1/" + f.toValid(true, "Other").replace(',', ';') + "/another " + f.singularText() + ">");
        }
        if (payLife > 0) {
            out.add("PayLife<" + payLife + ">");
        }
        if (discard > 0) {
            out.add("Discard<" + discard + "/Card>");
        }
        return out.isEmpty() ? "0" : String.join(" ", out);
    }

    private String costText() {
        if (usesLoyalty) {
            return "[" + (loyalty > 0 ? "+" : "") + loyalty + "]";
        }
        final List<String> out = new ArrayList<>();
        final String m = ManaText.toScript(mana);
        if (m != null && !m.isEmpty()) {
            out.add(ManaText.toSymbols(m));
        }
        if (tap) {
            out.add("{T}");
        }
        if (sacrificeThis) {
            out.add("Sacrifice CARDNAME");
        }
        if (!sacrificeOther.isBlank()) {
            out.add("Sacrifice another " + CardFilter.parse(sacrificeOther).singularText());
        }
        if (payLife > 0) {
            out.add("Pay " + payLife + " life");
        }
        if (discard > 0) {
            out.add(discard == 1 ? "Discard a card" : "Discard " + forge.util.Lang.getNumeral(discard) + " cards");
        }
        return out.isEmpty() ? "{0}" : String.join(", ", out);
    }

    private String coverValid() {
        final CardFilter f = CardFilter.parse(filter);
        return switch (cover) {
            case THIS -> "Card.Self";
            case YOURS -> f.toValid(true, "YouCtrl");
            case OTHER_YOURS -> f.toValid(true, "Other", "YouCtrl");
            case OPPONENTS -> f.toValid(true, "OppCtrl");
            case ALL -> f.toValid(true);
            case ATTACHED -> "Creature.AttachedBy";
        };
    }

    private String coverText() {
        final CardFilter f = CardFilter.parse(filter);
        return switch (cover) {
            case THIS -> "CARDNAME";
            case YOURS -> f.pluralText() + " you control";
            case OTHER_YOURS -> "other " + f.pluralText() + " you control";
            case OPPONENTS -> f.pluralText() + " your opponents control";
            case ALL -> f.pluralText();
            case ATTACHED -> "the attached creature";
        };
    }

    private String writeAlways(final EffectStep.Writer w, final List<String> lines) {
        final String check = condition.toScript(w, kind);
        final String asLong = condition.isNone() ? "" : " as long as " + condition.toText();
        final boolean one = !cover.usesFilter();
        final CardFilter spells = CardFilter.parse(filter);
        final String spellText = "card".equals(spells.singularText()) || "spell".equals(spells.singularText()) ? "spells"
            : spells.singularText() + " spells";
        String text;
        switch (always) {
            case BUFF -> {
                final boolean stats = !(power.isNumber() && power.number == 0 && toughness.isNumber() && toughness.number == 0);
                String script = "S:Mode$ Continuous | Affected$ " + coverValid();
                text = coverText();
                if (stats) {
                    script += " | AddPower$ " + w.value(power) + " | AddToughness$ " + w.value(toughness);
                    text += (one ? " gets " : " get ") + EffectStep.signedText(w, power) + "/" + EffectStep.signedText(w, toughness);
                }
                if (!keywords.isEmpty()) {
                    script += " | AddKeyword$ " + KeywordChoice.join(keywords);
                    text += (stats ? " and" : "") + (one ? " has " : " have ") + EffectStep.keywordText(keywords);
                }
                text = sentence(text + asLong + w.takeWhere());
                lines.add(script + check + " | Description$ " + text);
            }
            case SIZE -> {
                final String value = w.value(amount);
                final String is = amount.whereText();
                text = "CARDNAME's power and toughness are each equal to " + (is == null ? value : is) + ".";
                lines.add("S:Mode$ Continuous | CharacteristicDefining$ True | SetPower$ " + value + " | SetToughness$ " + value
                    + " | Description$ " + text);
            }
            case CHEAPER, DEARER -> {
                final boolean less = always == Always.CHEAPER;
                final String whose = switch (player) {
                    case YOU -> " you cast";
                    case OPPONENT -> " your opponents cast";
                    case ANYONE -> "";
                };
                text = sentence(spellText + whose + " cost {" + w.number(amount) + "} " + (less ? "less" : "more") + " to cast"
                    + asLong + w.takeWhere());
                lines.add("S:Mode$ " + (less ? "ReduceCost" : "RaiseCost") + " | ValidCard$ " + spells.toValid(false)
                    + " | Type$ Spell | Activator$ " + player.valid + " | Amount$ " + w.value(amount) + check + " | Description$ " + text);
            }
            case THIS_CHEAPER -> {
                text = sentence("this spell costs {" + w.number(amount) + "} less to cast"
                    + (condition.isNone() ? "" : " if " + condition.toText()) + w.takeWhere());
                lines.add("S:Mode$ ReduceCost | ValidCard$ Card.Self | Type$ Spell | Amount$ " + w.value(amount) + " | EffectZone$ All"
                    + check + " | Description$ " + text);
            }
            case CANT_ATTACK, CANT_BLOCK, CANT_BE_BLOCKED, MUST_ATTACK -> {
                final String[] parts = switch (always) {
                    case CANT_ATTACK -> new String[] {"CantAttack | ValidCard$ ", " can't attack"};
                    case CANT_BLOCK -> new String[] {"CantBlock | ValidCard$ ", " can't block"};
                    case CANT_BE_BLOCKED -> new String[] {"CantBlockBy | ValidAttacker$ ", " can't be blocked"};
                    default -> new String[] {"MustAttack | ValidCreature$ ", one ? " attacks each combat if able" : " attack each combat if able"};
                };
                text = sentence(coverText() + parts[1] + asLong);
                lines.add("S:Mode$ " + parts[0] + coverValid() + check + " | Description$ " + text);
            }
            case ENTERS_TAPPED -> {
                text = condition.isNone() ? "CARDNAME enters tapped." : "CARDNAME enters tapped if " + condition.toText() + ".";
                lines.add("R:Event$ Moved | ValidCard$ Card.Self | Destination$ Battlefield | ReplaceWith$ A" + w.ability
                    + "Tap | ReplacementResult$ Updated" + check + " | Description$ " + text);
                lines.add("SVar:A" + w.ability + "Tap:DB$ Tap | Defined$ Self | ETB$ True");
            }
            case ENTERS_WITH_COUNTERS -> {
                text = "CARDNAME enters with " + w.count(amount, "+1/+1 counter", "+1/+1 counters") + " on it" + w.takeWhere() + ".";
                lines.add("K:etbCounter:P1P1:" + w.value(amount) + ":no Condition:" + text);
            }
            case EXTRA_LAND -> {
                text = sentence("you may play an additional land on each of your turns" + asLong);
                lines.add("S:Mode$ Continuous | Affected$ You | AdjustLandPlays$ 1" + check + " | Description$ " + text);
            }
            default -> {
                text = sentence("you have no maximum hand size" + asLong);
                lines.add("S:Mode$ Continuous | Affected$ You | SetMaxHandSize$ Unlimited" + check + " | Description$ " + text);
            }
        }
        return text;
    }

    static String capital(final String s) {
        return s.isEmpty() || s.startsWith("CARDNAME") ? s : s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1);
    }

    private static String sentence(final String s) {
        return capital(s) + (s.endsWith(".") ? "" : ".");
    }

    /** The rules text on its own, for the form to show as it is filled in. */
    public String toText(final String cardName) {
        return write(1, new java.util.TreeMap<>()).text().replace("\\n", "\n").replace("CARDNAME", cardName);
    }

    public void check(final List<String> problems, final int number) {
        final String where = "Ability " + number;
        condition.check(problems, where);
        if (kind == Kind.ALWAYS) {
            if ((always.picksCards && cover.usesFilter()) || always == Always.CHEAPER || always == Always.DEARER) {
                CardDesign.checkFilter(filter, problems, where);
            }
            if (always == Always.BUFF) {
                power.check(problems, null, where);
                toughness.check(problems, null, where);
                KeywordChoice.check(keywords, problems, where);
                if (power.isNumber() && power.number == 0 && toughness.isNumber() && toughness.number == 0 && keywords.isEmpty()) {
                    problems.add(where + ": give a bonus, an ability, or both.");
                }
            } else if (!always.picksCards) {
                amount.check(problems, null, where);
            }
            return;
        }
        if (kind == Kind.TRIGGERED && ((trigger.shape == Trigger.Shape.SUBJECT && who != Trigger.Who.THIS && who != Trigger.Who.ATTACHED)
                || trigger.shape == Trigger.Shape.PLAYER_CARD)) {
            CardDesign.checkFilter(filter, problems, where);
        }
        if (kind == Kind.ACTIVATED && !usesLoyalty) {
            if (ManaText.toScript(mana) == null) {
                problems.add(where + ": \"" + mana + "\" isn't a mana cost. Try something like 2 R.");
            }
            if (!sacrificeOther.isBlank()) {
                CardDesign.checkFilter(sacrificeOther, problems, where + ", the cost");
            }
        }
        if (steps.isEmpty()) {
            problems.add(where + ": pick something for it to do.");
        }
        boolean chosen = false;
        for (int i = 0; i < steps.size(); i++) {
            final EffectStep s = steps.get(i);
            s.check(problems, kind == Kind.TRIGGERED ? trigger : null, chosen && choose == Choose.ALL,
                steps.size() == 1 ? where : where + ", step " + (i + 1));
            chosen |= s.effect.targets != null && s.target.isChosen();
        }
    }
}
