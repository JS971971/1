package forge.ai;

import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** What removal is spent on at a table of four, and when. */
public class PodRemovalTest extends PodTest {
    /** Makes a creature somebody's commander that has been cast from the command zone once. */
    private static Card commander(final Card c, final Player p) {
        c.setCommander(true);
        p.addCommander(c);
        p.incCommanderCast(c);
        return c;
    }

    // ---- commanders come back

    @Test(timeOut = LONG)
    public void removalGoesToTheCreatureThatStaysGone() {
        // from a real game: Banishing Light on the 3/3 commander, next to the 6/6 that made the army; she was back a turn later
        pod("Pod Balanced", false);
        lands(ai, 3, "Plains");
        lands(b, 8, "Mountain");
        commander(ready("Baneslayer Angel", b), b);
        ready("Serra Angel", b);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertFalse("the real card is exiled", onBattlefield("Serra Angel"));
        AssertJUnit.assertTrue("the commander would be back next turn", onBattlefield("Baneslayer Angel"));
    }

    @Test(timeOut = LONG)
    public void removalHitsTheCommanderWhenItCannotComeBack() {
        pod("Pod Balanced", false);
        lands(ai, 3, "Plains");
        lands(b, 1, "Mountain");
        commander(ready("Baneslayer Angel", b), b);
        ready("Serra Angel", b);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertTrue(onBattlefield("Serra Angel"));
        AssertJUnit.assertFalse("one land: it is gone for the game", onBattlefield("Baneslayer Angel"));
    }

    @Test(timeOut = LONG)
    public void removalHitsTheCommanderThatIsAboutToKill() {
        pod("Pod Balanced", false);
        lands(ai, 3, "Plains");
        lands(b, 8, "Mountain");
        final Card angel = commander(ready("Baneslayer Angel", b), b);
        ready("Serra Angel", b);
        ai.addCommanderDamage(angel, 15);
        inHand("Banishing Light");
        playTheTurn();
        AssertJUnit.assertFalse("two more hits are lethal", onBattlefield("Baneslayer Angel"));
    }

    // ---- somebody who dies this turn

    @Test(timeOut = LONG)
    public void removalIsNotSpentOnAPlayerWhoDiesThisTurn() {
        // from a real game: two removal spells on a player at three life, then the kill, and nothing left for the last opponent
        pod("Pod Balanced", false);
        lands(ai, 4, "Forest");
        for (int i = 0; i < 3; i++) {
            ready("Suntail Hawk", ai);
        }
        b.setLife(3, null);
        addCard("Glorious Anthem", c);
        addCard("Gilded Lotus", b);
        inHand("Naturalize");
        playTheTurn();
        AssertJUnit.assertTrue("the birds are enough", b.hasLost());
        AssertJUnit.assertFalse("and the spell is for somebody who is still there", onBattlefield("Glorious Anthem"));
    }

