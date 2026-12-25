package forge.ai;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * What the AI does with a board that changes the rules, and with cards it has no logic for: the play is tried on a copy of
 * the game first (AttackPreview, PlayPreview, TrialPlay).
 */
public class AiBoardAwarenessTest extends AITest {
    private static final long LONG = 120000;

    private Game game;
    private Player ai;
    private Player opp;

    /** The AI in its first main phase with three of every basic land, against an opponent with nothing yet. */
    private void setUp(final boolean flatMonteCarlo) {
        game = initAndCreateGame();
        game.AI_FLAT_MONTE_CARLO = flatMonteCarlo;
        opp = game.getPlayers().get(0);
        ai = game.getPlayers().get(1);
        for (final String land : new String[]{"Plains", "Island", "Swamp", "Mountain", "Forest"}) {
            addCards(land, 3, ai);
        }
        fillLibrary(ai, 20);
        fillLibrary(opp, 20);
    }

    private Card ready(final String name, final Player p) {
        final Card c = addCard(name, p);
        c.setSickness(false);
        return c;
    }

    /** By name: a card that changed zones is a new object. */
    private boolean onBattlefield(final String name) {
        return game.getCardsIn(ZoneType.Battlefield).stream().anyMatch(c -> c.getName().equals(name));
    }

    private void playTheTurn() {
        game.getAction().checkStateEffects(true);
        playUntilPhase(game, PhaseType.END_OF_TURN);
    }

    @Test(timeOut = LONG)
    public void aPlaneswalkerThatCannotDieIsNotAttacked() {
        setUp(false);
        ready("Serra Angel", ai);
        addCard("Sanctum Lurker", opp).setTapped(true); // its planeswalkers stay in play with no loyalty
        final Card walker = addCard("Jace Beleren", opp);
        walker.setCounters(CounterEnumType.LOYALTY, 3);
        final int life = opp.getLife();
        playTheTurn();
        AssertJUnit.assertEquals("the planeswalker was attacked for nothing", 3, walker.getCurrentLoyalty());
        AssertJUnit.assertEquals("the angel should have attacked the player", life - 4, opp.getLife());
    }

    @Test(timeOut = LONG)
    public void aPlaneswalkerThatCanDieIsStillATarget() {
        setUp(false);
        ready("Serra Angel", ai);
        final Card walker = addCard("Jace Beleren", opp);
        walker.setCounters(CounterEnumType.LOYALTY, 3);
        playTheTurn();
        AssertJUnit.assertFalse("Jace should have been attacked", walker.isInPlay());
    }

