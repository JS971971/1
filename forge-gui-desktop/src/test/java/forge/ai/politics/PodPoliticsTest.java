package forge.ai.politics;

import forge.ai.PodTest;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** What a deal is worth, and what is taken badly. */
public class PodPoliticsTest extends PodTest {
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

    private void truceWithAnna(final String character) {
        boolean yes = false;
        for (int i = 0; i < 60 && !yes; i++) {
            pod(character, false);
            yes = TablePolitics.of(game).ask(a, ai, TablePolitics.Request.TRUCE, null).yes();
        }
        AssertJUnit.assertTrue("a truce should be possible", yes);
    }

    private void resolves(final String spell, final Player by) {
        AssertJUnit.assertNotNull(TablePolitics.of(game)); // everybody sits down
        final Card card = addCardToZone(spell, by, ZoneType.Hand);
        final SpellAbility sa = card.getFirstSpellAbility();
        sa.setActivatingPlayer(by);
        game.getStack().addAndUnfreeze(sa);
        playUntilStackClear(game);
        game.getAction().checkStateEffects(true);
        playUntilPhase(game, PhaseType.END_OF_TURN);
    }

    @Test(timeOut = LONG)
    public void aTruceCoversTheCreaturesToo() {
        // from a real game: "a pleasure doing business", and then the best creature of the partner was taken in the same turn
        truceWithAnna("Sutlin");
        lands(ai, 3, "Plains");
        ready("Baneslayer Angel", a);
        ready("Serra Angel", b);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertTrue("a deal is a deal", onBattlefield("Baneslayer Angel"));
        AssertJUnit.assertFalse(onBattlefield("Serra Angel"));
    }

    @Test(timeOut = LONG)
    public void nothingIsStolenFromAPartner() {
        truceWithAnna("Sutlin");
        lands(ai, 5, "Island");
        ready("Baneslayer Angel", a);
        ready("Serra Angel", b);
        lands(ai, 2, "Island");
        inHand("Agent of Treachery");
        playTheTurn();
        AssertJUnit.assertEquals("a deal is a deal", a, findCardWithName(game, "Baneslayer Angel").getController());
    }

    @Test(timeOut = LONG)
    public void aTruceIsNotBrokenForTwoDamage() {
        // from a real game: "you believed me, that's adorable", for two damage; the answer was thirteen
        for (int i = 0; i < 80; i++) {
            truceWithAnna("Augusta");
            ready("Suntail Hawk", ai);
            ready("Suntail Hawk", ai);
            a.setLife(20, null);
            playTheTurn();
            AssertJUnit.assertEquals(20, a.getLife());
        }
    }

    @Test(timeOut = LONG)
    public void aBoardWipeIsTakenBadly() {
        // from a real game: two commanders and a board gone, and nobody at the table seemed to mind
        pod("Celthric", false);
        ready("Serra Angel", ai);
        ready("Hill Giant", ai);
        resolves("Plague Wind", a);
        AssertJUnit.assertFalse(onBattlefield("Serra Angel"));
        final String mood = TablePolitics.of(game).moodAbout(ai, a);
        AssertJUnit.assertTrue(mood, mood.contains("Serra Angel"));
    }

    @Test(timeOut = LONG)
    public void aWipeThatCostTheCasterMoreIsNoOffence() {
        pod("Celthric", false);
        ready("Hill Giant", ai);
        ready("Serra Angel", a);
        ready("Baneslayer Angel", a);
        resolves("Wrath of God", a);
        AssertJUnit.assertFalse(onBattlefield("Hill Giant"));
        final String mood = TablePolitics.of(game).moodAbout(ai, a);
        AssertJUnit.assertFalse(mood, mood.contains("Hill Giant"));
    }

    @Test(timeOut = LONG)
    public void theDeadDoNotPromiseRevenge() {
        // from a real game: life 5 > -8, "Your turn next, Celthric"
        for (int i = 0; i < 15; i++) {
            pod("Garrick", false);
            ai.setLife(10, null);
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, b);
            ready("Colossal Dreadmaw", b);
            ready("Colossal Dreadmaw", b);
            game.getAction().checkStateEffects(true);
            final TablePolitics table = TablePolitics.of(game);
            final int greetings = table.recentTalk().size();
            playUntilPhase(game, PhaseType.END_OF_TURN);
            AssertJUnit.assertTrue(ai.hasLost());
            for (final String line : table.recentTalk().subList(greetings, table.recentTalk().size())) {
                AssertJUnit.assertFalse(line, line.startsWith("Ai:"));
            }
        }
    }

    @Test(timeOut = LONG)
    public void theLeaderWithNothingUntappedIsAttacked() {
        // from a real game: ten of twelve attacks on the most harmless player, who had a point of life less, while the winner of the
        // game sat there with every creature tapped
        for (final String who : new String[]{"Augusta", "Garrick", "Mirelle", "Celthric", "Sutlin"}) {
            pod(who, false);
            ready("Craw Wurm", ai);
            ready("Craw Wurm", ai);
            ready("Grizzly Bears", a);
            a.setLife(38, null);
            for (int i = 0; i < 2; i++) {
                ready("Hill Giant", b).setTapped(true);
            }
            addCard("Gilded Lotus", b);
            ready("Grizzly Bears", c);
            playTheTurn();
            AssertJUnit.assertTrue(who + ": " + a.getLife() + " " + b.getLife() + " " + c.getLife(), b.getLife() < 40);
        }
    }

    @Test(timeOut = LONG)
    public void thePlayerInReachIsStillAttacked() {
        for (final String who : new String[]{"Augusta", "Garrick"}) {
            pod(who, false);
            ready("Craw Wurm", ai);
            ready("Craw Wurm", ai);
            ready("Grizzly Bears", a);
            a.setLife(5, null);
            for (int i = 0; i < 2; i++) {
                ready("Hill Giant", b).setTapped(true);
                ready("Hill Giant", c);
            }
            playTheTurn();
            AssertJUnit.assertTrue(who, a.hasLost());
        }
    }
}
