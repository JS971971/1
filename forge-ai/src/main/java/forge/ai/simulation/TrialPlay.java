package forge.ai.simulation;

import forge.ai.AiController;
import forge.ai.ComputerUtil;
import forge.ai.ComputerUtilCard;
import forge.ai.ComputerUtilCost;
import forge.ai.PlayerControllerAi;
import forge.ai.SpellApiToAi;
import forge.ai.ability.CannotPlayAi;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.GameObject;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.cost.CostDiscard;
import forge.game.cost.CostExile;
import forge.game.cost.CostPart;
import forge.game.cost.CostPayLife;
import forge.game.cost.CostSacrifice;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.TargetRestrictions;
import forge.game.zone.ZoneType;
import forge.util.AITimeoutTracker;
import forge.util.MyRandom;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Plays a card the AI has no good rules for, on a copy of the game, and looks at how it stands when its next turn comes round.
 * <p>
 * More than two thousand cards are marked as ones the AI does not understand (AI:RemoveDeck:All), so it never cast them, not
 * even the many that are no harder than any other creature or removal spell. A person who meets such a card reads it, imagines
 * casting it, and asks one question: am I better off a turn from now than if I keep it? That is what happens here. The copy
 * resolves the play, this turn's combat is fought, the AI's next upkeep comes with its costs and delayed triggers, and the
 * position is compared with the same turn without the play. Hidden cards are dealt at random in the copy, so the AI learns
 * nothing it could not know.
 * <p>
 * Values are in hundredths of a card: a card in hand is 100.
 */
public final class TrialPlay {
    /** The play cannot be tried. */
    public static final int NEVER = Integer.MIN_VALUE / 4;
    /** The play loses the game. */
    private static final int SUICIDE = NEVER + 1;
    private static final int LOST = -100000;
    /** The most one deal of the hidden cards can count for: the AI may be dead without the play in one of them. */
    private static final int BIG = 1000;
    private static final int CARD = 100;
    /** What a card of the AI's own choosing is worth on top of any other card. */
    private static final int CHOSEN_CARD = 150;
    private static final int TARGETS_PER_CHOICE = 5;
    private static final int MAX_LINES = 8;

    private final AiController controller;
    private final Player ai;
    private final Game game;
    /** What was tried in which position, so that it is not tried again at every priority pass. */
    private final Map<String, Integer> tried = new HashMap<>();

    public TrialPlay(final AiController controller, final Player ai) {
        this.controller = controller;
        this.ai = ai;
        this.game = ai.getGame();
    }

    /** Whether the card logic is known not to understand this play, so that it has to be tried to be trusted. */
    public static boolean isNeeded(final SpellAbility sa) {
        final Card host = sa.getHostCard();
        if (sa.getApi() == ApiType.Subgame || sa.getApi() == ApiType.RestartGame) {
            return false; // no
        }
        if (host == null || sa.isLandAbility() || sa.isManaAbility()) {
            return false;
        }
        return ComputerUtilCard.isCardRemAIDeck(host)
                || sa.getApi() != null && SpellApiToAi.Converter.get(sa.getApi()) instanceof CannotPlayAi;
    }

    /** The card logic would make this play, targets and all: is it as good as it thinks? */
    public boolean confirms(final SpellAbility sa) {
        final boolean creatureOrSo = sa.isSpell() && sa.getHostCard().isPermanent();
        if (!creatureOrSo && isInstantSpeed(sa) && !isAMomentFor(sa)) {
            return false; // it keeps: nobody sacrifices a creature in their upkeep because they can
        }
        if (hasRulesOfItsOwn(sa)) {
            return true;
        }
        // suspending or foretelling a card is a way to cast it
        final boolean fromHand = !sa.isSpell() && sa.getHostCard().isInZone(ZoneType.Hand);
        final int least;
        if (fromHand || sa.isSpell() && sa.getHostCard().isPermanent()) {
            least = isManaRock(sa.getHostCard()) ? -70 : -40; // it will not get any better by waiting
        } else if (sa.isSpell()) {
            least = drawsACard(sa) ? 0 : 10;
        } else {
            least = 5;
        }
        final String key = board() + AiController.castKey(sa) + sa.getAllTargetChoices();
        Integer gain = tried.get(key);
        if (gain == null) {
            if (spentThisTurn > 4 * controller.trialBudgetNanos()) {
                return creatureOrSo; // no time left to be careful: a permanent is a safe bet
            }
            gain = gain(sa);
            tried.put(key, gain);
            note(sa, gain, gain >= least ? "agreed" : "refused");
        }
        return gain >= least;
    }

