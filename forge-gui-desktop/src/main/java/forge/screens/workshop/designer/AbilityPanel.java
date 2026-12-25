package forge.screens.workshop.designer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.JPanel;

import forge.gui.card.creator.AbilityDesign;
import forge.gui.card.creator.AbilityDesign.Always;
import forge.gui.card.creator.AbilityDesign.Choose;
import forge.gui.card.creator.AbilityDesign.Cover;
import forge.gui.card.creator.AbilityDesign.Kind;
import forge.gui.card.creator.Amount;
import forge.gui.card.creator.CardDesign;
import forge.gui.card.creator.Condition;
import forge.gui.card.creator.CounterKind;
import forge.gui.card.creator.Effect;
import forge.gui.card.creator.EffectStep;
import forge.gui.card.creator.KeywordChoice;
import forge.gui.card.creator.Target;
import forge.gui.card.creator.TokenSpec;
import forge.gui.card.creator.Trigger;
import forge.localinstance.skin.FSkinProp;
import forge.toolbox.FComboBox;
import forge.toolbox.FSkin;
import forge.toolbox.FSkin.SkinnedPanel;
import forge.toolbox.FTextArea;

/** One ability on the card creator's form, read like a sentence: when, if, do. */
final class AbilityPanel {
    private static final String TYPES_HELP = "Plain words: creature, goblin, artifact or enchantment, nonland permanent, "
        + "creature with flying, creature with power 4 or greater";
    private static final String KEYWORDS_HELP = "Abilities by name, with commas between them: flying, haste, ward 2, protection from red";

    /** A mana color, or any color. */
    private record ManaColor(String code, String label) {
        @Override
        public String toString() {
            return label;
        }
    }
    private static final List<ManaColor> COLORS = List.of(new ManaColor("Any", "any one color"), new ManaColor("W", "white"),
        new ManaColor("U", "blue"), new ManaColor("B", "black"), new ManaColor("R", "red"), new ManaColor("G", "green"),
        new ManaColor("C", "colorless"));

    private final AbilityDesign ability;
    private final CardDesign card;
    /** Something was typed: update the preview, but leave the form alone. */
    private final Runnable changed;
    /** A choice was made that shows or hides other boxes. */
    private final Runnable rebuild;
    private final FTextArea reads = new FTextArea();

    AbilityPanel(final CardDesign card, final AbilityDesign ability, final Runnable changed, final Runnable rebuild) {
        this.card = card;
        this.ability = ability;
        this.changed = () -> {
            updateText();
            changed.run();
        };
        this.rebuild = rebuild;
    }

    SkinnedPanel build(final int number, final Runnable moveUp, final Runnable remove) {
        final SkinnedPanel box = FormParts.box();

        final JPanel title = FormParts.row();
        title.add(FormParts.heading(number + ". " + ability.kind), "pushx, growx");
        if (moveUp != null) {
            title.add(FormParts.button("Move up", "Put this ability before the one above it", moveUp), "w 75!, h 22!");
        }
        title.add(FormParts.iconButton(FSkinProp.ICO_DELETE, "Remove this ability", remove), "w 24!, h 22!");
        box.add(title);

        switch (ability.kind) {
            case TRIGGERED -> box.add(when(), "growx");
            case ACTIVATED -> box.add(cost(), "growx");
            case ALWAYS -> box.add(always(), "growx");
            default -> { }
        }
        if (ability.kind != Kind.ALWAYS || ability.always != Always.SIZE && ability.always != Always.ENTERS_WITH_COUNTERS) {
            box.add(condition(), "growx");
        }
        if (ability.kind != Kind.ALWAYS) {
            for (int i = 0; i < ability.steps.size(); i++) {
                box.add(step(i), "growx");
            }
            final JPanel more = FormParts.flow();
            more.add(FormParts.sized(FormParts.button("+ Then also…", "Add another thing for this ability to do", () -> {
                final EffectStep s = new EffectStep(Effect.DRAW, Target.YOU);
                s.fitToEffect();
                ability.steps.add(s);
                rebuild.run();
            }), 110));
            if (ability.steps.size() > 1) {
                more.add(FormParts.sized(FormParts.combo(Arrays.asList(Choose.values()), ability.choose, v -> {
                    ability.choose = v;
                    changed.run();
                }), 210));
            }
            box.add(more, "growx");
        }

        reads.setFocusable(false);
        reads.setFont(FSkin.getItalicFont(13));
        updateText();
        box.add(reads, "growx, w 50:100:, gaptop 4");
        return box;
    }

