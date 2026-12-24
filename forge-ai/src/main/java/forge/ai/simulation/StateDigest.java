package forge.ai.simulation;

import com.google.common.collect.Multiset;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.card.CounterType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.zone.ZoneType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Everything about a position that a player would notice, one line per fact: two digests of the same game are equal when
 * nothing worth mentioning happened in between. Used to tell a play that does something from one that does not, whatever the
 * reason is (a static ability, a replacement effect, an illegal choice, nothing to find...).
 */
final class StateDigest {
    private StateDigest() {
    }

    /** @param spell a card whose moves between hand, stack, graveyard and exile are not news (the spell being judged), or null */
    static Set<String> of(final Game game, final Card spell) {
        return of(game, spell, -1);
    }

    /** @param play the id of the play being judged on the stack: that it leaves the stack is not news either */
    static Set<String> of(final Game game, final Card spell, final int play) {
        final Set<String> lines = new TreeSet<>();
        for (final Player p : game.getRegisteredPlayers()) {
            final String who = "P" + p.getId();
            lines.add(who + " in=" + p.isInGame() + " life=" + p.getLife() + " counters=" + counters(p.getCounters())
                    + " mana=" + p.getManaPool().totalMana() + " lands=" + p.getMaxLandPlays() + p.getMaxLandPlaysInfinite()
                    + " monarch=" + p.isMonarch() + p.hasInitiative() + p.hasBlessing() + " speed=" + p.getSpeed()
                    + " ring=" + p.getNumRingTemptedYou() + " kw=" + p.getKeywords().size() + " maxhand=" + p.getMaxHandSize()
                    + p.isUnlimitedHandSize() + " extraturns=" + game.getPhaseHandler().isPlayerNextTurn(p));
            for (final Map.Entry<Card, Integer> e : p.getCommanderDamage()) {
                lines.add(who + " commander " + e.getKey().getId() + "=" + e.getValue());
            }
            zone(lines, who, p, ZoneType.Hand, spell, true);
            zone(lines, who, p, ZoneType.Graveyard, spell, true);
            zone(lines, who, p, ZoneType.Exile, spell, true);
            zone(lines, who, p, ZoneType.Library, spell, false); // in order: a card put on top is something
            for (final Card c : p.getCardsIn(ZoneType.Command)) {
                lines.add(who + " command " + c.getId() + " " + c.getName() + counters(c.getCounters()));
            }
        }
        for (final Card c : game.getCardsIncludePhasingIn(ZoneType.Battlefield)) {
            lines.add(permanent(c));
        }
        for (final SpellAbilityStackInstance si : game.getStack()) {
            if (si.getId() != play) {
                lines.add("stack " + si.getId() + " " + si.getSpellAbility().getTargets());
            }
        }
        return lines;
    }

    private static void zone(final Set<String> lines, final String who, final Player p, final ZoneType zone, final Card spell,
                             final boolean sorted) {
        final List<Integer> ids = new ArrayList<>();
        final CardCollectionView cards = p.getCardsIn(zone);
        for (final Card c : cards) {
            if (spell == null || c.getId() != spell.getId()) {
                ids.add(c.getId());
            }
        }
        if (sorted) {
            Collections.sort(ids);
        }
        lines.add(who + " " + zone + " " + ids);
    }

    private static String permanent(final Card c) {
        final StringBuilder b = new StringBuilder("card ").append(c.getId()).append(' ').append(c.getName());
        b.append(" of P").append(c.getController().getId()).append(c.isTapped() ? " tapped" : "").append(c.isPhasedOut() ? " phased" : "")
                .append(c.isFaceDown() ? " facedown" : "").append(" state=").append(c.getCurrentStateName());
        b.append(' ').append(c.getType()).append(' ').append(c.getColor());
        if (c.isCreature()) {
            b.append(' ').append(c.getNetPower()).append('/').append(c.getNetToughness()).append(" dmg=").append(c.getDamage())
                    .append(" goad=").append(c.isGoaded()).append(" sus=").append(c.isSuspected()).append(" sick=").append(c.isSick());
        }
        b.append(' ').append(counters(c.getCounters())).append(" shields=").append(c.getShieldCount());
        final Set<String> keywords = new TreeSet<>();
        c.getKeywords().forEach(k -> keywords.add(k.getOriginal()));
        b.append(' ').append(keywords).append(' ').append(c.getHiddenExtrinsicKeywords());
        b.append(" on=").append(c.getEntityAttachedTo() == null ? "-" : c.getEntityAttachedTo().getId());
        b.append(" traits=").append(c.getSpellAbilities().size()).append(',').append(c.getTriggers().size()).append(',')
                .append(c.getStaticAbilities().size()).append(',').append(c.getReplacementEffects().size());
        b.append(" said=").append(c.getChosenType()).append(c.getNamedCard()).append(c.getImprintedCards().size()).append(" lvl=").append(c.getClassLevel()).append(c.isMonstrous());
        b.append(" doors=").append(c.getUnlockedRoomNames()).append(c.isSaddled()).append(c.isSolved()).append(c.isRenowned())
                .append(c.getChosenColors()).append(c.getChosenNumber()).append(c.getChosenPlayer());
        return b.toString();
    }

    private static Map<String, Integer> counters(final Multiset<CounterType> counters) {
        final Map<String, Integer> out = new TreeMap<>();
        for (final Multiset.Entry<CounterType> e : counters.entrySet()) {
            out.put(e.getElement().getName(), e.getCount());
        }
        return out;
    }
}
