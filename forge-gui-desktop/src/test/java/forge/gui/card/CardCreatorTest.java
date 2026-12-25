package forge.gui.card;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.gui.card.CardScriptLinter.Finding;
import forge.gui.card.creator.AbilityDesign;
import forge.gui.card.creator.Amount;
import forge.gui.card.creator.CardDesign;
import forge.gui.card.creator.CardFilter;
import forge.gui.card.creator.Condition;
import forge.gui.card.creator.CustomCards;
import forge.gui.card.creator.Effect;
import forge.gui.card.creator.EffectStep;
import forge.gui.card.creator.KeywordChoice;
import forge.gui.card.creator.ManaText;
import forge.gui.card.creator.Target;
import forge.gui.card.creator.TokenSpec;
import forge.gui.card.creator.Trigger;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;

/** Cards made on the card creator's form: every choice has to give a script the engine reads, and one that works. */
public class CardCreatorTest extends AITest {
    private static final CardScriptLinter LINTER = new CardScriptLinter(new CardScriptParams(EngineParams.get().scanned()));

    private static CardDesign creature(final AbilityDesign... abilities) {
        final CardDesign d = new CardDesign();
        d.name = "Test Drake";
        d.manaCost = "2R";
        d.types.add("Creature");
        d.subtypes = "drake";
        d.power = "2";
        d.toughness = "3";
        d.abilities.addAll(Arrays.asList(abilities));
        return d;
    }

    private static AbilityDesign ability(final AbilityDesign.Kind kind, final EffectStep... steps) {
        final AbilityDesign a = new AbilityDesign(kind);
        a.steps = new ArrayList<>(Arrays.asList(steps));
        return a;
    }

    private static EffectStep step(final Effect effect, final Target target) {
        final EffectStep s = new EffectStep(effect, target);
        s.fitToEffect();
        return s;
    }

    private static AbilityDesign always(final AbilityDesign.Always what) {
        final AbilityDesign a = new AbilityDesign(AbilityDesign.Kind.ALWAYS);
        a.always = what;
        return a;
    }

    /** Checks the script the way the pull request bot does, builds the card, and reads it back onto the form. */
    private static void assertGood(final CardDesign d, final Set<String> failures) {
        final CardDesign.Script script = d.toScript();
        final List<String> problems = d.check();
        if (!problems.isEmpty()) {
            failures.add("FORM " + problems + "\n" + script.text());
            return;
        }
        for (final Finding f : LINTER.lint(script.text())) {
            failures.add("LINT " + f + "\n" + script.text().split("\n")[Math.max(0, f.line() - 1)]);
        }
        script.tokens().forEach((name, text) -> LINTER.lint(text).forEach(f -> failures.add("TOKEN " + f + "\n" + text)));
        try {
            Card.fromPaperCard(paper(script.text()), null).getView();
        } catch (final RuntimeException e) {
            failures.add("ENGINE " + e + "\n" + script.text());
        }
        final CardDesign again = CardDesign.fromScript(script.text());
        if (!again.toScript().text().equals(script.text()) || again.abilities.size() != d.abilities.size()) {
            failures.add("REOPEN\n" + script.text() + "---\n" + again.toScript().text());
        }
    }

    private static PaperCard paper(final String script) {
        final CardRules rules = new CardRules.Reader().readCard(Arrays.asList(script.split("\n")));
        rules.setCustom();
        return new PaperCard(rules, "USER", CardRarity.Rare);
    }

    private static void assertNone(final Set<String> failures) {
        assertTrue(failures.isEmpty(), failures.size() + " failures:\n" + String.join("\n\n", failures.stream().limit(25).toList()));
    }