    void updateText() {
        final String name = card.cleanName().isEmpty() ? "This card" : card.cleanName();
        String s;
        try {
            s = card.attachedText(ability.toText(name));
        } catch (final RuntimeException e) {
            s = "";
        }
        reads.setText(s);
    }

    private <T> FComboBox<T> pick(final List<T> items, final T value, final int width, final Consumer<T> set) {
        final FComboBox<T> c = FormParts.combo(items, value, v -> {
            set.accept(v);
            rebuild.run();
        });
        // the form is laid out again after every pick, so the box only has to fit what it shows now
        final int text = c.getFontMetrics(c.getFont()).stringWidth(String.valueOf(value));
        FormParts.width(c, Math.max(Math.min(width, 90), text + 34));
        return c;
    }

    private void types(final JPanel to, final String value, final Consumer<String> set) {
        to.add(FormParts.sized(FormParts.field(value, "card", TYPES_HELP, s -> {
            set.accept(s);
            changed.run();
        }), 170));
    }

    private void keywords(final JPanel to, final List<String> keywords) {
        to.add(FormParts.sized(FormParts.field(KeywordChoice.listToText(keywords), "flying, haste", KEYWORDS_HELP, s -> {
            keywords.clear();
            keywords.addAll(KeywordChoice.listFromText(s));
            changed.run();
        }), 200));
    }

    /** A number box, or a box for what to count, depending on the kind of number. */
    private void amount(final JPanel to, final Amount a, final boolean mayUseX) {
        if (a.isNumber()) {
            to.add(FormParts.sized(FormParts.number(a.number, "How many or how much", n -> {
                a.number = n;
                changed.run();
            }), 45));
        }
        final Trigger trigger = ability.kind == Kind.TRIGGERED ? ability.trigger : null;
        final List<Amount.Kind> kinds = new ArrayList<>();
        for (final Amount.Kind k : Amount.Kind.values()) {
            final boolean fits = switch (k) {
                case X_PAID -> mayUseX;
                case THAT_MUCH -> trigger != null && trigger.amountRef != null;
                case THAT_POWER -> trigger != null && trigger.cardRef != null;
                default -> true;
            };
            if (fits || k == a.kind) {
                kinds.add(k);
            }
        }
        to.add(pick(kinds, a.kind, a.isNumber() ? 120 : 250, k -> a.kind = k));
        if (a.kind.usesFilter) {
            types(to, a.filter, s -> a.filter = s);
        }
    }

    private JPanel when() {
        final JPanel row = FormParts.flow();
        final Trigger t = ability.trigger;
        row.add(FormParts.text(t.shape == Trigger.Shape.TURN ? "When" : "Whenever"));
        if (t.shape == Trigger.Shape.SUBJECT) {
            row.add(pick(Arrays.asList(Trigger.Who.values()), ability.who, 200, v -> ability.who = v));
            if (ability.who != Trigger.Who.THIS && ability.who != Trigger.Who.ATTACHED) {
                types(row, ability.filter, s -> ability.filter = s);
            }
        }
        row.add(pick(Arrays.asList(Trigger.values()), t, 260, v -> ability.trigger = v));
        if (t.shape == Trigger.Shape.PLAYER || t.shape == Trigger.Shape.PLAYER_CARD) {
            row.add(FormParts.text("— who?"));
            row.add(pick(Arrays.asList(Trigger.Player.values()), ability.player, 110, v -> ability.player = v));
        } else if (t.shape == Trigger.Shape.TURN) {
            row.add(FormParts.text("— whose turn?"));
            row.add(pick(Arrays.asList(Trigger.Player.values()), ability.player, 110, v -> ability.player = v));
        }
        if (t.shape == Trigger.Shape.PLAYER_CARD) {
            row.add(FormParts.text("what kind?"));
            types(row, ability.filter, s -> ability.filter = s);
        }
        row.add(FormParts.check("You may", ability.optional, "Asks you first each time", v -> {
            ability.optional = v;
            changed.run();
        }));
        row.add(FormParts.check("Once each turn", ability.oncePerTurn, null, v -> {
            ability.oncePerTurn = v;
            changed.run();
        }));
        return row;
    }

