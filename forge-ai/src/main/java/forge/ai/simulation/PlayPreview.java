package forge.ai.simulation;

import forge.util.AITimeoutTracker;
import forge.game.Game;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.util.MyRandom;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Tries a play on a copy of the game before the AI commits to it, and says so when it would do nothing at all.
 * <p>
 * The card logic knows what a card usually does, not what the table makes of it: gaining life under Sulfuric Vortex,
 * reanimation with Grafdigger's Cage in play, an evoked Mulldrifter with Torpor Orb around, a burn spell at a player who has
 * Worship. Teaching each card about each of those is hopeless. The rules engine knows them all, so it is asked: the play is
 * made on the copy, the stack resolves, and when the table looks the same as right after the costs were paid, the play was
 * a waste of a card. A person at the table would see that coming.
 * <p>
 * The same goes for a play that only costs the AI something (life gain with Tainted Remedy in play).
 * <p>
 * This is deliberately about plays that nobody would make, not about a play being weak: weighing plays is the job of the card logic and
 * the rollouts, and a bad judgement is a fair mistake. Effects that cannot be seen in the position (looking at cards, a fog,
 * a coin flip that may fail) are left alone.
 */
public final class PlayPreview {
    /** What these do does not show in the position, or depends on luck or on a later moment. */
    private static final Set<ApiType> NOT_VISIBLE = EnumSet.of(ApiType.AddPhase, ApiType.AddTurn, ApiType.BecomesBlocked, ApiType.BidLife,
            ApiType.Block, ApiType.Camouflage, ApiType.ChangeCombatants, ApiType.ChaosEnsues, ApiType.Clash, ApiType.ControlPlayer,
            ApiType.ControlSpell, ApiType.CopySpellAbility, ApiType.DayTime, ApiType.DelayedTrigger, ApiType.Dig, ApiType.DigMultiple,
            ApiType.DigUntil, ApiType.EndCombatPhase, ApiType.EndTurn, ApiType.FlipCoin, ApiType.FlipOntoBattlefield, ApiType.Fog,
            ApiType.Goad, ApiType.LookAt, ApiType.MustBlock, ApiType.NameCard, ApiType.PeekAndReveal, ApiType.Planeswalk,
            ApiType.Play, ApiType.PreventDamage, ApiType.RearrangeTopOfLibrary, ApiType.Regenerate, ApiType.Regeneration,
            ApiType.RemoveFromCombat, ApiType.ReplaceDamage, ApiType.RestartGame, ApiType.Reveal, ApiType.RevealHand,
            ApiType.ReverseTurnOrder, ApiType.RollDice, ApiType.RollPlanarDice, ApiType.RunChaos, ApiType.Scry, ApiType.Shuffle,
            ApiType.SkipPhase, ApiType.SkipTurn, ApiType.StoreSVar, ApiType.Subgame, ApiType.Surveil, ApiType.SwitchBlock,
            ApiType.TwoPiles, ApiType.MultiplePiles, ApiType.VillainousChoice, ApiType.Vote);

    private PlayPreview() {
    }