    private static boolean drawsACard(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() == ApiType.Draw || part.getApi() == ApiType.DelayedTrigger) {
                return true;
            }
        }
        return false;
    }

    /** The script names AI logic made for this very card (Sleeper Agent, Restore Balance): that knows better than one turn can show. */
    static boolean hasRulesOfItsOwn(final SpellAbility sa) {
        return sa.hasParam("AILogic") || sa.isSpell() && sa.getHostCard().hasSVar("AICastLogic");
    }

    private boolean isAMomentFor(final SpellAbility sa) {
        return leastGain() >= 0 && (game.getStack().isEmpty() && game.getPhaseHandler().is(PhaseType.MAIN2, ai) || suitsTheMoment(sa));
    }

    /**
     * A play the card logic is sure of, checked for plain blunders: the AI's own best creature sent to exile, a mana rock
     * traded for a card with four lands in play. Being a little worse off on paper is no blunder, since plenty of good plays
     * (a fog, card selection, a set-up for later) do not show in the position.
     */
    public boolean isBlunder(final SpellAbility sa) {
        if (sa.isLandAbility() || sa.isManaAbility() || sa.getHostCard() == null || hasRulesOfItsOwn(sa)) {
            return false;
        }
        final boolean twoEdged = couldBackfire(sa);
        if (!twoEdged && ai.getLife() > 5) {
            return false;
        }
        final Card host = sa.getHostCard();
        final boolean trick = isTrick(sa);
        // what a trick does is over by the end of the turn, so all of it shows: it has to be worth most of the card
        final int least = trick ? -CARD / 2 - 10 : sa.isSpell() ? -CARD - 30
                : ComputerUtilCost.isSacrificeSelfCost(sa.getPayCosts()) && !host.isLand() && !host.getManaAbilities().isEmpty() ? -10 : -60;
        final String key = "blunder/" + board() + AiController.castKey(sa) + sa.getAllTargetChoices();
        Integer gain = tried.get(key);
        if (gain == null) {
            if (spentThisTurn > 16 * controller.trialBudgetNanos()) {
                return trick; // no time left to look: a trick can be kept, anything else is as good as the card logic says
            }
            gain = gain(sa);
            tried.put(key, gain);
            if (gain == SUICIDE || twoEdged && gain != NEVER && gain < least) {
                note(sa, gain, "blunder");
            }
        }
        return gain == SUICIDE || twoEdged && gain != NEVER && gain < least;
    }

    /** Nothing but a boost, a counter or protection for a creature of the AI's own, at instant speed. */
    private boolean isTrick(final SpellAbility sa) {
        if (!sa.isSpell() || !sa.getHostCard().isInstant() || !sa.usesTargeting()) {
            return false;
        }
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != ApiType.Pump && part.getApi() != ApiType.PutCounter && part.getApi() != ApiType.Protection
                    && part.getApi() != ApiType.Effect && part.getApi() != ApiType.Cleanup) {
                return false;
            }
        }
        for (final GameObject target : sa.getTargets()) {
            if (isTheirs(target)) {
                return false;
            }
        }
        return true;
    }

    /** What these do, they do to everybody, or to whoever has the most to lose. */
    private static final Set<ApiType> TWO_EDGED = EnumSet.of(ApiType.AnimateAll, ApiType.Balance, ApiType.ChangeZoneAll, ApiType.DamageAll,
            ApiType.DestroyAll, ApiType.EachDamage, ApiType.ExchangeControl, ApiType.ExchangeLife, ApiType.GainControl, ApiType.GainOwnership,
            ApiType.LoseLife, ApiType.PutCounterAll, ApiType.PumpAll, ApiType.RepeatEach, ApiType.Sacrifice, ApiType.SacrificeAll,
            ApiType.TapAll, ApiType.UntapAll);

    /** Casting a creature is never a blunder worth a look; giving something up, or aiming at the AI's own side, can be. */
    private boolean couldBackfire(final SpellAbility sa) {
        if (sa.getPayCosts() != null) {
            for (final CostPart cost : sa.getPayCosts().getCostParts()) {
                if (cost instanceof CostSacrifice || cost instanceof CostDiscard || cost instanceof CostPayLife || cost instanceof CostExile) {
                    return true;
                }
            }
        }
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != null && TWO_EDGED.contains(part.getApi())) {
                return true;
            }
            if (part.usesTargeting()) {
                for (final GameObject target : part.getTargets()) {
                    if (!isTheirs(target)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * The best play among those the card logic has no opinion on, with the targets already chosen, or null when keeping the
     * cards is better. Asked when there is nothing else to do: the second main phase for what can only be cast then, and the
     * moments that suit an instant (blocks are down, an opponent's spell on the stack, the end step before the AI's turn).
     */
    public SpellAbility best(final Collection<SpellAbility> options) {
        return best(options, false);
    }

    SpellAbility best(final Collection<SpellAbility> options, final boolean anyMoment) {
        final int least = leastGain();
        if (least < 0) {
            return null;
        }
        board(); // starts the count of a new turn
        if (spentThisTurn > 4 * controller.trialBudgetNanos()) {
            return null;
        }
        final long deadline = System.nanoTime() + controller.trialBudgetNanos();
        final String here = board();
        SpellAbility best = null;
        List<List<GameObject>> bestAim = null;
        int bestGain = Integer.MIN_VALUE;
        for (final SpellAbility sa : options) {
            if (System.nanoTime() > deadline) {
                break;
            }
            if (!isNeeded(sa) || !anyMoment && !suitsTheMoment(sa)) {
                continue;
            }
            final String key = "best/" + here + AiController.castKey(sa);
            if (tried.containsKey(key)) {
                continue;
            }
            tried.put(key, 0);
            sa.setActivatingPlayer(ai);
            if (!isPossible(sa)) {
                continue;
            }
            final int wanted = sa.isSpell() ? least : Math.max(20, least - 20) + 5 * manaOf(sa);
            aimForAsManyAsThereAre(sa);
            for (final List<List<GameObject>> aim : aims(sa)) {
                if (System.nanoTime() > deadline) {
                    break;
                }
                if (!take(sa, aim)) {
                    continue;
                }
                final int gain = gain(sa);
                note(sa, gain, gain >= wanted ? "good" : "not worth it");
                if (gain >= wanted && gain > bestGain) {
                    best = sa;
                    bestAim = aim;
                    bestGain = gain;
                }
            }
            sa.resetTargets();
        }
        if (best != null && !take(best, bestAim)) {
            return null;
        }
        return best;
    }

    /** "X target creatures": no more of them than the opponents have, or the AI's own would have to make up the number. */
    private void aimForAsManyAsThereAre(final SpellAbility sa) {
        final Integer most = sa.getXManaCostPaid();
        if (!sa.costHasManaX() || most == null || !sa.usesTargeting() || sa.getMinTargets() <= 1 || sa.getMinTargets() != most) {
            return;
        }
        final int theirs = (int) sa.getTargetRestrictions().getAllCandidates(sa).stream().filter(e -> sa.canTarget(e) && isTheirs(e)).count();
        if (theirs > 0 && theirs < most) {
            sa.setXManaCostPaid(theirs);
        }
    }

    private static int manaOf(final SpellAbility sa) {
        return sa.getPayCosts() == null ? 0 : sa.getPayCosts().getTotalMana().getCMC();
    }

    /** What a play has to bring right now, or a negative number when this is not a moment to try things. */
    private int leastGain() {
        final PhaseHandler ph = game.getPhaseHandler();
        if (!game.getStack().isEmpty()) {
            final SpellAbility top = game.getStack().peekAbility();
            if (top == null || top.getActivatingPlayer() == null || !top.getActivatingPlayer().isOpponentOf(ai)) {
                return -1;
            }
            // a spell is worth an answer, and so is anything aimed at the AI: not every trigger that comes along
            return top.isSpell() || top.getAllTargetChoices().stream().anyMatch(tc -> tc.stream().anyMatch(t -> !isTheirs(t))) ? 60 : -1;
        }
        if (ph.is(PhaseType.MAIN2, ai)) {
            return 25;
        }
        if (ph.is(PhaseType.MAIN1, ai)) {
            return 50; // for what helps in the attack: see suitsTheMoment
        }
        if (ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS) && ph.getCombat() != null
                && (ph.isPlayerTurn(ai) ? !ph.getCombat().getAttackers().isEmpty() : !ph.getCombat().getAttackersOf(ai).isEmpty())) {
            return 50;
        }
        return ph.is(PhaseType.END_OF_TURN) && ph.isPlayerNextTurn(ai) ? 40 : -1;
    }

    private boolean suitsTheMoment(final SpellAbility sa) {
        final PhaseHandler ph = game.getPhaseHandler();
        if (game.getStack().isEmpty() && ph.is(PhaseType.MAIN1)) {
            return isForTheAttack(sa) && !ai.getCreaturesInPlay().isEmpty();
        }
        if (!game.getStack().isEmpty() || !ph.is(PhaseType.MAIN2)) {
            return isInstantSpeed(sa);
        }
        // an instant keeps until somebody else's turn, unless the hand is full anyway
        return !isInstantSpeed(sa) || ai.getCardsIn(ZoneType.Hand).size() > ai.getMaxHandSize() && !ai.isUnlimitedHandSize();
    }

    /** What these do matters to combat, and for some of them the blocks are too late. */
    private static final Set<ApiType> FOR_THE_ATTACK = EnumSet.of(ApiType.AddPhase, ApiType.Animate, ApiType.AnimateAll, ApiType.Debuff,
            ApiType.Effect, ApiType.GainControl, ApiType.MustBlock, ApiType.Protection, ApiType.Pump, ApiType.PumpAll, ApiType.Tap,
            ApiType.TapAll);

    private static boolean isForTheAttack(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != null && FOR_THE_ATTACK.contains(part.getApi())) {
                // a bigger creature is a surprise that keeps until the blocks are down, if it can wait
                return part.getApi() != ApiType.Pump || !isInstantSpeed(sa) || !part.hasParam("NumAtt");
            }
        }
        return false;
    }

    private static boolean isInstantSpeed(final SpellAbility sa) {
        if (sa.isSpell()) {
            return sa.getHostCard().isInstant() || sa.getHostCard().hasKeyword(Keyword.FLASH);
        }
        return !sa.isPwAbility() && !sa.getRestrictions().isSorcerySpeed();
    }

    private boolean isPossible(final SpellAbility sa) {
        if (sa.isEquip() || "Never".equals(sa.getParam("AILogic")) || TimedAbilityGuard.isTimed(sa)
                || ComputerUtil.preventRunAwayActivations(sa) || !ComputerUtilCost.canPaySourceStateCost(sa, ai)) {
            return false;
        }
        try {
            if (sa.costHasManaX()) {
                sa.setXManaCostPaid(null);
                if (ComputerUtilCost.setMaxXValue(sa, ai, false) <= 0) {
                    return false;
                }
            }
            return sa.checkRestrictions(ai) && sa.canPlay() && ComputerUtilCost.canPayCost(sa, ai, false);
        } catch (final AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            return false;
        }
    }

    // ---- what to aim at ------------------------------------------------------------------------------------------------

    /** Sensible choices of targets, one list for every part of the play that has targets. */
    private List<List<List<GameObject>>> aims(final SpellAbility sa) {
        List<List<List<GameObject>>> lines = new ArrayList<>();
        lines.add(new ArrayList<>());
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (!part.usesTargeting()) {
                continue;
            }
            part.resetTargets();
            final List<GameObject> candidates = worthAiming(part);
            final TargetRestrictions tr = part.getTargetRestrictions();
            final int min = tr.getMinTargets(part.getHostCard(), part);
            final int max = tr.getMaxTargets(part.getHostCard(), part);
            final List<List<GameObject>> choices = new ArrayList<>();
            if (max <= 1) {
                candidates.stream().limit(TARGETS_PER_CHOICE).forEach(c -> choices.add(List.of(c)));
            } else {
                // several targets: the best of theirs, the best of ours
                for (final boolean theirs : new boolean[]{true, false}) {
                    final List<GameObject> side = new ArrayList<>();
                    for (final GameObject c : candidates) {
                        if (isTheirs(c) == theirs && side.size() < max) {
                            side.add(c);
                        }
                    }
                    if (!side.isEmpty() && side.size() >= min) {
                        choices.add(side);
                        if (side.size() > 1 && min <= 1) {
                            choices.add(List.of(side.get(0)));
                        }
                    }
                }
                if (choices.isEmpty() && min > 0 && candidates.size() >= min) {
                    choices.add(new ArrayList<>(candidates.subList(0, min)));
                }
            }
            if (choices.isEmpty()) {
                if (min > 0) {
                    return List.of();
                }
                choices.add(List.of());
            }
            final List<List<List<GameObject>>> longer = new ArrayList<>();
            for (final List<GameObject> choice : choices) {
                for (final List<List<GameObject>> line : lines) {
                    if (longer.size() < MAX_LINES * 2) {
                        final List<List<GameObject>> next = new ArrayList<>(line);
                        next.add(choice);
                        longer.add(next);
                    }
                }
            }
            lines = longer;
        }
        return lines.size() > MAX_LINES ? lines.subList(0, MAX_LINES) : lines;
    }

    /** Everything the ability can target, the likely ones first: a person looks at the biggest things on the table. */
    private List<GameObject> worthAiming(final SpellAbility part) {
        final TargetRestrictions tr = part.getTargetRestrictions();
        final List<GameObject> out = new ArrayList<>();
        if (tr.getZone().contains(ZoneType.Stack)) {
            final SpellAbility top = game.getStack().isEmpty() ? null : game.getStack().peekAbility();
            if (top != null && part.canTargetSpellAbility(top)) {
                out.add(top);
            }
            return out;
        }
        final List<GameEntity> theirs = new ArrayList<>();
        final List<GameEntity> ours = new ArrayList<>();
        for (final GameEntity e : tr.getAllCandidates(part)) {
            if (part.canTarget(e)) {
                (isTheirs(e) ? theirs : ours).add(e);
            }
        }
        final Comparator<GameEntity> biggest = Comparator.comparingInt(e -> -worth(e));
        theirs.sort(biggest);
        ours.sort(biggest);
        for (int i = 0; i < Math.max(theirs.size(), ours.size()); i++) {
            // two of theirs for every one of ours: most of what is done to a target is not nice
            if (2 * i < theirs.size()) {
                out.add(theirs.get(2 * i));
            }
            if (2 * i + 1 < theirs.size()) {
                out.add(theirs.get(2 * i + 1));
            }
            if (i < ours.size()) {
                out.add(ours.get(i));
            }
        }
        return out;
    }

    private boolean isTheirs(final GameObject o) {
        if (o instanceof Player) {
            return ((Player) o).isOpponentOf(ai);
        }
        if (o instanceof Card) {
            final Card c = (Card) o;
            return (c.isInPlay() ? c.getController() : c.getOwner()).isOpponentOf(ai);
        }
        return true;
    }

    private static int worth(final GameEntity e) {
        if (e instanceof Player) {
            return 1000 - ((Player) e).getLife();
        }
        final Card c = (Card) e;
        return c.isInPlay() ? valueOf(c) : c.isCreature() ? ComputerUtilCard.evaluateCreature(c) : 30 * c.getCMC();
    }

    private static boolean take(final SpellAbility sa, final List<List<GameObject>> aim) {
        int i = 0;
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (!part.usesTargeting()) {
                continue;
            }
            part.resetTargets();
            final List<GameObject> targets = aim.get(i++);
            for (final GameObject t : targets) {
                if (t instanceof SpellAbility ? !part.canTargetSpellAbility((SpellAbility) t) : !part.canTarget(t)) {
                    return false;
                }
                part.getTargets().add(t);
            }
            if (part.isDividedAsYouChoose() && !targets.isEmpty()) {
                int left = part.getStillToDivide();
                for (int t = 0; t < targets.size(); t++) {
                    final int share = t == targets.size() - 1 ? left : left / (targets.size() - t);
                    part.addDividedAllocation(targets.get(t), share);
                    left -= share;
                }
            }
            if (!part.isTargetNumberValid()) {
                return false;
            }
        }
        return true;
    }

    // ---- what comes of it ----------------------------------------------------------------------------------------------

    private int triedTurn = -1;
    private long spentThisTurn;

    /** The position as far as it matters to what is worth playing: the same play is not tried again until something changed. */
    private String board() {
        final PhaseHandler ph = game.getPhaseHandler();
        if (triedTurn != ph.getTurn()) {
            triedTurn = ph.getTurn();
            tried.clear();
            spentThisTurn = 0;
        }
        int hash = ph.inCombat() ? ph.getPhase().hashCode() : ph.getPhase().isBefore(PhaseType.MAIN2) ? 1 : 2;
        for (final Player p : game.getPlayers()) {
            hash = hash * 31 + p.getLife();
            hash = hash * 31 + p.getCardsIn(ZoneType.Hand).size();
            for (final Card effect : p.getCardsIn(ZoneType.Command)) {
                // "prevent all combat damage this turn" sits here: what was a fine pump before Inkshield is a gift after it
                hash = hash * 31 + effect.getId();
            }
        }
        for (final Card c : game.getCardsIn(ZoneType.Battlefield)) {
            hash = hash * 31 + c.getId() * 7 + c.getController().getId() + (c.isCreature() ? 64 * c.getNetPower() : 0);
        }
        return hash + "/" + (game.getStack().isEmpty() ? 0 : game.getStack().peek().getId()) + "/";
    }

    /** What happens without the play, one entry for every way the hidden cards were dealt. */
    private final List<int[]> without = new ArrayList<>();
    private String withoutAt = "";

    /** How much better off the AI is when its next turn begins if it makes this play, compared with not making it. */
    int gain(final SpellAbility sa) {
        final String at = game.getPhaseHandler().getPhase() + "/" + game.getTimestamp() + "/" + board();
        if (!at.equals(withoutAt)) {
            without.clear();
            withoutAt = at;
        }
        int sum = 0;
        int deals = 0;
        final boolean luck = isLuck(sa);
        final boolean ownMain = game.getPhaseHandler().isPlayerTurn(ai) && game.getStack().isEmpty() && !game.getPhaseHandler().inCombat();
        final int times = luck ? 3 : ownMain ? 1 : 2;
        int worst = Integer.MAX_VALUE;
        for (int deal = 0; deal < times; deal++) {
            while (without.size() <= deal) {
                final int[] turns = new int[1];
                without.add(new int[]{standing(null, turns, without.size()), turns[0]});
            }
            final int base = without.get(deal)[0];
            final int[] turns = new int[1];
            final int with = standing(sa, turns, deal);
            if (base == NEVER || with == NEVER) {
                return NEVER;
            }
            if (with == LOST && base != LOST) {
                return SUICIDE; // it may not happen, but who would risk it
            }
            // a turn that is skipped does not show in the position: count the turns that went by instead
            final int gain = Math.max(-BIG, Math.min(BIG, with - base)) + 150 * Integer.signum(without.get(deal)[1] - turns[0]);
            worst = Math.min(worst, gain);
            sum += gain;
            deals++;
        }
        return (luck ? sum / deals : worst) + notInThePosition(sa);
    }

    private static boolean isLuck(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() == ApiType.FlipCoin || part.getApi() == ApiType.RollDice || part.getApi() == ApiType.Clash
                    || "Random".equals(part.getParam("Mode"))) {
                return true;
            }
        }
        return false;
    }

    /** What a play is worth that the number of cards does not tell: which cards they are. */
    private static int notInThePosition(final SpellAbility sa) {
        boolean draws = false;
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() == ApiType.ChangeZone && part.getParamOrDefault("Origin", "").contains("Library")) {
                // somebody else's library: their best card is gone, but nothing is won
                return part.usesTargeting() || part.hasParam("DefinedPlayer") ? CARD : CHOSEN_CARD;
            }
            if (part.getApi() == ApiType.AddTurn) {
                final Player whose = part.usesTargeting() ? part.getTargets().getFirstTargetedPlayer() : null;
                return whose != null && whose.isOpponentOf(part.getActivatingPlayer()) ? -150 : 150;
            }
            if (part.getApi() == ApiType.Dig && !part.usesTargeting()) {
                // the best of several cards, or one to play this turn, which nobody does in the copy (Faldorn, Dread Wolf Herald)
                return "Exile".equals(part.getParam("DestinationZone")) && mentions(sa, "MayPlay") ? CARD - 10 : 50;
            }
            draws |= part.getApi() == ApiType.Draw;
            if (draws && part.getApi() == ApiType.Discard) {
                return sa.isSpell() ? 110 : 35; // the worst cards for new ones, and a look at them
            }
        }
        return 0;
    }

    /** How often and how long (for the log: {@code -Dflatmc.trial=true}). */
    static final java.util.concurrent.atomic.AtomicLong COUNT = new java.util.concurrent.atomic.AtomicLong();
    static final java.util.concurrent.atomic.AtomicLong NANOS = new java.util.concurrent.atomic.AtomicLong();

    private int standing(final SpellAbility sa, final int[] turns, final int deal) {
        final long start = System.nanoTime();
        try {
            return playOn(sa, turns, deal);
        } finally {
            spentThisTurn += System.nanoTime() - start;
            COUNT.incrementAndGet();
            NANOS.addAndGet(System.nanoTime() - start);
        }
    }

    private int playOn(final SpellAbility sa, final int[] turns, final int deal) {
        final Random saved = MyRandom.getRandom();
        final long seed = game.getPhaseHandler().getTurn() * 1009L + ai.getId() + deal * 7919L;
        try {
            MyRandom.setRandom(new Random(seed));
            final boolean midway = !game.getStack().isEmpty() || game.getPhaseHandler().inCombat();
            final GameSimulator sim = GameSimulator.forRollout(game, ai, midway);
            final Game copy = sim.getSimulatedGameState();
            final Player me = sim.getSimulatedAiPlayer();
            copy.AI_TIMEOUT = Math.min(copy.AI_TIMEOUT, 1);
            HiddenInfoShuffler.shuffle(copy, sim.getGameCopier(), ai, new Random(seed));
            final Set<Integer> unknown = new HashSet<>();
            me.getCardsIn(ZoneType.Library).forEach(c -> unknown.add(c.getId()));
            if (sa != null && !sim.applySpellAbility(sa, false)) {
                return NEVER;
            }
            MyRandom.setRandom(new Random(seed + 1));
            final Runnable resolver = () -> resolveAll(copy, me, seed);
            resolver.run();
            final PhaseHandler ph = copy.getPhaseHandler();
            if (!copy.isGameOver() && me.isInGame()) {
                // straight on to the AI's next turn: what the others do in between is anybody's guess, and takes long to work out
                ph.addExtraTurn(me);
            }
            final int most = copy.getPlayers().size() * 2 + 2;
            do {
                MyRandom.setRandom(new Random(seed + 2 + ph.getTurn()));
                if (copy.isGameOver() || !me.isInGame() || !ph.devAdvanceThroughTurnEnd(PhaseType.MAIN1, resolver)) {
                    break;
                }
                turns[0]++;
                // Only this turn's combat is fought. Who attacks whom later on depends on everything, and would drown the play in noise.
                if (ph.getPlayerTurn().getController() instanceof PlayerControllerAi) {
                    ((PlayerControllerAi) ph.getPlayerTurn().getController()).getAi().setAttackOverride(Map.of());
                }
            } while (ph.getPlayerTurn() != me && turns[0] < most);
            if (!me.isInGame() || copy.isGameOver()) {
                return me.hasWon() ? -LOST : LOST;
            }
            if (Boolean.getBoolean("flatmc.trialstate")) {
                System.err.println("[state] " + (sa == null ? "without" : sa.getHostCard()) + " " + position(me, unknown) + " " + StateDigest.of(copy, null));
            }
            final int value = position(me, unknown);
            if (sa != null && mentions(sa, "LosesGame")) {
                // the bill may only come at the end of that turn (Final Fortune)
                for (int i = 0; i < 3; i++) {
                    if (!copy.isGameOver() && me.isInGame()) {
                        ph.devAdvanceThroughTurnEnd(PhaseType.UPKEEP, resolver);
                    }
                    if (!me.isInGame() || copy.isGameOver()) {
                        return me.hasWon() ? -LOST : LOST;
                    }
                }
            }
            return value;
        } catch (final AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException | StackOverflowError e) {
            if (Boolean.getBoolean("flatmc.trace")) {
                System.err.println("[trial] failed " + (sa == null ? "" : sa.getHostCard()) + " " + e + " " + e.getStackTrace()[0]);
            }
            return NEVER;
        } finally {
            MyRandom.setRandom(saved);
        }
    }

    /**
     * Resolves the stack with the same luck every time: whatever is on it besides the play being tried makes the same random
     * choices with and without the play, or they would be mistaken for its doing.
     */
    private static void resolveAll(final Game copy, final Player me, final long seed) {
        if (copy.isGameOver()) {
            return;
        }
        copy.getAction().checkStateEffects(false, new HashSet<>());
        copy.getStack().addAllTriggeredAbilitiesToStack();
        GameSimulator.TopResolver resolver = null;
        while (!copy.getStack().isEmpty() && !copy.isGameOver()) {
            if (resolver == null) {
                final Player opp = me.getWeakestOpponent();
                resolver = new GameSimulator.TopResolver(copy, opp != null ? opp : me);
            }
            final Card source = copy.getStack().peek().getSourceCard();
            MyRandom.setRandom(new Random(seed * 31 + (source == null ? 0 : source.getId()) + copy.getPhaseHandler().getTurn()));
            resolver.resolveTop();
        }
    }

    private static boolean mentions(final SpellAbility sa, final String effect) {
        return sa.getHostCard().getCurrentState().getSVars().values().stream().anyMatch(v -> v.contains(effect));
    }

    /** How the AI stands, all opponents taken together counting for a bit more than one of them would. */
    private int position(final Player me, final Set<Integer> unknown) {
        // as many as there are in the real game: one that died in the copy is good news, not a higher average
        final int n = ai.getOpponents().size();
        int theirs = 0;
        int left = 0;
        for (final Player opp : me.getOpponents()) {
            theirs += holdings(opp, unknown);
            left++;
        }
        theirs -= 3 * CARD * Math.max(0, n - left);
        return holdings(me, unknown) - (n <= 1 ? theirs : (int) (theirs * (1 + 0.4 * (n - 1)) / n));
    }

    /** @param unknown the cards the AI has yet to draw: one is as good as another, or the luck of the draw would decide */
    private static int holdings(final Player p, final Set<Integer> unknown) {
        final int life = p.getLife();
        // the last few points are worth the most, and nobody cares much whether it is 60 or 65
        int value = 8 * Math.min(60, Math.max(life, 0)) + 14 * Math.min(12, Math.max(life, 0)) + 25 * Math.min(5, Math.max(life, 0));
        value -= 20 * p.getPoisonCounters();
        final int inPlay = (int) p.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.isLand() && !c.isCreature()).count();
        // with plenty of lands in play, another one in hand is hardly a card
        final int spareLands = Math.max(0, (int) p.getCardsIn(ZoneType.Hand).stream()
                .filter(c -> c.isLand() && !unknown.contains(c.getId())).count() - Math.max(0, 7 - inPlay));
        final int hand = p.getCardsIn(ZoneType.Hand).size() - spareLands;
        final int keeps = p.isUnlimitedHandSize() ? hand : Math.min(hand, p.getMaxHandSize());
        value += CARD * keeps + CARD / 5 * (hand - keeps) + CARD / 4 * spareLands;
        final int library = p.getCardsIn(ZoneType.Library).size();
        value -= library == 0 ? 600 : 20 * Math.max(0, 12 - library);
        int lands = 0;
        int rocks = 0;
        for (final Card c : p.getCardsIn(ZoneType.Battlefield)) {
            if (c.isLand() && !c.isCreature()) {
                value += lands++ < 7 ? 90 : 35;
            } else if (isManaRock(c)) {
                rocks++;
            } else if (!c.isAura()) {
                value += valueOf(c);
            }
            value += (CARD - 20) * c.getImprintedCards().size();
        }
        // mana is worth a card until there is plenty of it
        value += 130 * Math.min(rocks, Math.max(0, 8 - lands)) + 40 * Math.max(0, rocks - Math.max(0, 8 - lands));
        for (final Card c : p.getGame().getCardsIn(ZoneType.Battlefield)) {
            // what an aura does to a creature shows in the creature: this is for the rest of it
            if (c.isAura() && c.getController() == p) {
                value += CARD - 5;
            }
        }
        int playable = 0;
        for (final Card c : p.getGame().getCardsIn(ZoneType.Exile)) {
            if (!c.mayPlay(p).isEmpty()) {
                playable++;
            }
        }
        value += (CARD - 30) * Math.min(2, playable); // as good as in hand, for as long as it lasts
        for (final Card c : p.getCardsIn(ZoneType.Exile)) {
            if (c.isForetold() || c.isPlotted() || c.getCounters(CounterEnumType.TIME) > 0 && c.hasKeyword(Keyword.SUSPEND)) {
                value += CARD - 10; // paid for, or on its way
            }
        }
        for (final Card c : p.getCardsIn(ZoneType.Command)) {
            if (c.isCommander()) {
                value += CARD / 2;
            } else if (c.isEmblem()) {
                value += 2 * CARD;
            }
        }
        return value;
    }

    private static boolean isManaRock(final Card c) {
        return !c.isCreature() && !c.isLand() && !c.isPlaneswalker() && !c.isAura() && !c.isToken() && !c.getManaAbilities().isEmpty();
    }

    private static int valueOf(final Card c) {
        if (c.isCreature()) {
            int value = Math.max(10, ComputerUtilCard.evaluateCreature(c) - 40);
            if (c.isToken()) {
                value = Math.min(value, 20 + 25 * Math.max(c.getNetPower(), 1));
            }
            return c.isPhasedOut() ? value / 2 : value;
        }
        if (c.isPlaneswalker()) {
            return 100 + 15 * c.getCounters(CounterEnumType.LOYALTY);
        }
        if (c.isLand()) {
            return 90;
        }
        return (c.isToken() ? 40 : Math.min(220, 65 + 25 * c.getCMC())) + 90 * c.getUnlockedRoomNames().size();
    }

    private void note(final SpellAbility sa, final int gain, final String verdict) {
        if (Boolean.getBoolean("flatmc.trial")) {
            System.err.println("[trial] " + verdict + " " + (gain == NEVER ? "never" : gain == SUICIDE ? "suicide" : gain) + " | " + sa.getHostCard() + " | "
                    + game.getPhaseHandler().getPhase() + " | " + sa.getAllTargetChoices() + " | " + sa);
        }
    }
}