    private JPanel cost() {
        final JPanel row = FormParts.flow();
        row.add(FormParts.text("Cost"));
        if (card.types.contains("Planeswalker")) {
            row.add(FormParts.check("Loyalty", ability.usesLoyalty, "A planeswalker ability", v -> {
                ability.usesLoyalty = v;
                rebuild.run();
            }));
            if (ability.usesLoyalty) {
                row.add(FormParts.sized(FormParts.number(ability.loyalty, "Loyalty added, or taken away with a minus", n -> {
                    ability.loyalty = n;
                    changed.run();
                }), 45));
                return row;
            }
        } else {
            ability.usesLoyalty = false;
        }
        row.add(FormParts.sized(FormParts.field(ability.mana, "2 R", "Mana, such as 2 R or X G. Leave it empty for none.", s -> {
            ability.mana = s;
            changed.run();
        }), 70));
        row.add(FormParts.check("Tap", ability.tap, "Tap this card", v -> {
            ability.tap = v;
            changed.run();
        }));
        row.add(FormParts.check("Sacrifice it", ability.sacrificeThis, "Sacrifice this card", v -> {
            ability.sacrificeThis = v;
            changed.run();
        }));
        row.add(FormParts.text("Sacrifice another"));
        row.add(FormParts.sized(FormParts.field(ability.sacrificeOther, "none", TYPES_HELP, s -> {
            ability.sacrificeOther = s;
            changed.run();
        }), 110));
        row.add(FormParts.text("Pay life"));
        row.add(FormParts.sized(FormParts.number(ability.payLife, null, n -> {
            ability.payLife = Math.max(0, n);
            changed.run();
        }), 40));
        row.add(FormParts.text("Discard"));
        row.add(FormParts.sized(FormParts.number(ability.discard, "Cards to discard", n -> {
            ability.discard = Math.max(0, n);
            changed.run();
        }), 40));
        row.add(FormParts.check("Only as a sorcery", ability.sorcerySpeed, null, v -> {
            ability.sorcerySpeed = v;
            changed.run();
        }));
        row.add(FormParts.check("Once each turn", ability.oncePerTurn, null, v -> {
            ability.oncePerTurn = v;
            changed.run();
        }));
        return row;
    }

    private JPanel condition() {
        final JPanel row = FormParts.flow();
        final Condition c = ability.condition;
        row.add(FormParts.text(ability.kind == Kind.ALWAYS ? "As long as" : "Only if"));
        row.add(pick(Arrays.asList(Condition.Kind.values()), c.kind, 260, v -> c.kind = v));
        if (c.kind.usesNumber) {
            row.add(FormParts.text("#"));
            row.add(FormParts.sized(FormParts.number(c.number, null, n -> {
                c.number = n;
                changed.run();
            }), 45));
        }
        if (c.kind.usesFilter) {
            types(row, c.filter, s -> c.filter = s);
        }
        return row;
    }