    @Test(timeOut = LONG)
    public void removalWaitsWhenOnlyTheDyingPlayerHasSomething() {
        pod("Pod Balanced", false);
        lands(ai, 4, "Forest");
        for (int i = 0; i < 3; i++) {
            ready("Suntail Hawk", ai);
        }
        b.setLife(3, null);
        addCard("Gilded Lotus", b);
        final Card spell = inHand("Naturalize");
        playTheTurn();
        AssertJUnit.assertTrue(b.hasLost());
        AssertJUnit.assertTrue("nothing to use it on", spell.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void theSearchKeepsItToo() {
        pod("Pod Balanced", true);
        lands(ai, 4, "Forest");
        for (int i = 0; i < 3; i++) {
            ready("Suntail Hawk", ai);
        }
        b.setLife(3, null);
        addCard("Gilded Lotus", b);
        final Card spell = inHand("Naturalize");
        playTheTurn();
        AssertJUnit.assertTrue(b.hasLost());
        AssertJUnit.assertTrue("nothing to use it on", spell.isInZone(ZoneType.Hand));
    }

    // ---- what a cheap instant is kept for

    /** Everybody plays one turn, the AI first, ten times over: some of the choices are left to chance. */
    private int castsInTenRounds(final boolean search, final String spell, final String land, final String threat) {
        return castsInTenRounds(search, spell, land, land, threat);
    }

    private int castsInTenRounds(final boolean search, final String spell, final String land, final String other, final String threat) {
        int cast = 0;
        for (int i = 0; i < (search ? 3 : 10); i++) {
            pod("Pod Balanced", search);
            lands(ai, 3, land, other);
            ready(threat, b);
            final Card card = inHand(spell);
            game.getAction().checkStateEffects(true);
            for (int turn = 0; turn < 4; turn++) {
                playUntilPhase(game, PhaseType.END_OF_TURN);
                playUntilPhase(game, PhaseType.UPKEEP);
            }
            if (!card.isInZone(ZoneType.Hand)) {
                cast++;
            }
        }
        return cast;
    }

    @Test(timeOut = LONG)
    public void theFirstSmallCreatureIsNotWorthThePath() {
        // from a real game: Path to Exile in the own end step, on a 2/2 with everybody at 40
        AssertJUnit.assertEquals(0, castsInTenRounds(false, "Path to Exile", "Plains", "Runeclaw Bear"));
        AssertJUnit.assertEquals(0, castsInTenRounds(false, "Doom Blade", "Swamp", "Hill Giant"));
    }

    @Test(timeOut = LONG)
    public void theSearchKeepsThePathAsWell() {
        AssertJUnit.assertEquals(0, castsInTenRounds(true, "Doom Blade", "Swamp", "Hill Giant"));
    }

    @Test(timeOut = LONG)
    public void aRealThreatIsStillAnswered() {
        AssertJUnit.assertTrue(castsInTenRounds(false, "Path to Exile", "Plains", "Baneslayer Angel") >= 9);
    }

    // ---- stealing

    @Test(timeOut = LONG)
    public void theBestThingIsStolenWhateverItsType() {
        // from a real game: a 0/1 insect under a Darksteel Mutation was taken, next to a Sol Ring and a Chaos Wand
        pod("Pod Balanced", false);
        lands(ai, 7, "Island");
        final Card bug = ready("Craw Wurm", b);
        addCard("Darksteel Mutation", a).attachToEntity(bug, null);
        addCard("Gilded Lotus", b);
        inHand("Agent of Treachery");
        playTheTurn();
        AssertJUnit.assertEquals(ai, findCardWithName(game, "Gilded Lotus").getController());
    }

    private SpellAbility aimed(final String spell, final Card target) {
        final SpellAbility sa = inHand(spell).getFirstSpellAbility();
        sa.setActivatingPlayer(ai);
        sa.getTargets().add(target);
        return sa;
    }

    @Test(timeOut = LONG)
    public void aDrawTriggerIsNoReasonToShoot() {
        // from a real game: a 2/2 shot with its own "draw a card" on the stack, and the card was drawn all the same
        pod("Pod Balanced", false);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, b);
        final Card selkie = ready("Wistful Selkie", b);
        final SpellAbility draw = selkie.getTriggers().getFirst().ensureAbility().copy(b);
        game.getStack().addAndUnfreeze(draw);
        AssertJUnit.assertFalse(game.getStack().isEmpty());
        AssertJUnit.assertTrue("it can wait", RemovalPatience.keepIt(ai, aimed("Doom Blade", selkie), selkie));
    }

    @Test(timeOut = LONG)
    public void whatGrowsIsShotWhileItIsSmall() {
        // from a real game: the Blast in hand for 33 turns, next to a 4/4 that doubles its counters and came back as a 14/14
        pod("Pod Balanced", false);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, b);
        final Card entity = ready("Ageless Entity", b);
        final Card plain = ready("Rumbling Baloth", b);
        AssertJUnit.assertFalse(RemovalPatience.keepIt(ai, aimed("Bituminous Blast", entity), entity));
        AssertJUnit.assertTrue("a plain 4/4 can wait", RemovalPatience.keepIt(ai, aimed("Doom Blade", plain), plain));
    }

    @Test(timeOut = LONG)
    public void theBigTramplerIsNotOverlookedForTheFlyers() {
        // from a real game: Curse of the Swine for X = 2 on a 5/5 and a 3/3 flyer, dead to the 27/27 with trample
        for (final String spell : new String[]{"Curse of the Swine", "Angelic Purge"}) {
            pod("Pod Balanced", false);
            ai.setLife(4, null);
            lands(ai, 5, "Island", "Plains");
            ready("Wall of Stone", ai);
            ready("Wind Drake", b);
            ready("Air Elemental", b);
            final Card big = ready("Colossal Dreadmaw", b);
            big.setCounters(CounterEnumType.P1P1, 20);
            inHand(spell);
            playTheTurn();
            AssertJUnit.assertFalse(spell, onBattlefield("Colossal Dreadmaw"));
        }
    }
}
