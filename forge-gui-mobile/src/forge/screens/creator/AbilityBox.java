package forge.screens.creator;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import com.badlogic.gdx.utils.Align;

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
import forge.gui.util.ListHeading;
import forge.screens.creator.FormParts.Box;
import forge.screens.creator.FormParts.Flow;
import forge.toolbox.FTextArea;
import forge.toolbox.FTextField;

/** One ability on the card creator's form, read like a sentence: when, if, do. */
final class AbilityBox {
    private static final String TYPES_HELP = "Use plain words, such as:\n\ncreature\ngoblin\nartifact or enchantment\nnonland permanent\n"
        + "creature with flying\ncreature with power 4 or greater";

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

    /** Everything a card can do, under headings. */
    private static final List<Object> EFFECTS = new ArrayList<>();
    static {
        Effect.Group group = null;
        for (final Effect e : Effect.values()) {
            if (e.group != group) {
                group = e.group;
                EFFECTS.add(new ListHeading(switch (group) {
                    case HURT -> "Against someone";
                    case HELP -> "For your side";
                    case CARDS -> "Cards and mana";
                    case OTHER -> "Everything else";
                }));
            }
            EFFECTS.add(e);
        }
    }

    private final AbilityDesign ability;
    private final CardDesign card;
    /** Something was typed: update the card, but leave the form alone. */
    private final Runnable changed;
    /** A choice was made that shows or hides other boxes. */
    private final Runnable rebuild;
    private final FTextArea reads = FormParts.note("");

    AbilityBox(final CardDesign card, final AbilityDesign ability, final Runnable changed, final Runnable rebuild) {
        this.card = card;
        this.ability = ability;
        this.changed = () -> {
            updateText();
            changed.run();
        };
        this.rebuild = rebuild;
    }

