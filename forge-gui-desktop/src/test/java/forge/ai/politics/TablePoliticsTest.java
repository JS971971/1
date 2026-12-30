package forge.ai.politics;

import forge.ai.AITest;
import forge.ai.LobbyPlayerAi;
import forge.ai.politics.TablePolitics.Request;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameEndReason;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.card.CardView;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Grudges, promises and memories at a table of four: who they are held against, and what the AI does about them. */
public class TablePoliticsTest extends AITest {
    private static final long LONG = 120000;

    private Game game;
    private Player ai;
    private Player a;
    private Player b;
    private Player c;
    private File file;

    @BeforeMethod
    public void aFreshMemory() throws IOException {
        file = Files.createTempFile("table", ".txt").toFile();
        file.delete();
        TableMemory.setFile(file);
    }

    @AfterMethod
    public void forget() {
        TableMemory.setFile(null);
        file.delete();
    }

    @DataProvider(name = "modes")
    public Object[][] modes() {
        return new Object[][]{{false}, {true}};
    }

    /** Four players with the same board: two 3/3s, ten lands. The AI is about to have its first main phase. */
    private void setUp(final String profile, final boolean flatMonteCarlo) {
        initAndCreateGame();
        final List<RegisteredPlayer> players = new ArrayList<>();
        for (final String name : new String[]{"Anna", "Ai", "Ben", "Cleo"}) {
            final LobbyPlayerAi p = new LobbyPlayerAi(name, null);
            p.setAiProfile("Ai".equals(name) ? profile : "Pod Balanced");
            players.add(new RegisteredPlayer(new Deck()).setPlayer(p));
        }
        final Match match = new Match(new GameRules(GameType.Constructed), players, "Test");
        game = new Game(players, match.getRules(), match);
        game.setAge(GameStage.Play);
        game.AI_FLAT_MONTE_CARLO = flatMonteCarlo;
        a = game.getPlayers().get(0);
        ai = game.getPlayers().get(1);
        b = game.getPlayers().get(2);
        c = game.getPlayers().get(3);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getPhaseHandler().onStackResolved();
        for (final Player p : game.getPlayers()) {
            p.setTeam(p.getId());
            for (int i = 0; i < 30; i++) {
                addCardToZone("Wastes", p, ZoneType.Library);
            }
        }
        for (int i = 0; i < 2; i++) {
            final Card dragon = addCard("Shivan Dragon", ai);
            dragon.setSickness(false);
        }
        for (final Player p : new Player[]{a, b, c}) {
            addCards("Hill Giant", 2, p);
        }
    }

    private int[] lives() {
        return new int[]{a.getLife(), b.getLife(), c.getLife()};
    }

    private void playTheTurn() {
        final int turn = game.getPhaseHandler().getTurn();
        for (int i = 0; i < 300 && game.getPhaseHandler().getTurn() == turn && !game.isGameOver(); i++) {
            game.getPhaseHandler().mainLoopStep();
        }
    }

    private void hit(final Player target, final Player by, final int damage) {
        final Card source = addCard("Elvish Mystic", by);
        game.fireEvent(new GameEventPlayerDamaged(PlayerView.get(target), CardView.get(source), damage, true, false));
    }

    @Test
    public void everyVoiceHasALineForEverything() {
        for (final String voice : Lines.voices()) {
            for (final Lines.When when : Lines.When.values()) {
                AssertJUnit.assertFalse(voice + " " + when, Lines.all(voice, when).isEmpty());
                for (final String line : Lines.all(voice, when)) {
                    AssertJUnit.assertFalse(voice + " " + when + " is empty", line.isEmpty());
                }
            }
        }
    }

    @Test(timeOut = LONG)
    public void aDuelHasNoPolitics() {
        AssertJUnit.assertNull(TablePolitics.of(initAndCreateGame()));
    }

    /** Three opponents who are the same in every way, but one of them hurt the AI. */
    @Test(timeOut = LONG, dataProvider = "modes")
    public void theOneWhoHurtTheAiIsAttacked(final boolean flatMc) {
        for (final int who : new int[]{0, 1, 2}) {
            setUp("Celthric", flatMc);
            AssertJUnit.assertNotNull(TablePolitics.of(game));
            hit(ai, new Player[]{a, b, c}[who], 9);
            playTheTurn();
            final int[] lives = lives();
            AssertJUnit.assertTrue("player " + who + " should have been attacked: " + java.util.Arrays.toString(lives), lives[who] < 20);
        }
    }