    @Test
    public void everyEffectOnEveryTarget() {
        final Set<String> failures = new TreeSet<>();
        int made = 0;
        for (final Effect e : Effect.values()) {
            for (final Target t : e.targets == null ? List.of(Target.YOU) : List.copyOf(e.targets)) {
                for (final Target.Side side : t.usesFilter() ? Target.Side.values() : new Target.Side[] {Target.Side.ANYONE}) {
                    for (final AbilityDesign.Kind kind : AbilityDesign.Kind.values()) {
                        if (kind == AbilityDesign.Kind.ALWAYS) {
                            continue;
                        }
                        final EffectStep s = step(e, t);
                        s.side = side;
                        s.upTo = t.isChosen();
                        s.amount = made % 2 == 0 ? new Amount(2) : new Amount(Amount.Kind.YOU_CONTROL, "artifact");
                        s.keywords.add("Flying");
                        s.keywords.add("Trample");
                        final AbilityDesign a = ability(kind, step(Effect.DESTROY, Target.CHOSEN), s, step(Effect.DRAW, Target.YOU));
                        a.trigger = t == Target.THAT_PLAYER || t == Target.THAT_CARD ? Trigger.COMBAT_DAMAGE : Trigger.ENTERS;
                        a.mana = "1 R";
                        a.tap = true;
                        if (kind != AbilityDesign.Kind.TRIGGERED && (t == Target.THAT_PLAYER || t == Target.THAT_CARD)) {
                            continue;
                        }
                        final CardDesign d = creature(a);
                        if (kind == AbilityDesign.Kind.SPELL) {
                            d.types.clear();
                            d.types.add("Sorcery");
                            d.subtypes = "";
                        }
                        assertGood(d, failures);
                        made++;
                    }
                }
            }
        }
        System.out.println("effects: " + made + " cards");
        assertNone(failures);
    }

    @Test
    public void everyTriggerConditionAndNumber() {
        final Set<String> failures = new TreeSet<>();
        int made = 0;
        for (final Trigger t : Trigger.values()) {
            for (final Trigger.Who who : t.shape == Trigger.Shape.SUBJECT ? Trigger.Who.values() : new Trigger.Who[] {Trigger.Who.THIS}) {
                for (final Trigger.Player p : t.shape == Trigger.Shape.SUBJECT || t.shape == Trigger.Shape.NONE
                        ? new Trigger.Player[] {Trigger.Player.YOU} : Trigger.Player.values()) {
                    final AbilityDesign a = ability(AbilityDesign.Kind.TRIGGERED, step(Effect.DAMAGE, Target.ANY_TARGET));
                    a.trigger = t;
                    a.who = who;
                    a.player = p;
                    a.filter = "goblin or elf with power 2 or less";
                    a.optional = made % 2 == 0;
                    a.oncePerTurn = made % 3 == 0;
                    assertGood(creature(a), failures);
                    made++;
                }
            }
        }
        for (final Condition.Kind c : Condition.Kind.values()) {
            for (final AbilityDesign.Kind kind : AbilityDesign.Kind.values()) {
                final AbilityDesign a = kind == AbilityDesign.Kind.ALWAYS ? always(AbilityDesign.Always.BUFF)
                    : ability(kind, step(Effect.DRAW, Target.YOU));
                a.condition.kind = c;
                a.condition.number = 3;
                a.condition.filter = "nonland permanent";
                a.sorcerySpeed = true;
                final CardDesign d = creature(a);
                if (kind == AbilityDesign.Kind.SPELL) {
                    d.types.clear();
                    d.types.add("Instant");
                    d.subtypes = "";
                }
                assertGood(d, failures);
                made++;
            }
        }
        for (final Amount.Kind k : Amount.Kind.values()) {
            final AbilityDesign a = ability(AbilityDesign.Kind.TRIGGERED, step(Effect.GAIN_LIFE, Target.YOU), step(Effect.BOOST, Target.THIS));
            a.trigger = Trigger.COMBAT_DAMAGE;
            a.steps.get(0).amount = new Amount(k, "artifact");
            a.steps.get(1).power = new Amount(k, "land");
            final CardDesign d = creature(a);
            d.manaCost = "XR";
            assertGood(d, failures);
            made++;
        }
        System.out.println("triggers, conditions and numbers: " + made + " cards");
        assertNone(failures);
    }