    Box build(final int number, final Runnable moveUp, final Runnable remove) {
        final Box box = new Box();
        box.add(FormParts.heading(number + ". " + ability.kind));

        switch (ability.kind) {
            case TRIGGERED -> box.add(when());
            case ACTIVATED -> box.add(cost());
            case ALWAYS -> box.add(always());
            default -> { }
        }
        if (ability.kind != Kind.ALWAYS || ability.always != Always.SIZE && ability.always != Always.ENTERS_WITH_COUNTERS) {
            box.add(condition());
        }
        final Flow last = new Flow();
        if (ability.kind != Kind.ALWAYS) {
            for (int i = 0; i < ability.steps.size(); i++) {
                box.add(step(i));
            }
            if (ability.steps.size() > 1) {
                pick(last, Arrays.asList(Choose.values()), ability.choose, v -> ability.choose = v);
            }
            FormParts.button(last, "+ Then also…", () -> {
                final EffectStep s = new EffectStep(Effect.DRAW, Target.YOU);
                s.fitToEffect();
                ability.steps.add(s);
                rebuild.run();
            });
        }
        updateText();
        box.add(reads);
        if (moveUp != null) {
            FormParts.button(last, "Move up", moveUp);
        }
        FormParts.button(last, "Remove ability", remove);
        box.add(last);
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

    private <T> void pick(final Flow to, final List<?> items, final T value, final Consumer<T> set) {
        FormParts.combo(to, items, value, (T v) -> {
            set.accept(v);
            rebuild.run();
        });
    }

    private FTextField field(final Flow to, final String value, final String ghost, final float width, final boolean grows, final Consumer<String> set) {
        return FormParts.field(to, value, ghost, width, grows, s -> {
            set.accept(s);
            changed.run();
        });
    }

    private void types(final Flow to, final String value, final Consumer<String> set) {
        field(to, value, "card", 130, true, set);
        FormParts.help(to, "What kind of card", TYPES_HELP);
    }

    private void keywords(final Flow to, final List<String> keywords) {
        field(to, KeywordChoice.listToText(keywords), "nothing, or flying, haste", 170, true, s -> {
            keywords.clear();
            keywords.addAll(KeywordChoice.listFromText(s));
        });
    }

    /** A number box, or a box for what to count, depending on the kind of number. */
    private void amount(final Flow to, final Amount a, final boolean mayUseX) {
        if (a.isNumber()) {
            FormParts.number(to, a.number, n -> {
                a.number = n;
                changed.run();
            });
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
        pick(to, kinds, a.kind, k -> a.kind = k);
        if (a.kind.usesFilter) {
            types(to, a.filter, s -> a.filter = s);
        }
    }

    private Flow when() {
        final Flow row = new Flow();
        final Trigger t = ability.trigger;
        FormParts.text(row, t.shape == Trigger.Shape.TURN ? "When" : "Whenever");
        if (t.shape == Trigger.Shape.SUBJECT) {
            pick(row, Arrays.asList(Trigger.Who.values()), ability.who, v -> ability.who = v);
            if (ability.who != Trigger.Who.THIS && ability.who != Trigger.Who.ATTACHED) {
                types(row, ability.filter, s -> ability.filter = s);
            }
        }
        pick(row, Arrays.asList(Trigger.values()), t, v -> ability.trigger = v);
        if (t.shape == Trigger.Shape.PLAYER || t.shape == Trigger.Shape.PLAYER_CARD) {
            FormParts.text(row, "— who?");
            pick(row, Arrays.asList(Trigger.Player.values()), ability.player, v -> ability.player = v);
        } else if (t.shape == Trigger.Shape.TURN) {
            FormParts.text(row, "— whose turn?");
            pick(row, Arrays.asList(Trigger.Player.values()), ability.player, v -> ability.player = v);
        }
        if (t.shape == Trigger.Shape.PLAYER_CARD) {
            FormParts.text(row, "what kind?");
            types(row, ability.filter, s -> ability.filter = s);
        }
        FormParts.check(row, "You may", ability.optional, v -> {
            ability.optional = v;
            changed.run();
        });
        FormParts.check(row, "Once each turn", ability.oncePerTurn, v -> {
            ability.oncePerTurn = v;
            changed.run();
        });
        return row;
    }

    private Flow cost() {
        final Flow row = new Flow();
        FormParts.text(row, "Cost");
        if (card.types.contains("Planeswalker")) {
            FormParts.check(row, "Loyalty", ability.usesLoyalty, v -> {
                ability.usesLoyalty = v;
                rebuild.run();
            });
            if (ability.usesLoyalty) {
                FormParts.number(row, ability.loyalty, n -> {
                    ability.loyalty = n;
                    changed.run();
                });
                return row;
            }
        } else {
            ability.usesLoyalty = false;
        }
        field(row, ability.mana, "mana, 2 R", 80, false, s -> ability.mana = s);
        FormParts.check(row, "Tap", ability.tap, v -> {
            ability.tap = v;
            changed.run();
        });
        FormParts.check(row, "Sacrifice it", ability.sacrificeThis, v -> {
            ability.sacrificeThis = v;
            changed.run();
        });
        FormParts.text(row, "Sacrifice another");
        field(row, ability.sacrificeOther, "nothing", 110, false, s -> ability.sacrificeOther = s);
        FormParts.text(row, "Pay life");
        FormParts.number(row, ability.payLife, n -> {
            ability.payLife = Math.max(0, n);
            changed.run();
        });
        FormParts.text(row, "Discard");
        FormParts.number(row, ability.discard, n -> {
            ability.discard = Math.max(0, n);
            changed.run();
        });
        FormParts.check(row, "Only as a sorcery", ability.sorcerySpeed, v -> {
            ability.sorcerySpeed = v;
            changed.run();
        });
        FormParts.check(row, "Once each turn", ability.oncePerTurn, v -> {
            ability.oncePerTurn = v;
            changed.run();
        });
        return row;
    }

    private Flow condition() {
        final Flow row = new Flow();
        final Condition c = ability.condition;
        FormParts.text(row, ability.kind == Kind.ALWAYS ? "As long as" : "Only if");
        pick(row, Arrays.asList(Condition.Kind.values()), c.kind, v -> c.kind = v);
        if (c.kind.usesNumber) {
            FormParts.text(row, "#");
            FormParts.number(row, c.number, n -> {
                c.number = n;
                changed.run();
            });
        }
        if (c.kind.usesFilter) {
            types(row, c.filter, s -> c.filter = s);
        }
        return row;
    }

    private Flow always() {
        final Flow row = new Flow();
        final Always w = ability.always;
        pick(row, Arrays.asList(Always.values()), w, v -> ability.always = v);
        switch (w) {
            case BUFF, CANT_ATTACK, CANT_BLOCK, CANT_BE_BLOCKED, MUST_ATTACK -> {
                pick(row, Arrays.asList(Cover.values()), ability.cover, v -> ability.cover = v);
                if (ability.cover.usesFilter()) {
                    types(row, ability.filter, s -> ability.filter = s);
                }
                if (w == Always.BUFF) {
                    FormParts.text(row, "Power +");
                    amount(row, ability.power, false);
                    FormParts.text(row, "Toughness +");
                    amount(row, ability.toughness, false);
                    FormParts.text(row, "and gains");
                    keywords(row, ability.keywords);
                }
            }
            case SIZE -> amount(row, ability.amount, false);
            case CHEAPER, DEARER -> {
                FormParts.text(row, "by");
                amount(row, ability.amount, false);
                FormParts.text(row, "for");
                types(row, ability.filter, s -> ability.filter = s);
                FormParts.text(row, "spells cast by");
                pick(row, Arrays.asList(Trigger.Player.values()), ability.player, v -> ability.player = v);
            }
            case THIS_CHEAPER -> {
                FormParts.text(row, "by");
                amount(row, ability.amount, false);
            }
            case ENTERS_WITH_COUNTERS -> amount(row, ability.amount, true);
            default -> { }
        }
        return row;
    }

    private Flow step(final int index) {
        final EffectStep s = ability.steps.get(index);
        final Flow row = new Flow();
        FormParts.text(row, index == 0 ? "Do this" : "Then");

        pick(row, EFFECTS, s.effect, v -> {
            s.effect = v;
            s.fitToEffect();
        });

        if (s.effect.uses(Effect.Field.AMOUNT)) {
            amount(row, s.amount, true);
        }
        if (s.effect.uses(Effect.Field.COUNTER)) {
            final CounterKind current = Arrays.stream(CounterKind.values()).filter(k -> k.name().equals(s.counter)).findFirst().orElse(CounterKind.P1P1);
            pick(row, Arrays.asList(CounterKind.values()), current, v -> s.counter = v.name());
        }
        if (s.effect.uses(Effect.Field.COLOR)) {
            final ManaColor current = COLORS.stream().filter(c -> c.code().equals(s.color)).findFirst().orElse(COLORS.get(0));
            pick(row, COLORS, current, v -> s.color = v.code());
        }
        if (s.effect.uses(Effect.Field.TOKEN)) {
            token(row, s.token);
        }
        if (s.effect.uses(Effect.Field.CARD)) {
            FormParts.text(row, s.effect == Effect.COUNTER_SPELL ? "what kind?" : s.effect == Effect.SACRIFICE ? "of what?" : "for a");
            types(row, s.card, v -> s.card = v);
        }
        if (s.effect.uses(Effect.Field.SEARCHTO) || s.effect.uses(Effect.Field.RETURNTO)) {
            pick(row, Arrays.asList(EffectStep.SearchTo.values()), s.to, v -> s.to = v);
        }
        if (s.effect.uses(Effect.Field.STATS)) {
            FormParts.text(row, "Power +");
            amount(row, s.power, true);
            FormParts.text(row, "Toughness +");
            amount(row, s.toughness, true);
        }
        if (s.effect.uses(Effect.Field.KEYWORDS)) {
            FormParts.text(row, "and gains");
            keywords(row, s.keywords);
        }
        if (s.effect.targets != null) {
            target(row, s);
        }
        if (s.effect.uses(Effect.Field.DURATION)) {
            FormParts.check(row, "For good", s.forever, v -> {
                s.forever = v;
                changed.run();
            });
        }
        if (s.effect.uses(Effect.Field.RANDOM)) {
            FormParts.check(row, "At random", s.random, v -> {
                s.random = v;
                changed.run();
            });
        }
        if (ability.steps.size() > 1) {
            FormParts.button(row, "Remove", () -> {
                ability.steps.remove(index);
                rebuild.run();
            });
        }
        return row;
    }

    private void target(final Flow row, final EffectStep s) {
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
        FormParts.text(row, lead);
        pick(row, targets, s.target, v -> s.target = v);
        if (s.target.usesFilter()) {
            types(row, s.filter, v -> s.filter = v);
            pick(row, Arrays.asList(Target.Side.values()), s.side, v -> s.side = v);
        }
        if (s.target.isChosen()) {
            FormParts.check(row, "Up to one", s.upTo, v -> {
                s.upTo = v;
                changed.run();
            });
        }
    }

    private void token(final Flow row, final TokenSpec t) {
        pick(row, Arrays.asList(TokenSpec.Preset.values()), t.preset, v -> t.preset = v);
        if (t.preset != TokenSpec.Preset.CREATURE) {
            return;
        }
        stat(row, t.power, v -> t.power = v);
        FormParts.text(row, "/");
        stat(row, t.toughness, v -> t.toughness = v);
        for (final String[] c : new String[][] {{"W", "white"}, {"U", "blue"}, {"B", "black"}, {"R", "red"}, {"G", "green"}}) {
            FormParts.check(row, c[1], t.colors.contains(c[0]), v -> {
                final StringBuilder sb = new StringBuilder();
                for (final char x : "WUBRG".toCharArray()) {
                    if (String.valueOf(x).equals(c[0]) ? v : t.colors.indexOf(x) >= 0) {
                        sb.append(x);
                    }
                }
                t.colors = sb.toString();
                changed.run();
            });
        }
        field(row, t.type, "type, Goblin", 120, true, v -> t.type = v);
        FormParts.check(row, "artifact", t.artifact, v -> {
            t.artifact = v;
            changed.run();
        });
        FormParts.text(row, "with");
        keywords(row, t.keywords);
    }

    private void stat(final Flow row, final String value, final Consumer<String> set) {
        field(row, value, "1", 45, false, set).setAlignment(Align.center);
    }
}