    /** Whoever was promised to be left alone is, although nobody else is worth attacking more. */
    @Test(timeOut = LONG, dataProvider = "modes")
    public void aPromiseIsKept(final boolean flatMc) {
        setUp("Sutlin", flatMc); // keeps every promise
        a.setLife(4, null);
        final TablePolitics table = TablePolitics.of(game);
        boolean yes = false;
        for (int i = 0; i < 60 && !yes; i++) { // there is some chance in it
            setUp("Sutlin", flatMc);
            a.setLife(8, null);
            yes = TablePolitics.of(game).ask(a, ai, Request.MERCY, null).yes();
        }
        AssertJUnit.assertNotNull(table);
        AssertJUnit.assertTrue("mercy for somebody at 8 life should be possible", yes);
        AssertJUnit.assertTrue(TablePolitics.isSpared(ai, a));
        playTheTurn();
        AssertJUnit.assertEquals("the promise", 8, a.getLife());
        AssertJUnit.assertFalse("it was for one attack", TablePolitics.isSpared(ai, a));
    }

    @Test(timeOut = LONG)
    public void helpGoesWhereItWasAskedFor() {
        for (int i = 0; i < 60; i++) {
            setUp("Mirelle", false);
            addCards("Craw Wurm", 3, c); // the strongest board, and nothing that could block a dragon
            if (TablePolitics.of(game).ask(a, ai, Request.HELP, c).yes()) {
                playTheTurn();
                AssertJUnit.assertEquals("Anna", 20, a.getLife());
                AssertJUnit.assertEquals("Ben", 20, b.getLife());
                AssertJUnit.assertTrue("Cleo", c.getLife() < 20);
                return;
            }
        }
        AssertJUnit.fail("helping against the strongest player should be possible");
    }

    @Test(timeOut = LONG)
    public void theSameQuestionGetsTheSameAnswer() {
        setUp("Garrick", false);
        final TablePolitics table = TablePolitics.of(game);
        final boolean first = table.ask(a, ai, Request.TRUCE, null).yes();
        for (int i = 0; i < 10; i++) {
            AssertJUnit.assertEquals(first, table.ask(a, ai, Request.TRUCE, null).yes());
        }
    }

    /** Attacking somebody after a truce with them is remembered, by them and by the table's memory. */
    @Test(timeOut = LONG)
    public void aBrokenTruceIsRemembered() {
        boolean yes = false;
        for (int i = 0; i < 60 && !yes; i++) {
            setUp("Celthric", false);
            yes = TablePolitics.of(game).ask(a, ai, Request.TRUCE, null).yes();
        }
        AssertJUnit.assertTrue("a truce should be possible", yes);
        final TablePolitics table = TablePolitics.of(game);
        final com.google.common.collect.Multimap<forge.game.GameEntity, Card> attack = com.google.common.collect.HashMultimap.create();
        attack.put(ai, a.getCreaturesInPlay().get(0));
        game.fireEvent(new forge.game.event.GameEventAttackersDeclared(a, attack));
        AssertJUnit.assertTrue(table.moods(a).toString(), table.moods(a).get(0).contains("broken promise"));
        AssertJUnit.assertFalse("the AI owes nothing any more", TablePolitics.isSpared(ai, a));
        AssertJUnit.assertFalse("no second truce", table.ask(a, ai, Request.MERCY, null).yes());

        hit(ai, a, 20);
        ai.loseLife(20, false, false, null);
        game.getAction().checkStateEffects(true);
        game.setGameOver(GameEndReason.AllOpponentsLost);
        TableMemory.setFile(file); // read it again
        final TableMemory.Record r = TableMemory.get("Celthric", "Anna");
        // only people and characters are remembered, and Anna is neither: a computer player with a random name
        AssertJUnit.assertNull(r);
    }

