package forge.gamemodes.nights;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import forge.LobbyPlayer;
import forge.ai.AITest;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.player.RegisteredPlayer;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.player.GamePlayerUtil;

public class CommanderNightsTest extends AITest {
    private File file;

    @BeforeMethod
    public void noSeasonYet() throws Exception {
        initializeModel();
        file = File.createTempFile("nights", ".json");
        Assert.assertTrue(file.delete());
        CommanderNights.setFile(file);
    }

    @AfterMethod(alwaysRun = true)
    public void cleanUp() {
        CommanderNights.setFile(null);
        file.delete();
    }

    private static Deck precon(final int n) {
        final List<Deck> all = new ArrayList<>();
        FModel.getDecks().getCommanderPrecons().forEach(all::add);
        return new Deck(all.get(n));
    }

    private static Season begin(final RuleZero rule) {
        return CommanderNights.start("Tester", 0, precon(3), rule);
    }

    @Test
    public void everybodyHasALegalDeckAndACommanderOfTheirOwn() {
        for (final RuleZero rule : RuleZero.values()) {
            final Season s = begin(rule);
            Assert.assertEquals(s.rivals.size(), 5);
            for (final Season.Member m : s.rivals) {
                final Deck d = DeckWorkshop.read(m.deck);
                Assert.assertNull(DeckFormat.Commander.getDeckConformanceProblem(d), m.name + " with " + m.commander);
                Assert.assertFalse(m.commander.isEmpty());
                System.out.println("[nights] " + rule + " " + m.name + ": " + m.commander + " " + d.getMain().countAll());
            }
            Assert.assertEquals(s.rivals.stream().map(m -> m.commander).distinct().count(), 5);
            Assert.assertEquals(s.tables.size(), 3);
        }
    }

    @Test
    public void theCardsOfTheWorkshopExist() {
        for (final String n : DeckWorkshop.comboNames()) {
            Assert.assertNotNull(DeckWorkshop.card(n), n);
        }
    }

    private static NightReport madeUp(final Season s, final Season.Table t, final boolean youWin, final boolean combo) {
        final NightReport r = new NightReport();
        r.turns = 33;
        r.rounds = 9;
        r.comboFinish = combo;
        final List<String> names = new ArrayList<>(t.guests);
        names.add(youWin ? 0 : 3, s.you.name);
        for (int i = 0; i < names.size(); i++) {
            final NightReport.Seat seat = new NightReport.Seat();
            seat.name = names.get(i);
            seat.place = i + 1;
            seat.life = i == 0 ? 31 : 0;
            seat.outOnTurn = i == 0 ? 0 : 33 - i;
            seat.knockedOutBy = i == 0 ? "" : names.get(0);
            seat.mostCreatures = 4;
            r.seats.add(seat);
        }
        return r;
    }

    @Test
    public void aWholeSeasonRunsToItsChampion() {
        final Season s = begin(RuleZero.TUNED);
        final Random random = new Random(7);
        int nights = 0;
        while (s.stage != Season.Stage.OVER && nights++ < 20) {
            final Season.Table t = s.tables.get(random.nextInt(s.tables.size()));
            final boolean win = random.nextBoolean();
            CommanderNights.settle(s, t, madeUp(s, t, win, random.nextInt(3) == 0), random);
            for (final Season.Member m : s.rivals) {
                Assert.assertNull(DeckFormat.Commander.getDeckConformanceProblem(DeckWorkshop.read(m.deck)), m.name + " after night " + s.night);
            }
            if (s.stage == Season.Stage.SPOILS) {
                Assert.assertFalse(s.offers.isEmpty());
                while (s.stage == Season.Stage.SPOILS) {
                    final PaperCard out = CommanderNights.yourCuts().get(0);
                    CommanderNights.take(s.offers.get(0), out.getName());
                }
                Assert.assertNull(DeckFormat.Commander.getDeckConformanceProblem(CommanderNights.yourDeck()));
            }
        }
        Assert.assertEquals(nights, Season.NIGHTS + 1);
        Assert.assertEquals(s.hallOfFame.size(), 1);
        Assert.assertTrue(s.rivals.stream().anyMatch(m -> !m.plan.isEmpty() && m.planHave == m.plan.size()), "somebody should have a combo by now");
        s.chronicle.forEach(line -> System.out.println("[nights] " + line));
        s.standings().forEach(m -> System.out.println("[nights] " + m.points + " " + m.name + " " + m.plan));

        // and it is still there after a restart, and the champion comes back
        CommanderNights.save();
        CommanderNights.setFile(file);
        final Season again = CommanderNights.season();
        Assert.assertEquals(again.hallOfFame, s.hallOfFame);
        Assert.assertEquals(again.you.deck, s.you.deck);
        final Season next = begin(RuleZero.TUNED);
        Assert.assertEquals(next.number, 2);
        Assert.assertEquals(next.hallOfFame.size(), 1);
    }

    private Game table(final Season s, final HouseRule rule) {
        final Season.Table t = s.tables.get(0);
        t.rule = rule;
        final LobbyPlayer you = GamePlayerUtil.createAiPlayer(s.you.name, 0, "Pod Balanced");
        final List<RegisteredPlayer> seats = CommanderNights.seats(s, t, you);
        final Match match = new Match(new GameRules(GameType.Commander), seats, "Night");
        match.getRules().setAppliedVariants(EnumSet.of(GameType.Commander));
        return match.createGame();
    }

    @Test
    public void everyHouseRuleIsACardThatWorks() {
        final Season s = begin(RuleZero.KITCHEN_TABLE);
        for (final HouseRule rule : HouseRule.values()) {
            final PaperCard card = rule.card();
            if (card != null) {
                final Card c = Card.fromPaperCard(card, initAndCreateGame().getPlayers().get(0));
                Assert.assertEquals(c.getTriggers().size() + c.getStaticAbilities().size(), 1, rule.title());
                c.getTriggers().forEach(t -> Assert.assertNotNull(t.ensureAbility(), rule.title()));
            }
        }
    }

    @Test(timeOut = 900000)
    public void aNightIsPlayedAndCounted() {
        final Season s = begin(RuleZero.TUNED);
        final Game game = table(s, HouseRule.TREASURE_NIGHT);
        game.AI_FLAT_MONTE_CARLO = false;
        final NightLedger[] ledger = new NightLedger[1];
        game.getMatch().startGame(game, () -> ledger[0] = new NightLedger(game));
        final NightReport r = ledger[0].report();
        game.getRegisteredPlayers().forEach(p -> System.out.println("[nights] " + p.getName() + " " + p.getOutcome()));
        Assert.assertEquals(r.seats.size(), 4);
        Assert.assertEquals(r.seats.stream().filter(x -> x.place == 1).count(), 1);
        for (final NightReport.Seat seat : r.seats) {
            System.out.println("[nights] " + seat.place + " " + seat.name + " life " + seat.life + " out " + seat.outOnTurn + " by '" + seat.knockedOutBy + "' "
                    + seat.commanderDamage + " creatures " + seat.mostCreatures);
        }
        System.out.println("[nights] turns " + r.turns + " rounds " + r.rounds + " combo " + r.comboFinish);
        Assert.assertTrue(r.seats.stream().anyMatch(x -> !x.knockedOutBy.isEmpty()));
        CommanderNights.settle(s, s.tables.get(0), r, new Random(1));
        CommanderNights.lastTally().forEach(x -> System.out.println("[nights] " + x));
        Assert.assertEquals(s.stage, Season.Stage.SPOILS);
        s.offers.forEach(o -> System.out.println("[nights] offer " + o.card + " " + o.kind + " " + o.note));
    }
}
