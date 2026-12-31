package forge.ai;

import org.testng.Assert;
import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.ability.AbilityKey;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.cost.CostPartWithList;
import forge.game.cost.CostSacrifice;
import forge.game.cost.PaymentDecision;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/** What copied games and old spells may keep alive: on a phone a few forgotten games fill the memory. */
public class GameCopyMemoryTest extends AITest {

    @Test
    public void copiesDoNotShareWhatAReplacementEffectRemembers() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final Card bear = addCard("Runeclaw Bear", p);
        final SpellAbility sa = bear.getFirstSpellAbility();
        sa.setReplacingObject(AbilityKey.Card, bear);
        final SpellAbility copy = sa.copy(bear, true);
        Assert.assertSame(copy.getReplacingObject(AbilityKey.Card), bear);
        copy.setReplacingObject(AbilityKey.Card, "something else");
        Assert.assertSame(sa.getReplacingObject(AbilityKey.Card), bear, "a copy wrote into the original");
    }

    @Test
    public void aPermanentForgetsTheBoardItWasCastOnWhenTheTurnEnds() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        addCards("Forest", 2, p);
        final Card bear = addCardToZone("Runeclaw Bear", p, ZoneType.Hand);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        game.getAction().checkStateEffects(true);
        final SpellAbility cast = bear.getFirstSpellAbility();
        cast.setActivatingPlayer(p);
        cast.setLastStateBattlefield(new CardCollection(p.getCardsIn(ZoneType.Battlefield)));
        bear.setCastSA(cast);
        Assert.assertEquals(cast.getLastStateBattlefield().size(), 2);
        game.onCleanupPhase();
        Assert.assertTrue(cast.getLastStateBattlefield().isEmpty());
        Assert.assertSame(bear.getCastSA(), cast, "it was still cast");
    }

    @Test
    public void aCopiedCostHasListsOfItsOwnAndAPaidOneForgetsTheBoard() {
        final Game game = initAndCreateGame();
        final Player p = game.getPlayers().get(1);
        final Card seer = addCard("Viscera Seer", p);
        final Card bear = addCard("Runeclaw Bear", p);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p);
        game.getAction().checkStateEffects(true);
        final SpellAbility scry = seer.getSpellAbilities().stream().filter(SpellAbility::isActivatedAbility).findFirst().orElseThrow();
        scry.setActivatingPlayer(p);
        final CostPartWithList cost = scry.getPayCosts().getCostPartByType(CostSacrifice.class);
        final CostPartWithList copy = (CostPartWithList) cost.copy();
        copy.payAsDecided(p, PaymentDecision.card(bear), scry, false);
        Assert.assertTrue(p.getCardsIn(ZoneType.Graveyard).anyMatch(c -> c.getName().equals("Runeclaw Bear")));
        Assert.assertEquals(copy.getLKIList().size(), 1);
        Assert.assertTrue(cost.getLKIList().isEmpty(), "paying a copy changed the original");
    }
}