    @Test
    public void everyAlwaysOnAbilityKeywordAndChoice() {
        final Set<String> failures = new TreeSet<>();
        int made = 0;
        for (final AbilityDesign.Always what : AbilityDesign.Always.values()) {
            for (final AbilityDesign.Cover cover : what.picksCards ? AbilityDesign.Cover.values() : new AbilityDesign.Cover[] {AbilityDesign.Cover.THIS}) {
                for (final Condition.Kind c : List.of(Condition.Kind.NONE, Condition.Kind.LIFE_AT_MOST, Condition.Kind.YOUR_TURN)) {
                    final AbilityDesign a = always(what);
                    a.cover = cover;
                    a.condition.kind = c;
                    a.condition.number = 5;
                    a.amount = new Amount(Amount.Kind.HAND, "");
                    a.keywords.add("First Strike");
                    a.keywords.add("Haste");
                    assertGood(creature(a), failures);
                    made++;
                }
            }
        }
        for (final KeywordChoice k : KeywordChoice.all()) {
            final CardDesign d = creature();
            final String script = KeywordChoice.fromText(k.getExample());
            assertEquals(KeywordChoice.listFromText(KeywordChoice.listToText(List.of(script))), List.of(script));
            d.keywords.add(script);
            assertGood(d, failures);
            made++;
        }
        for (final AbilityDesign.Kind kind : List.of(AbilityDesign.Kind.TRIGGERED, AbilityDesign.Kind.ACTIVATED, AbilityDesign.Kind.SPELL)) {
            for (final AbilityDesign.Choose choose : AbilityDesign.Choose.values()) {
                final AbilityDesign a = ability(kind, step(Effect.DRAW, Target.YOU), step(Effect.DESTROY, Target.CHOSEN), step(Effect.TOKEN, Target.YOU));
                a.choose = choose;
                a.sacrificeThis = true;
                a.sacrificeOther = "artifact or creature";
                a.payLife = 2;
                a.discard = 1;
                final CardDesign d = creature(a);
                if (kind == AbilityDesign.Kind.SPELL) {
                    d.types.clear();
                    d.types.add("Instant");
                    d.subtypes = "";
                }
                assertGood(d, failures);
                made++;
            }
        }
        for (final TokenSpec.Preset preset : TokenSpec.Preset.values()) {
            final EffectStep s = step(Effect.TOKEN, Target.YOU);
            s.token.preset = preset;
            s.token.type = "Weasel";
            s.token.colors = "RG";
            s.token.power = "7";
            s.token.keywords.add("Haste");
            assertGood(creature(ability(AbilityDesign.Kind.TRIGGERED, s)), failures);
            made++;
        }
        System.out.println("always-on abilities, keywords, choices and tokens: " + made + " cards");
        assertNone(failures);
    }

    @Test
    public void readsPlainWords() {
        assertEquals(CardFilter.parse("legendary goblin with flying").toValid(true, "YouCtrl"), "Permanent.withFlying+Legendary+Goblin+YouCtrl");
        assertEquals(CardFilter.parse("Artifact or Enchantment").toValid(true), "Artifact,Enchantment");
        assertEquals(CardFilter.parse("nonland permanent with mana value 3 or less").toValid(true), "Permanent.cmcLE3+nonLand");
        assertEquals(CardFilter.parse("elves").toValid(false), "Card.Elf");
        assertEquals(CardFilter.parse("basic land").toValid(false), "Land.Basic");
        assertEquals(CardFilter.parse("nontoken creature").toValid(true), "Creature.!token");
        assertEquals(CardFilter.parse("blorpy creature").getUnknownWords(), Set.of("blorpy"));
        assertEquals(CardFilter.parse("goblin or elf").pluralText(), "Goblins or Elves");
        assertEquals(CardFilter.parse("creature with power 4 or greater").pluralText(), "creatures with power 4 or greater");
        assertEquals(KeywordChoice.listFromText("Flying, ward 2, swampwalk, protection from red, cycling 1U, suspend 4 1R"),
            List.of("Flying", "Ward:2", "Landwalk:Swamp", "Protection from red", "Cycling:1 U", "Suspend:4:1 R"));
        assertEquals(KeywordChoice.listFromText("flyign"), List.of("?flyign"));
        assertEquals(ManaText.toScript("3RR"), "3 R R");
        assertEquals(ManaText.toScript("{X}{2}{W/U}"), "X 2 WU");
        assertEquals(ManaText.toScript("2 WU"), "2 WU");
        assertEquals(ManaText.toScript(""), "");
        assertEquals(ManaText.toScript("three red"), null);
    }