    private JPanel always() {
        final JPanel row = FormParts.flow();
        final Always w = ability.always;
        row.add(pick(Arrays.asList(Always.values()), w, 270, v -> ability.always = v));
        switch (w) {
            case BUFF, CANT_ATTACK, CANT_BLOCK, CANT_BE_BLOCKED, MUST_ATTACK -> {
                row.add(pick(Arrays.asList(Cover.values()), ability.cover, 220, v -> ability.cover = v));
                if (ability.cover.usesFilter()) {
                    types(row, ability.filter, s -> ability.filter = s);
                }
                if (w == Always.BUFF) {
                    row.add(FormParts.text("Power +"));
                    amount(row, ability.power, false);
                    row.add(FormParts.text("Toughness +"));
                    amount(row, ability.toughness, false);
                    row.add(FormParts.text("and gains"));
                    keywords(row, ability.keywords);
                }
            }
            case SIZE -> amount(row, ability.amount, false);
            case CHEAPER, DEARER -> {
                row.add(FormParts.text("by"));
                amount(row, ability.amount, false);
                row.add(FormParts.text("for"));
                types(row, ability.filter, s -> ability.filter = s);
                row.add(FormParts.text("spells cast by"));
                row.add(pick(Arrays.asList(Trigger.Player.values()), ability.player, 110, v -> ability.player = v));
            }
            case THIS_CHEAPER -> {
                row.add(FormParts.text("by"));
                amount(row, ability.amount, false);
            }
            case ENTERS_WITH_COUNTERS -> amount(row, ability.amount, true);
            default -> { }
        }
        return row;
    }

    private JPanel step(final int index) {
        final EffectStep s = ability.steps.get(index);
        final JPanel row = FormParts.flow();
        row.add(FormParts.text(index == 0 ? "Do this" : "Then"));

        final FComboBox<Effect> effects = pick(Arrays.asList(Effect.values()), s.effect, 260, v -> {
            s.effect = v;
            s.fitToEffect();
        });
        FormParts.groupHeadings(effects, e -> switch (e) {
            case DAMAGE -> "Against someone";
            case BOOST -> "For your side";
            case DRAW -> "Cards and mana";
            case PROLIFERATE -> "Everything else";
            default -> null;
        });
        row.add(effects);

        if (s.effect.uses(Effect.Field.AMOUNT)) {
            amount(row, s.amount, true);
        }
        if (s.effect.uses(Effect.Field.COUNTER)) {
            final CounterKind current = Arrays.stream(CounterKind.values()).filter(k -> k.name().equals(s.counter)).findFirst().orElse(CounterKind.P1P1);
            row.add(pick(Arrays.asList(CounterKind.values()), current, 110, v -> s.counter = v.name()));
        }
        if (s.effect.uses(Effect.Field.COLOR)) {
            final ManaColor current = COLORS.stream().filter(c -> c.code().equals(s.color)).findFirst().orElse(COLORS.get(0));
            row.add(pick(COLORS, current, 120, v -> s.color = v.code()));
        }
        if (s.effect.uses(Effect.Field.TOKEN)) {
            token(row, s.token);
        }
        if (s.effect.uses(Effect.Field.CARD)) {
            row.add(FormParts.text(s.effect == Effect.COUNTER_SPELL ? "what kind?" : s.effect == Effect.SACRIFICE ? "of what?" : "for a"));
            types(row, s.card, v -> s.card = v);
        }
        if (s.effect.uses(Effect.Field.SEARCHTO) || s.effect.uses(Effect.Field.RETURNTO)) {
            row.add(pick(Arrays.asList(EffectStep.SearchTo.values()), s.to, 190, v -> s.to = v));
        }
        if (s.effect.uses(Effect.Field.STATS)) {
            row.add(FormParts.text("Power +"));
            amount(row, s.power, true);
            row.add(FormParts.text("Toughness +"));
            amount(row, s.toughness, true);
        }
        if (s.effect.uses(Effect.Field.KEYWORDS)) {
            row.add(FormParts.text("and gains"));
            keywords(row, s.keywords);
        }
        if (s.effect.targets != null) {
            target(row, s);
        }
        if (s.effect.uses(Effect.Field.DURATION)) {
            row.add(FormParts.check("For good", s.forever, "Off: only until end of turn", v -> {
                s.forever = v;
                changed.run();
            }));
        }
        if (s.effect.uses(Effect.Field.RANDOM)) {
            row.add(FormParts.check("At random", s.random, null, v -> {
                s.random = v;
                changed.run();
            }));
        }
        if (ability.steps.size() > 1) {
            row.add(FormParts.sized(FormParts.iconButton(FSkinProp.ICO_DELETE, "Remove this step", () -> {
                ability.steps.remove(index);
                rebuild.run();
            }), 24));
        }
        return row;
    }