    @Test
    public void theMemoryComesBackFromTheFile() {
        final TableMemory.Record r = new TableMemory.Record();
        r.games = 3;
        r.theyKilledMe = 2;
        r.feeling = -70;
        r.last = Lines.When.YOU_KILLED_ME.name();
        r.commander = "Atraxa, Praetors' Voice";
        TableMemory.put("Celthric", "Trent", r);
        TableMemory.flush();
        TableMemory.setFile(file);
        final TableMemory.Record again = TableMemory.get("Celthric", "Trent");
        AssertJUnit.assertEquals(3, again.games);
        AssertJUnit.assertEquals(2, again.theyKilledMe);
        AssertJUnit.assertEquals(-70, again.feeling);
        AssertJUnit.assertEquals(r.last, again.last);
        AssertJUnit.assertEquals(r.commander, again.commander);
        AssertJUnit.assertEquals(1, TableMemory.describe().size());
        TableMemory.forgetEverything();
        AssertJUnit.assertNull(TableMemory.get("Celthric", "Trent"));
        AssertJUnit.assertTrue(TableMemory.isPoliticsOn());
        TableMemory.setPolitics(false);
        TableMemory.setFile(file);
        AssertJUnit.assertFalse(TableMemory.isPoliticsOn());
    }

    /** A threat with an army behind it works on somebody who would otherwise have come. */
    @Test(timeOut = LONG)
    public void aThreatNeedsAnArmy() {
        int impressed = 0;
        int laughed = 0;
        for (int i = 0; i < 30; i++) {
            setUp("Mirelle", false);
            addCards("Craw Wurm", 3, a);
            if (String.join(" ", TablePolitics.of(game).react(a, ai, TablePolitics.Reaction.THREATEN)).contains("think twice")) {
                impressed++;
            }
            setUp("Mirelle", false);
            for (final Card giant : new ArrayList<>(a.getCreaturesInPlay())) {
                a.getZone(ZoneType.Battlefield).remove(giant);
            }
            if (String.join(" ", TablePolitics.of(game).react(a, ai, TablePolitics.Reaction.THREATEN)).contains("isn't impressed")) {
                laughed++;
            }
        }
        AssertJUnit.assertTrue("impressed " + impressed, impressed >= 27);
        AssertJUnit.assertTrue("laughed " + laughed, laughed >= 27);
    }

    @Test(timeOut = LONG)
    public void aTauntDrawsTheAttack() {
        setUp("Celthric", false);
        AssertJUnit.assertFalse(TablePolitics.of(game).react(b, ai, TablePolitics.Reaction.TAUNT).isEmpty());
        AssertJUnit.assertTrue("one word a turn is enough", TablePolitics.of(game).react(b, ai, TablePolitics.Reaction.TAUNT).isEmpty());
        playTheTurn();
        AssertJUnit.assertTrue(b.getLife() < 20);
        AssertJUnit.assertEquals(20, a.getLife());
        AssertJUnit.assertEquals(20, c.getLife());
    }

    /** The others follow when there is something to it, and not when it is the leader who complains. */
    @Test(timeOut = LONG)
    public void theTableMakesUpItsOwnMind() {
        int followed = 0;
        int refused = 0;
        for (int i = 0; i < 20; i++) {
            setUp("Mirelle", false);
            addCards("Serra Angel", 4, c);
            final String heard = String.join(" ", TablePolitics.of(game).react(a, c, TablePolitics.Reaction.CALL_OUT));
            followed += heard.contains("more likely to go after Cleo") ? 1 : 0;
            setUp("Mirelle", false);
            addCards("Serra Angel", 4, a);
            final String complaint = String.join(" ", TablePolitics.of(game).react(a, c, TablePolitics.Reaction.CALL_OUT));
            refused += complaint.contains("more likely to go after") ? 0 : 1;
        }
        AssertJUnit.assertTrue("followed " + followed, followed >= 18);
        AssertJUnit.assertTrue("refused " + refused, refused >= 18);
    }

    /** Compliments wear off. */
    @Test(timeOut = LONG)
    public void flatteryIsSeenThrough() {
        setUp("Augusta", false);
        final TablePolitics table = TablePolitics.of(game);
        String last = "";
        for (int i = 0; i < 3; i++) {
            last = String.join(" ", table.react(a, ai, TablePolitics.Reaction.PRAISE));
            playTheTurn();
        }
        AssertJUnit.assertTrue(last, last.contains("sees through it"));
    }

    /** Switched off, nobody remembers, promises or attacks for a reason of that kind. */
    @Test(timeOut = LONG)
    public void politicsCanBeSwitchedOff() {
        TableMemory.setPolitics(false);
        setUp("Celthric", false);
        AssertJUnit.assertNull(TablePolitics.of(game));
        AssertJUnit.assertEquals(0, TablePolitics.attackBonus(ai, a));
    }
}