    @Test
    public void keepsScriptItDidNotWrite() {
        for (final String name : List.of("Contagion Clasp", "Fable of the Mirror-Breaker", "Liliana of the Veil", "Rancor", "Fireball", "Tarmogoyf")) {
            final CardScriptInfo original = CardScriptInfo.getScriptFor(name.equals("Fable of the Mirror-Breaker")
                ? "fable_of_the_mirror_breaker_reflection_of_kiki_jiki" : name);
            assertNotNull(original, name);
            final CardDesign d = CardDesign.fromScript(original.getText());
            d.name = "My " + name;
            final String script = d.toScript().text();
            assertEquals(LINTER.lint(script).stream().filter(f -> f.severity() == CardScriptLinter.Severity.ERROR).toList(), List.of(), script);
            final List<String> kept = new ArrayList<>(Arrays.asList(script.split("\n")));
            for (final String line : original.getText().split("\n")) {
                if (line.matches("(?:[ATSRK]|SVar):.*")) {
                    assertTrue(kept.remove(line), name + " lost: " + line);
                }
            }
            Card.fromPaperCard(paper(script), null).getView();
        }
        // a line changed by hand is kept as script instead of being overwritten
        final CardDesign d = creature(ability(AbilityDesign.Kind.TRIGGERED, step(Effect.DRAW, Target.YOU)));
        final CardDesign changed = CardDesign.fromScript(d.toScript().text().replace("NumCards$ 1", "NumCards$ 7"));
        assertEquals(changed.abilities.size(), 0);
        assertTrue(changed.toScript().text().contains("NumCards$ 7"));
    }

    @Test
    public void cardsAreSavedChangedAndDeleted() throws Exception {
        final String name = "Creator Test Card";
        // whoever runs the tests keeps their own set file as it was, without the type made up here
        final Path set = Paths.get(ForgeConstants.USER_CUSTOM_EDITIONS_DIR, "My Cards.txt");
        final byte[] before = Files.exists(set) ? Files.readAllBytes(set) : null;
        try {
            final AbilityDesign lord = always(AbilityDesign.Always.BUFF);
            lord.cover = AbilityDesign.Cover.OTHER_YOURS;
            lord.filter = "zorblax";
            final CardDesign d = creature(lord);
            d.name = name;
            d.subtypes = "Zorblax Wizard";
            assertEquals(d.check(), List.of(), "a card's own new type can be used in its rules");
            CardDesign.Script script = d.toScript();
            assertEquals(CustomCards.check(script.text()), List.of());
            assertTrue(CustomCards.preview(script.text(), CardRarity.Rare).getCurrentState().getType().hasSubtype("Zorblax"));
            final PaperCard first = CustomCards.save(script.text(), script.tokens(), CardRarity.Rare, "Someone");
            assertTrue(first.getRules().getType().hasSubtype("Zorblax"));
            assertEquals(FModel.getMagicDb().getCommonCards().getCard(name), first);
            assertTrue(FModel.getAllCards().contains(first));

            // changing it keeps decks pointed at the same card
            d.power = "9";
            d.subtypes = "Zorblax";
            script = d.toScript();
            final PaperCard second = CustomCards.save(script.text(), script.tokens(), CardRarity.Common, "");
            assertTrue(first.getRules() == second.getRules());
            assertEquals(first.getRules().getIntPower(), 9);
            assertEquals(second.getRarity(), CardRarity.Common);
            assertEquals(second.getCollectorNumber(), first.getCollectorNumber());
            assertEquals(FModel.getMagicDb().getCommonCards().getAllCards(name).size(), 1);
            assertEquals(CustomCards.readScript(name), script.text());

            d.name = "Serra Angel";
            assertFalse(CustomCards.check(d.toScript().text()).isEmpty(), "a real card's name can't be taken");
        } finally {
            CustomCards.delete(name);
            if (before == null) {
                Files.deleteIfExists(set);
            } else {
                Files.write(set, before);
            }
        }
        assertEquals(CustomCards.readScript(name), null);
        assertEquals(FModel.getMagicDb().getCommonCards().getCard(name), null);
        assertTrue(FModel.getAllCards().toFlatList().stream().noneMatch(c -> c.getName().equals(name)));
    }

    // ---- in a game -----------------------------------------------------------------------------------------------

    private Game game;
    private Player me;
    private Player opponent;