    /** @return why the play is a waste, or null when it does something (or cannot be tried) */
    public static String problem(final Player ai, final SpellAbility sa) {
        if (ai == null || sa == null || sa.isLandAbility() || sa.isManaAbility() || sa.getHostCard() == null) {
            return null;
        }
        final Game game = ai.getGame();
        if (game.isSimulationCopy() || game.isGameOver()) {
            return null;
        }
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != null && NOT_VISIBLE.contains(part.getApi())) {
                return null;
            }
        }
        if (sa.isPwAbility() && ActivationGuard.gainsLoyalty(sa)) {
            return null; // the loyalty is worth it
        }
        final Random saved = MyRandom.getRandom();
        try {
            MyRandom.setRandom(new Random(game.getTimestamp() * 31 + sa.getHostCard().getId()));
            return tryOut(ai, sa, game);
        } catch (final AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            VetoLog.note(ai, "preview-failed | " + sa.getHostCard().getName() + " | " + e);
            return null; // a safety net only: a play that cannot be copied is not judged
        } finally {
            MyRandom.setRandom(saved);
        }
    }

    private static String tryOut(final Player ai, final SpellAbility sa, final Game game) {
        final boolean responding = !game.getStack().isEmpty();
        final GameSimulator sim = GameSimulator.forRollout(game, ai, responding);
        final Game copy = sim.getSimulatedGameState();
        final Player simAi = sim.getSimulatedAiPlayer();
        final int below = copy.getStack().size();
        if (!sim.applySpellAbility(sa, false) || copy.getStack().size() <= below) {
            VetoLog.note(ai, "preview-not-possible | " + sa.getHostCard().getName());
            return null;
        }
        // the cost is paid: what counts is what the play brings from here on
        final Card spell = sa.isSpell() ? copy.getStack().peek().getSourceCard() : null;
        final int played = copy.getStack().peek().getId();
        final Set<String> before = StateDigest.of(copy, spell, played);
        final Holdings mineBefore = new Holdings(simAi, spell);
        final List<Holdings> theirsBefore = holdings(simAi);
        final Player opponent = simAi.getWeakestOpponent();
        if (opponent == null) {
            return null;
        }
        if (responding) {
            GameSimulator.resolveOwnTop(copy, simAi, opponent);
        } else {
            GameSimulator.resolveStack(copy, opponent);
        }
        if (copy.isGameOver() || !simAi.isInGame()) {
            return simAi.isInGame() || simAi.hasWon() ? null : "loses-the-game";
        }
        final Set<String> after = StateDigest.of(copy, spell, played);
        if (after.equals(before)) {
            return "does-nothing";
        }
        if (Boolean.getBoolean("flatmc.trace")) {
            final Set<String> gone = new java.util.TreeSet<>(before);
            gone.removeAll(after);
            final Set<String> come = new java.util.TreeSet<>(after);
            come.removeAll(before);
            System.err.println("[preview] " + sa.getHostCard() + "\n  - " + gone + "\n  + " + come);
        }
        // In answer to something, or in combat, losing a card can be the point (a flicker, a sacrifice): not judged there.
        if (!responding && !game.getPhaseHandler().inCombat() && !searchesLibrary(sa)
                && !TrialPlay.hasRulesOfItsOwn(sa) && onlyCosts(before, after, mineBefore, new Holdings(simAi, spell), theirsBefore, holdings(simAi))) {
            return "only-hurts-itself";
        }
        return null;
    }

    /** A search that puts the card on top of the library (Vampiric Tutor): the gain is in which card it is. */
    static boolean searchesLibrary(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() == ApiType.ChangeZone && part.getParamOrDefault("Origin", "").contains("Library")) {
                return true;
            }
        }
        return false;
    }

    private static List<Holdings> holdings(final Player simAi) {
        final List<Holdings> out = new ArrayList<>();
        for (final Player opp : simAi.getOpponents()) {
            out.add(new Holdings(opp, null));
        }
        return out;
    }

    /** What a player has, in the few numbers everybody at the table keeps an eye on. */
    private static final class Holdings {
        private final int life;
        private final Set<Integer> hand = new HashSet<>();
        private final int library;
        private final int graveyard;
        private final int mana;
        private final int effects;
        private final int poison;
        private final Set<Integer> permanents = new HashSet<>();

        /** @param spell the spell being judged: that it ends up in the graveyard is no gain */
        private Holdings(final Player p, final Card spell) {
            life = p.getLife();
            p.getCardsIn(ZoneType.Hand).forEach(c -> hand.add(c.getId()));
            library = p.getCardsIn(ZoneType.Library).size();
            graveyard = (int) p.getCardsIn(ZoneType.Graveyard).stream().filter(c -> spell == null || c.getId() != spell.getId()).count();
            mana = p.getManaPool().totalMana();
            effects = p.getCardsIn(ZoneType.Command).size();
            poison = p.getPoisonCounters();
            p.getCardsIn(ZoneType.Battlefield).forEach(c -> permanents.add(c.getId()));
        }
    }

    /**
     * Nobody would make this play: the AI has nothing it did not have before and no opponent has lost anything (life gain
     * with Tainted Remedy in play, cards drawn into a Notion Thief). Anything that is not plain to see, such as a creature
     * that changed, cards on the way to another zone or an effect that lasts, counts in favour of the play.
     */
    private static boolean onlyCosts(final Set<String> before, final Set<String> after, final Holdings mine, final Holdings mineNow,
                                     final List<Holdings> theirs, final List<Holdings> theirsNow) {
        if (mineNow.life > mine.life || !mine.hand.containsAll(mineNow.hand) || mineNow.library != mine.library || mineNow.graveyard > mine.graveyard
                || mineNow.mana > mine.mana || mineNow.effects != mine.effects || !mine.permanents.containsAll(mineNow.permanents)
                || theirs.size() != theirsNow.size()) {
            return false;
        }
        for (int i = 0; i < theirs.size(); i++) {
            final Holdings t = theirs.get(i);
            final Holdings n = theirsNow.get(i);
            if (n.life < t.life || !n.hand.containsAll(t.hand) || n.library < t.library && n.hand.size() == t.hand.size() || n.graveyard != t.graveyard || n.effects != t.effects
                    || n.poison > t.poison || !n.permanents.containsAll(t.permanents)) {
                return false;
            }
        }
        // a permanent that is still there but different (tapped, bigger, enchanted, someone else's) is for the card logic to weigh
        for (final String line : after) {
            if (line.startsWith("card ") && !before.contains(line)) {
                final String id = line.substring(0, line.indexOf(' ', 5) + 1);
                if (before.stream().anyMatch(l -> l.startsWith(id))) {
                    return false;
                }
            } else if (line.startsWith("stack ") && !before.contains(line)) {
                return false;
            }
        }
        return true;
    }
}