    private void target(final JPanel row, final EffectStep s) {
        final Trigger trigger = ability.kind == Kind.TRIGGERED ? ability.trigger : null;
        final List<Target> targets = new ArrayList<>();
        for (final Target t : s.effect.targets) {
            final boolean fits = switch (t) {
                case THAT_CARD -> trigger != null && trigger.cardRef != null;
                case THAT_PLAYER -> trigger != null && trigger.playerRef != null;
                case SAME -> ability.steps.indexOf(s) > 0;
                case ATTACHED -> card.subtypes.toLowerCase(java.util.Locale.ROOT).matches(".*(equipment|aura).*");
                default -> true;
            };
            if (fits || t == s.target) {
                targets.add(t);
            }
        }
        final String lead = switch (s.effect) {
            case DAMAGE, BOOST, UNBLOCKABLE -> "to";
            case COUNTERS -> "on";
            case STEAL, COPY -> "of";
            case DESTROY, EXILE, EXILE_UNTIL, BOUNCE, TAP, UNTAP, FLICKER, FIGHT -> "—";
            default -> "— who?";
        };
        row.add(FormParts.text(lead));
        row.add(pick(targets, s.target, 200, v -> s.target = v));
        if (s.target.usesFilter()) {
            types(row, s.filter, v -> s.filter = v);
            row.add(FormParts.sized(FormParts.combo(Arrays.asList(Target.Side.values()), s.side, v -> {
                s.side = v;
                changed.run();
            }), 210));
        }
        if (s.target.isChosen()) {
            row.add(FormParts.check("Up to one", s.upTo, "Lets you pick nothing", v -> {
                s.upTo = v;
                changed.run();
            }));
        }
    }

    private void token(final JPanel row, final TokenSpec t) {
        row.add(pick(Arrays.asList(TokenSpec.Preset.values()), t.preset, 130, v -> t.preset = v));
        if (t.preset != TokenSpec.Preset.CREATURE) {
            return;
        }
        stat(row, t.power, v -> t.power = v);
        row.add(FormParts.text("/"));
        stat(row, t.toughness, v -> t.toughness = v);
        for (final String[] c : new String[][] {{"W", "white"}, {"U", "blue"}, {"B", "black"}, {"R", "red"}, {"G", "green"}}) {
            row.add(FormParts.check(c[1], t.colors.contains(c[0]), "No color ticked makes it colorless", v -> {
                final StringBuilder sb = new StringBuilder();
                for (final char x : "WUBRG".toCharArray()) {
                    if (String.valueOf(x).equals(c[0]) ? v : t.colors.indexOf(x) >= 0) {
                        sb.append(x);
                    }
                }
                t.colors = sb.toString();
                changed.run();
            }));
        }
        row.add(FormParts.sized(FormParts.field(t.type, "Goblin", "The creature type. New ones you make up are fine.", v -> {
            t.type = v;
            changed.run();
        }), 120));
        row.add(FormParts.check("artifact", t.artifact, null, v -> {
            t.artifact = v;
            changed.run();
        }));
        row.add(FormParts.text("with"));
        keywords(row, t.keywords);
    }

    private void stat(final JPanel row, final String value, final Consumer<String> set) {
        row.add(FormParts.sized(FormParts.field(value, "1", null, v -> {
            set.accept(v);
            changed.run();
        }), 40));
    }
}