    @Test(timeOut = LONG)
    public void lifeIsNotGainedWhenNobodyCanGainLife() {
        setUp(false);
        addCard("Sulfuric Vortex", opp);
        final Card salve = addCardToZone("Sacred Nectar", ai, ZoneType.Hand);
        ai.setLife(9, null);
        playTheTurn();
        AssertJUnit.assertTrue("Sacred Nectar does nothing here", salve.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void aCardWithoutLogicIsPlayedWhenItHelps() {
        setUp(false);
        addCard("Hill Giant", opp);
        addCard("Serra Angel", opp);
        addCard("Colossal Dreadmaw", opp);
        final Card brawl = addCardToZone("Alpha Brawl", ai, ZoneType.Hand); // AI:RemoveDeck:All
        playTheTurn();
        AssertJUnit.assertFalse("Alpha Brawl kills everything they have", brawl.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void aCardThatLosesTheGameNextTurnIsKept() {
        setUp(false);
        final Card fortune = addCardToZone("Final Fortune", ai, ZoneType.Hand);
        playTheTurn();
        AssertJUnit.assertTrue("Final Fortune loses the game", fortune.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void aCardThatOnlyHurtsItsOwnerIsKept() {
        setUp(false);
        ai.setLife(17, null);
        final Card soil = addCardToZone("Acidic Soil", ai, ZoneType.Hand); // damage for every land: fifteen to the AI
        playTheTurn();
        AssertJUnit.assertTrue("Acidic Soil would nearly kill the AI", soil.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void aManaRockIsNotTradedForACardEarlyOn() {
        game = initAndCreateGame();
        game.AI_FLAT_MONTE_CARLO = false;
        opp = game.getPlayers().get(0);
        ai = game.getPlayers().get(1);
        addCards("Swamp", 3, ai);
        fillLibrary(ai, 20);
        fillLibrary(opp, 20);
        addCardToZone("Colossal Dreadmaw", ai, ZoneType.Hand);
        final Card sphere = addCard("Commander's Sphere", ai);
        playTheTurn();
        AssertJUnit.assertTrue("the Sphere is worth more in play with three lands", sphere.isInPlay());
    }

    // ---- plays from a real pod game that a person would not have made ----------------------------------------------------

    @Test(timeOut = LONG)
    public void aLandfallCreatureIsCastBeforeTheLand() {
        setUp(true);
        addCardToZone("Admonition Angel", ai, ZoneType.Hand);
        addCards("Plains", 3, ai);
        addCardToZone("Plains", ai, ZoneType.Hand);
        addCard("Colossal Dreadmaw", opp);
        playTheTurn();
        AssertJUnit.assertTrue("the angel should have been cast", onBattlefield("Admonition Angel"));
        AssertJUnit.assertFalse("the land comes after the angel and exiles their best creature", onBattlefield("Colossal Dreadmaw"));
    }

    @Test(timeOut = LONG)
    public void reclamationSageTakesTheEnchantment() {
        setUp(false);
        addCardToZone("Reclamation Sage", ai, ZoneType.Hand);
        addCard("Automated Artificer", opp);
        addCard("Hallowed Haunting", opp);
        playTheTurn();
        AssertJUnit.assertTrue("a 1/3 is not worth the Sage", onBattlefield("Automated Artificer"));
        AssertJUnit.assertFalse("Hallowed Haunting is", onBattlefield("Hallowed Haunting"));
    }

    @Test(timeOut = LONG)
    public void aTrickIsKeptWhenTheDamageIsPrevented() {
        setUp(true);
        final Card tusker = ready("Colossal Dreadmaw", ai);
        final Card growth = addCardToZone("Giant Growth", ai, ZoneType.Hand);
        // nothing that attacks this player deals damage to them
        addCard("Glacial Chasm", opp);
        playTheTurn();
        AssertJUnit.assertTrue("Giant Growth does nothing for " + tusker, growth.isInZone(ZoneType.Hand));
    }

    @Test(timeOut = LONG)
    public void copiesRememberWhatDiedThisTurn() {
        setUp(false);
        final Card reward = addCardToZone("Faith's Reward", ai, ZoneType.Hand);
        final Card old = addCardToZone("Serra Angel", ai, ZoneType.Graveyard);
        old.setTurnInZone(-1);
        final Card bears = addCard("Grizzly Bears", ai);
        game.getAction().checkStateEffects(true);
        game.getAction().moveToGraveyard(bears, null);
        final forge.ai.simulation.GameCopier copier = new forge.ai.simulation.GameCopier(game);
        final Game copy = copier.makeCopy();
        final Card copiedReward = (Card) copier.find(reward);
        final java.util.List<Card> back = forge.game.ability.AbilityUtils.getDefinedCards(copiedReward,
                copiedReward.getFirstSpellAbility().getParam("Defined"), copiedReward.getFirstSpellAbility());
        AssertJUnit.assertNotNull(copy);
        AssertJUnit.assertEquals("only what died this turn comes back", 1, back.size());
        AssertJUnit.assertEquals("Grizzly Bears", back.get(0).getName());
    }

    @Test(timeOut = LONG)
    public void fireblastIsCastForTheWin() {
        setUp(false);
        addCardToZone("Fireblast", ai, ZoneType.Hand);
        opp.setLife(4, null);
        for (final Card land : ai.getLandsInPlay()) {
            land.setTapped(!land.getName().equals("Mountain"));
        }
        playTheTurn();
        AssertJUnit.assertTrue("two Mountains for the game", game.isGameOver() && ai.hasWon());
    }
}