    private void newGame() {
        game = initAndCreateGame();
        me = game.getPlayers().get(1);
        opponent = game.getPlayers().get(0);
        me.setTeam(0);
        opponent.setTeam(1);
        for (final Player p : List.of(me, opponent)) {
            fillLibrary(p, 20);
        }
    }

    private Card make(final CardDesign d, final ZoneType zone) {
        final CardDesign.Script script = d.toScript();
        script.tokens().forEach((name, text) -> {
            final CardRules rules = new CardRules.Reader().readCard(Arrays.asList(text.split("\n")), name);
            rules.setCustom();
            FModel.getMagicDb().getAllTokens().getRules().put(name, rules);
        });
        final Card c = Card.fromPaperCard(paper(script.text()), me);
        c.setGameTimestamp(game.getNextTimestamp());
        me.getZone(zone).add(c);
        return c;
    }

    /** Puts the card onto the battlefield from hand and lets everything it sets off resolve. */
    private Card enter(final CardDesign d) {
        final Card c = game.getAction().moveToPlay(make(d, ZoneType.Hand), null, null);
        settle();
        return c;
    }

    private void settle() {
        // twice, for what is set off by creatures dying from the first round
        for (int i = 0; i < 2 && !game.isGameOver(); i++) {
            game.getAction().checkStateEffects(true);
            playUntilStackClear(game);
        }
        game.getAction().checkStateEffects(true);
        if (Boolean.getBoolean("creator.debug")) {
            System.out.println("---- " + game.getPhaseHandler().getPhase() + " " + me.getLife() + "/" + opponent.getLife());
            for (final Player p : List.of(me, opponent)) {
                for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
                    System.out.println(p + ": " + c + " " + c.getNetPower() + "/" + c.getNetToughness() + " tapped=" + c.isTapped() + " " + c.getCounters() + " " + c.getKeywords() + " dmg=" + c.getDamage());
                }
            }
        }
    }

    private void activate(final Card c) {
        SpellAbility found = null;
        for (final SpellAbility sa : c.getSpellAbilities()) {
            if (sa.isActivatedAbility() || (c.isInstant() || c.isSorcery())) {
                found = sa;
            }
        }
        assertNotNull(found, c.getName() + " has nothing to activate: " + c.getSpellAbilities());
        found.setActivatingPlayer(me);
        if (found.usesTargeting() && found.getTargetRestrictions().canTgtPlayer()) {
            found.getTargets().add(opponent);
        }
        assertTrue(forge.ai.ComputerUtil.playStack(found, me, game), "could not be played: " + found);
        settle();
    }

    private long count(final Player p, final String valid) {
        return p.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isValid(valid, p, c, null)).count();
    }

    private void entering(final Consumer<EffectStep> setUp, final Effect effect, final Target target) {
        final EffectStep s = step(effect, target);
        setUp.accept(s);
        enter(creature(ability(AbilityDesign.Kind.TRIGGERED, s)));
    }

    @Test
    public void effectsHappen() {
        newGame();
        entering(s -> s.amount = new Amount(3), Effect.DAMAGE, Target.EACH_OPPONENT);
        assertEquals(opponent.getLife(), 17);

        newGame();
        addCards("Ornithopter", 4, me);
        entering(s -> s.amount = new Amount(Amount.Kind.YOU_CONTROL, "artifact"), Effect.LOSE_LIFE, Target.EACH_OPPONENT);
        assertEquals(opponent.getLife(), 16);

        newGame();
        entering(s -> s.amount = new Amount(2), Effect.DRAW, Target.YOU);
        assertEquals(me.getCardsIn(ZoneType.Hand).size(), 2);

        newGame();
        entering(s -> s.amount = new Amount(5), Effect.GAIN_LIFE, Target.YOU);
        assertEquals(me.getLife(), 25);

        newGame();
        entering(s -> s.amount = new Amount(4), Effect.MILL, Target.EACH_OPPONENT);
        assertEquals(opponent.getCardsIn(ZoneType.Graveyard).size(), 4);

        newGame();
        addCardToZone("Runeclaw Bear", opponent, ZoneType.Hand);
        entering(s -> { }, Effect.DISCARD, Target.EACH_OPPONENT);
        assertEquals(opponent.getCardsIn(ZoneType.Hand).size(), 0);

        newGame();
        entering(s -> s.amount = new Amount(2), Effect.POISON, Target.EACH_OPPONENT);
        assertEquals(opponent.getPoisonCounters(), 2);

        for (final Effect e : List.of(Effect.DESTROY, Effect.EXILE, Effect.BOUNCE, Effect.STEAL, Effect.EXILE_UNTIL)) {
            newGame();
            addCard("Serra Angel", opponent);
            entering(s -> {
                s.side = Target.Side.OPPONENTS;
                s.filter = "creature with flying";
                s.forever = true;
            }, e, Target.CHOSEN);
            assertEquals(count(opponent, "Creature"), 0, e + " left the target where it was");
        }

        newGame();
        addCards("Runeclaw Bear", 3, opponent);
        addCard("Serra Angel", opponent);
        entering(s -> s.filter = "bear", Effect.DESTROY, Target.EACH);
        assertEquals(count(opponent, "Creature"), 1);

        newGame();
        addCards("Runeclaw Bear", 2, opponent);
        entering(s -> s.side = Target.Side.OPPONENTS, Effect.TAP, Target.EACH);
        assertEquals(count(opponent, "Creature.tapped"), 2);

        newGame();
        addCard("Runeclaw Bear", opponent);
        entering(s -> { }, Effect.SACRIFICE, Target.EACH_OPPONENT);
        assertEquals(count(opponent, "Creature"), 0);

        newGame();
        addCard("Runeclaw Bear", opponent);
        entering(s -> s.side = Target.Side.OPPONENTS, Effect.FIGHT, Target.CHOSEN);
        assertEquals(count(opponent, "Creature"), 0);

        newGame();
        addCards("Runeclaw Bear", 2, me);
        entering(s -> {
            s.side = Target.Side.ANOTHER_YOURS;
            s.amount = new Amount(2);
        }, Effect.COUNTERS, Target.EACH);
        assertEquals(count(me, "Creature.powerEQ4+counters_EQ2_P1P1"), 2);

        newGame();
        entering(s -> {
            s.amount = new Amount(3);
            s.token.type = "space weasel";
            s.token.power = "7";
            s.token.colors = "UG";
            s.token.keywords.add("Haste");
        }, Effect.TOKEN, Target.YOU);
        assertEquals(count(me, "Creature.token+powerEQ7+Blue+Green+withHaste"), 3);

        newGame();
        entering(s -> s.token.preset = TokenSpec.Preset.TREASURE, Effect.TOKEN, Target.YOU);
        assertEquals(count(me, "Treasure"), 1);

        newGame();
        addCardToZone("Forest", me, ZoneType.Library);
        entering(s -> s.to = EffectStep.SearchTo.BATTLEFIELD_TAPPED, Effect.SEARCH, Target.YOU);
        assertEquals(count(me, "Land.Basic+tapped"), 1);

        newGame();
        addCardToZone("Serra Angel", me, ZoneType.Graveyard);
        entering(s -> s.to = EffectStep.SearchTo.BATTLEFIELD, Effect.REGROW, Target.YOU);
        assertEquals(count(me, "Creature.namedSerra Angel"), 1);

        newGame();
        entering(s -> s.amount = new Amount(2), Effect.IMPULSE, Target.YOU);
        assertEquals(me.getCardsIn(ZoneType.Exile).size(), 2);

        newGame();
        addCard("Serra Angel", me);
        entering(s -> s.filter = "angel", Effect.COPY, Target.CHOSEN);
        assertEquals(count(me, "Creature.namedSerra Angel"), 2);

        newGame();
        entering(s -> { }, Effect.SACRIFICE_THIS, Target.YOU);
        assertEquals(count(me, "Creature"), 0);

        newGame();
        entering(s -> { }, Effect.WIN, Target.YOU);
        assertTrue(game.isGameOver());
    }

    @Test
    public void stepsRunInOrderAndShareATarget() {
        newGame();
        addCard("Serra Angel", opponent);
        final EffectStep tap = step(Effect.TAP, Target.CHOSEN);
        tap.side = Target.Side.OPPONENTS;
        final EffectStep shrink = step(Effect.COUNTERS, Target.SAME);
        shrink.counter = "M1M1";
        shrink.amount = new Amount(1);
        enter(creature(ability(AbilityDesign.Kind.TRIGGERED, tap, shrink, step(Effect.DRAW, Target.YOU))));
        assertEquals(count(opponent, "Creature.tapped+powerEQ3"), 1);
        assertEquals(me.getCardsIn(ZoneType.Hand).size(), 1);
    }

    @Test
    public void otherTriggersFire() {
        newGame();
        final AbilityDesign landfall = ability(AbilityDesign.Kind.TRIGGERED, step(Effect.COUNTERS, Target.THIS));
        landfall.who = Trigger.Who.ANY_YOURS;
        landfall.filter = "land";
        final Card c = enter(creature(landfall));
        assertEquals(c.getCounters(CounterEnumType.P1P1), 0);
        game.getAction().moveToPlay(addCardToZone("Forest", me, ZoneType.Hand), null, null);
        settle();
        assertEquals(c.getCounters(CounterEnumType.P1P1), 1);

        newGame();
        final AbilityDesign death = ability(AbilityDesign.Kind.TRIGGERED, step(Effect.LOSE_LIFE, Target.EACH_OPPONENT));
        death.trigger = Trigger.DIES;
        enter(creature(death));
        assertEquals(opponent.getLife(), 20);
        entering(st -> st.amount = new Amount(9), Effect.DAMAGE, Target.EACH);
        assertEquals(count(me, "Creature"), 0);
        assertEquals(opponent.getLife(), 19);

        // an "if" that isn't met stops it
        newGame();
        final AbilityDesign unmet = ability(AbilityDesign.Kind.TRIGGERED, step(Effect.DRAW, Target.YOU));
        unmet.condition.kind = Condition.Kind.YOU_CONTROL;
        unmet.condition.number = 3;
        unmet.condition.filter = "artifact";
        enter(creature(unmet));
        assertEquals(me.getCardsIn(ZoneType.Hand).size(), 0);
        addCards("Ornithopter", 3, me);
        enter(creature(unmet));
        assertEquals(me.getCardsIn(ZoneType.Hand).size(), 1);
    }

    @Test
    public void activatedAbilitiesAndSpellsWork() {
        newGame();
        final AbilityDesign ping = ability(AbilityDesign.Kind.ACTIVATED, step(Effect.DAMAGE, Target.TARGET_OPPONENT));
        ping.tap = true;
        ping.payLife = 1;
        final Card c = enter(creature(ping));
        c.setSickness(false);
        activate(c);
        assertEquals(opponent.getLife(), 19);
        assertEquals(me.getLife(), 19);
        assertTrue(c.isTapped());

        newGame();
        final EffectStep bolt = step(Effect.DAMAGE, Target.TARGET_OPPONENT);
        bolt.amount = new Amount(6);
        final CardDesign spell = creature(ability(AbilityDesign.Kind.SPELL, bolt));
        spell.types.clear();
        spell.types.add("Sorcery");
        spell.subtypes = "";
        spell.manaCost = "0";
        activate(make(spell, ZoneType.Hand));
        assertEquals(opponent.getLife(), 14);
    }

    @Test
    public void alwaysOnAbilitiesApply() {
        newGame();
        addCards("Runeclaw Bear", 2, me);
        addCard("Runeclaw Bear", opponent);
        final AbilityDesign lord = always(AbilityDesign.Always.BUFF);
        lord.cover = AbilityDesign.Cover.OTHER_YOURS;
        lord.power = new Amount(2);
        lord.toughness = new Amount(1);
        lord.keywords.add("Flying");
        final AbilityDesign size = always(AbilityDesign.Always.SIZE);
        size.amount = new Amount(Amount.Kind.BATTLEFIELD, "creature");
        final Card c = enter(creature(lord, size));
        assertEquals(count(me, "Bear.powerEQ4+toughnessEQ3+withFlying"), 2);
        assertEquals(count(opponent, "Bear.powerEQ2+withoutFlying"), 1);
        assertEquals(c.getNetPower(), 4);

        newGame();
        final AbilityDesign counters = always(AbilityDesign.Always.ENTERS_WITH_COUNTERS);
        counters.amount = new Amount(3);
        final Card grown = enter(creature(counters, always(AbilityDesign.Always.ENTERS_TAPPED)));
        assertEquals(grown.getCounters(CounterEnumType.P1P1), 3);
        assertTrue(grown.isTapped());
        assertFalse(game.isGameOver());
    }
}
