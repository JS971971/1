package forge.ai;

import forge.ai.politics.TablePolitics;
import forge.ai.simulation.TableView;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.card.CounterEnumType;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import java.util.Map;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * One answer to "is this board wipe any good?" for a table of several opponents, whatever the wipe does: destroy, damage,
 * -X/-X, sacrifice or bounce. It adds up what everybody loses, the way a person at the table does: a wipe is for the player
 * who is behind, or about to be run over. The rules for duels look at one opponent, which at a table is whoever sits next.
 * <p>
 * Creatures of the AI's own that go down with the rest attack first, since they have nothing to lose any more; see
 * {@link #isDoomed}.
 */
public final class WipeJudge {
    /** What the card itself is worth: a wipe has to trade for more than one real creature. */
    private static final int CARD = 130;
    /** The AI's own things count for more: what it has is its plan, what an opponent has may never come its way. */
    private static final double OWN_WEIGHT = 1.3;
    /** What is left of a vanilla creature's evaluation that says nothing about how good it is. */
    private static final int CREATURE_BASE = 100;

    private WipeJudge() {
    }

    /** What everybody loses. */
    public record Toll(CardCollection mine, CardCollection theirs, double loss, double gain) {
        public double net() {
            return gain - OWN_WEIGHT * loss;
        }
    }

    /** Whether this is a table, and a question for this class: an effect on the whole board, not on one player's. */
    public static boolean applies(final Player ai, final SpellAbility sa) {
        return TableView.isMultiplayer(ai) && !sa.usesTargeting();
    }

    static boolean isWipeApi(final SpellAbility a) {
        if (a.getApi() == null) {
            return false;
        }
        switch (a.getApi()) {
            case DestroyAll:
            case DamageAll:
            case SacrificeAll:
                return a.hasParam("ValidCards");
            case PumpAll:
                return shrinks(a);
            case ChangeZoneAll:
                return "Battlefield".equals(a.getParam("Origin")) && !"Battlefield".equals(a.getParam("Destination"))
                        && a.hasParam("ChangeType");
            default:
                return false;
        }
    }

    /** -X/-X for everybody, whether the card script says that it is a curse or not. */
    public static boolean shrinks(final SpellAbility a) {
        return a.getApi() == ApiType.PumpAll && a.hasParam("ValidCards") && a.getParamOrDefault("NumDef", "").startsWith("-");
    }

    /** The part of a spell or ability that wipes the board, or null. */
    public static SpellAbility wipePart(final SpellAbility sa) {
        for (SpellAbility a = sa; a != null; a = a.getSubAbility()) {
            if (!a.usesTargeting() && isWipeApi(a)) {
                return a;
            }
        }
        return null;
    }

    /** Who goes, for the amount of damage or -X/-X given (ignored by the others). */
    private static Predicate<Card> goes(final SpellAbility part, final int amount) {
        final Card host = part.getHostCard();
        switch (part.getApi()) {
            case DamageAll:
                return c -> c.isCreature() && !c.hasKeyword(Keyword.INDESTRUCTIBLE) && c.getCounters(CounterEnumType.SHIELD) == 0
                        && ComputerUtilCombat.predictDamageTo(c, amount, host, false) >= ComputerUtilCombat.getDamageToKill(c, false);
            case PumpAll:
                return c -> c.isCreature() && (c.getNetToughness() <= amount
                        || !c.hasKeyword(Keyword.INDESTRUCTIBLE) && ComputerUtilCombat.getDamageToKill(c, false) <= amount);
            case DestroyAll:
                return c -> !c.hasKeyword(Keyword.INDESTRUCTIBLE) && c.getCounters(CounterEnumType.SHIELD) == 0;
            default:
                return c -> true;
        }
    }

    /** The number the effect works with, 0 when it has none. An X that is still to be paid has to be set before. */
    private static int amountOf(final SpellAbility part) {
        final String param = part.getApi() == ApiType.DamageAll ? part.getParam("NumDmg")
                : part.getApi() == ApiType.PumpAll ? part.getParam("NumDef") : null;
        return param == null ? 0 : Math.abs(AbilityUtils.calculateAmount(part.getHostCard(), param, part));
    }

    public static Toll toll(final Player ai, final SpellAbility part) {
        return toll(ai, part, amountOf(part));
    }

    public static Toll toll(final Player ai, final SpellAbility part, final int amount) {
        final Card host = part.getHostCard();
        final Game game = ai.getGame();
        final String valid = part.getParam(part.getApi() == ApiType.ChangeZoneAll ? "ChangeType" : "ValidCards");
        final Predicate<Card> goes = goes(part, amount);
        final CardCollection mine = new CardCollection();
        final CardCollection theirs = new CardCollection();
        // "Sacrifice those tokens at the end of the turn" is a SacrificeAll as well, with certain cards instead of a kind of card
        final Iterable<Card> hit = valid != null || !part.hasParam("Defined")
                ? CardLists.getValidCards(game.getCardsIn(ZoneType.Battlefield), valid == null ? "Permanent" : valid, ai, host, part)
                : CardLists.filter(AbilityUtils.getDefinedCards(host, part.getParam("Defined"), part), Card::isInPlay);
        for (final Card c : hit) {
            if (c.isPhasedOut() || !goes.test(c)) {
                continue;
            }
            if (c.getController().isOpponentOf(ai)) {
                if (!ComputerUtilCard.isHarmlessCreature(ai, c)) {
                    theirs.add(c);
                }
            } else {
                mine.add(c);
            }
        }
        final double back = share(part);
        double loss = 0;
        for (final Card c : mine) {
            loss += c.hasSVar("SacMe") ? 0 : worth(c, back);
        }
        // Everybody is hit, but a table is not one opponent three times as big: half of it is what the player who loses
        // the most loses, half is what they lose on average.
        final Map<Integer, Integer> attention = TablePolitics.attention(ai);
        final Player leader = TableView.leader(ai);
        double most = 0;
        double sum = 0;
        for (final Player opp : ai.getOpponents()) {
            double lost = 0;
            for (final Card c : theirs) {
                if (c.getController() == opp) {
                    lost += worth(c, back);
                }
            }
            lost *= attention.getOrDefault(opp.getId(), 100) / 100.0 * (opp == leader ? 1.15 : 1);
            most = Math.max(most, lost);
            sum += lost;
        }
        return new Toll(mine, theirs, loss, 0.6 * most + 0.6 * sum / Math.max(1, ai.getOpponents().size()));
    }

    /** How much of a card's worth is gone for good: a creature back in hand is only a turn lost, unless it was a token. */
    private static double share(final SpellAbility part) {
        return part.getApi() == ApiType.ChangeZoneAll && "Hand".equals(part.getParam("Destination")) ? 0.4 : 1;
    }

    private static double worth(final Card c, final double share) {
        double w;
        if (c.isCreature()) {
            w = Math.max(10, ComputerUtilCard.evaluateCreature(c) - CREATURE_BASE);
        } else if (c.isLand()) {
            w = 45;
        } else {
            w = 20 + 25 * c.getCMC() + (c.isPlaneswalker() ? 10 * c.getCurrentLoyalty() : 0);
        }
        if (c.isToken()) {
            return w;
        }
        w += 20; // a card
        if (c.isCommander()) {
            w *= 0.75; // it can be cast again
        }
        return w * share;
    }

    /** How close the AI is to being run over: 2 = dead to the next attack, 1 = it would cost most of its life, 0 = neither. */
    private static int danger(final Player ai) {
        final Combat now = ai.getGame().getCombat();
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (now != null && !ph.isPlayerTurn(ai) && ph.getPhase().isBefore(PhaseType.COMBAT_DAMAGE)) {
            return ComputerUtilCombat.lifeInSeriousDanger(ai, now) ? 2
                    : ComputerUtilCombat.lifeThatWouldRemain(ai, now) * 2 < ai.getLife() ? 1 : 0;
        }
        final int left = ComputerUtil.predictNextCombatsRemainingLife(ai, true, true, 0, null);
        return left == Integer.MIN_VALUE ? 2 : left != Integer.MAX_VALUE && left * 2 < ai.getLife() ? 1 : 0;
    }

    /** Whether at least half of the power that some opponent can attack with is among the cards that go. */
    private static boolean stopsTheAttack(final Player ai, final CardCollection theirs) {
        for (final Player opp : ai.getOpponents()) {
            int all = 0;
            int gone = 0;
            for (final Card c : opp.getCreaturesInPlay()) {
                if (ComputerUtilCombat.canAttackNextTurn(c, ai)) {
                    all += Math.max(0, c.getNetCombatDamage());
                    gone += theirs.contains(c) ? Math.max(0, c.getNetCombatDamage()) : 0;
                }
            }
            if (all >= ai.getLife() / 2 && gone * 2 >= all) {
                return true;
            }
        }
        return false;
    }

    public static boolean isWorthIt(final Player ai, final Toll toll) {
        if (toll.theirs.isEmpty()) {
            return false;
        }
        // the usual case needs no look at the next attacks
        if (toll.net() >= CARD) {
            return true;
        }
        final double close = 1.5 * toll.gain - OWN_WEIGHT * toll.loss;
        if (close < CARD && toll.gain < 40) {
            return false;
        }
        final int danger = danger(ai);
        return danger > 0 && close >= CARD || danger == 2 && toll.gain * 2 > toll.loss && stopsTheAttack(ai, toll.theirs);
    }

    /** Whether the wipe would be a good one, whenever it comes. */
    public static boolean isGood(final Player ai, final SpellAbility part) {
        return decide(ai, part).willingToPlay();
    }

    /** Whether to wipe the board, and whether now. */
    public static AiAbilityDecision decide(final Player ai, final SpellAbility part) {
        return decide(ai, part, amountOf(part));
    }

    public static AiAbilityDecision decide(final Player ai, final SpellAbility part, final int amount) {
        return decide(ai, part, amount, part.getRootAbility());
    }

    /** The wipe behind a "Branch" ("destroy all creatures; threshold: and make two Spirits"), or null when there is none. */
    public static SpellAbility branchPart(final SpellAbility sa) {
        for (final String name : new String[]{"FalseSubAbility", "TrueSubAbility"}) {
            final SpellAbility part = sa.getApi() == ApiType.Branch ? wipePart(sa.getAdditionalAbility(name)) : null;
            if (part != null) {
                part.setActivatingPlayer(sa.getActivatingPlayer());
                return part;
            }
        }
        return null;
    }

    /** @param root the spell or ability that the wipe is a part of */
    public static AiAbilityDecision decide(final Player ai, final SpellAbility part, final int amount, final SpellAbility root) {
        final Toll toll = toll(ai, part, amount);
        if (!isWorthIt(ai, toll)) {
            return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
        }
        if (root.isTrigger() || !root.isSpell() && !root.isActivatedAbility()) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay); // no choice of when
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.isPlayerTurn(ai)) {
            if (ph.getPhase().isBefore(PhaseType.COMBAT_BEGIN) && toll.mine.anyMatch(c -> canAttackSomebody(ai, c))) {
                remember(ai, root, toll.mine);
                return new AiAbilityDecision(0, AiPlayDecision.WaitForMain2);
            }
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }
        // An instant, or a Nevinyrral's Disk: when they have committed to the attack, or just before the AI's own turn.
        final Combat combat = ph.getCombat();
        final boolean underAttack = combat != null && ph.getPhase().isBefore(PhaseType.COMBAT_DAMAGE)
                && toll.theirs.anyMatch(c -> combat.isAttacking(c) && ai.equals(combat.getDefendingPlayerRelatedTo(c)));
        final boolean lastChance = ph.is(PhaseType.END_OF_TURN) && ai.equals(ai.getGame().getNextPlayerAfter(ph.getPlayerTurn()));
        return underAttack || lastChance ? new AiAbilityDecision(100, AiPlayDecision.WillPlay)
                : new AiAbilityDecision(0, AiPlayDecision.AnotherTime);
    }

    private static boolean canAttackSomebody(final Player ai, final Card c) {
        if (!c.isCreature() || c.getNetCombatDamage() <= 0) {
            return false;
        }
        for (final Player opp : ai.getOpponents()) {
            if (CombatUtil.canAttack(c, opp)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The X that is worth the most, for a wipe whose X is paid in mana or life, or 0. Only the toughnesses on the table
     * matter; life is not paid down to where the next attack kills.
     */
    public static int bestX(final Player ai, final SpellAbility part, final int max, final boolean paidInLife) {
        final TreeSet<Integer> sizes = new TreeSet<>();
        for (final Card c : ai.getGame().getCardsIn(ZoneType.Battlefield)) {
            if (c.isCreature()) {
                final int size = ComputerUtilCombat.getDamageToKill(c, false);
                if (size > 0 && size <= max) {
                    sizes.add(size);
                }
            }
        }
        int best = 0;
        double bestNet = 0;
        for (final int x : sizes) {
            final Toll toll = toll(ai, part, x);
            final double net = toll.net() - (paidInLife ? 6 * x + (ai.getLife() - x < 8 ? 60 : 0) : 2 * x);
            if (net > bestNet && isWorthIt(ai, toll)) {
                bestNet = net;
                best = x;
            }
        }
        return best;
    }

    /**
     * What a permanent that can wipe the board (Nevinyrral's Disk, Oblivion Stone) would bring as things stand, 0 when the AI is
     * better off without: the reason to cast it, which its mana value does not show.
     */
    public static int promise(final Player ai, final Card c) {
        if (!TableView.isMultiplayer(ai) || c.isCreature() || c.isLand() || !c.isPermanent()) {
            return 0;
        }
        int best = 0;
        for (final SpellAbility sa : c.getSpellAbilities()) {
            if (!sa.isActivatedAbility() || sa.isPwAbility() || sa.usesTargeting()) {
                continue;
            }
            final SpellAbility part = wipePart(sa);
            if (part == null || part.getApi() == ApiType.DamageAll || part.getApi() == ApiType.PumpAll) {
                continue; // Pestilence is a card of its own
            }
            final Toll toll = toll(ai, part);
            if (isWorthIt(ai, toll)) {
                best = Math.max(best, (int) Math.min(300, toll.net()));
            }
        }
        return best;
    }

    // ---- attack first -------------------------------------------------------------------------------------------------

    private static void remember(final Player ai, final SpellAbility sa, final CardCollection doomed) {
        if (!(ai.getController() instanceof PlayerControllerAi) || ai.getGame().isSimulationCopy()) {
            return;
        }
        final AiController controller = ((PlayerControllerAi) ai.getController()).getAi();
        controller.planWipe(doomed);
        controller.reserveManaSources(sa);
    }

    /**
     * Whom a creature attacks that will be gone by the end of the turn anyway, because its own side wipes the board after
     * combat: somebody who cannot block it, if there is one, otherwise the defender the attack is aimed at. Null for a
     * creature with something to live for.
     */
    static GameEntity lastAttack(final Card c, final GameEntity defender) {
        final Player ai = c.getController();
        if (ai == null || defender == null || !(ai.getController() instanceof PlayerControllerAi)
                || !((PlayerControllerAi) ai.getController()).getAi().isPlannedToDie(c)) {
            return null;
        }
        if (defender instanceof Player && !canBeBlockedBy((Player) defender, c)) {
            return defender;
        }
        Player open = null;
        for (final Player opp : ai.getOpponents()) {
            if (CombatUtil.canAttack(c, opp) && !TablePolitics.isSpared(ai, opp) && !canBeBlockedBy(opp, c)
                    && (open == null || TableView.threat(ai, opp) > TableView.threat(ai, open))) {
                open = opp;
            }
        }
        return open != null ? open : defender;
    }

    private static boolean canBeBlockedBy(final Player opp, final Card attacker) {
        return opp.getCreaturesInPlay().anyMatch(b -> CombatUtil.canBlock(attacker, b));
    }
}
