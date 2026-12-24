package forge.ai.simulation;

import forge.ai.AiController;
import forge.ai.ComputerUtilCard;
import forge.ai.PlayerControllerAi;
import forge.util.AITimeoutTracker;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.combat.CombatUtil;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.replacement.ReplacementEffect;
import forge.game.replacement.ReplacementType;
import forge.game.spellability.SpellAbility;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;
import forge.util.MyRandom;

import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * What an attack on a player, planeswalker or battle achieves on this table, found out by playing it on a copy of the game
 * with nobody blocking: nothing at all (Platinum Emperion, Glacial Chasm, Worship at one life), or damage at the price of
 * the attacker (No Mercy, Dread, Michiko Konda). Blocks are what the combat logic is good at; this is about everything else
 * the permanents in play do to an attack.
 * <p>
 * The copies are only made when something in play could make a difference, so an ordinary board costs nothing.
 */
public final class AttackPreview {
    private static final Set<TriggerType> TRIGGERS = EnumSet.of(TriggerType.DamageDone, TriggerType.DamageDoneOnce,
            TriggerType.DamageDealtOnce, TriggerType.DamageAll, TriggerType.LifeLost, TriggerType.Attacks,
            TriggerType.AttackersDeclared, TriggerType.AttackerUnblocked);
    private static final Set<ReplacementType> REPLACEMENTS = EnumSet.of(ReplacementType.DamageDone, ReplacementType.LifeReduced,
            ReplacementType.GameLoss);
    private static final Set<StaticAbilityMode> STATICS = EnumSet.of(StaticAbilityMode.CantLoseLife, StaticAbilityMode.CantChangeLife,
            StaticAbilityMode.AssignNoCombatDamage, StaticAbilityMode.CombatDamageNegatePower);
    /** What a point of damage is worth when it costs the attacker, on the scale of {@link ComputerUtilCard#evaluateCreature}. */
    private static final int DAMAGE_WORTH = 12;

    private final boolean pointless;
    private final Set<Integer> lost;
    private final int damage;
    private final boolean wins;

    private AttackPreview(final boolean pointless, final Set<Integer> lost, final int damage, final boolean wins) {
        this.pointless = pointless;
        this.lost = lost;
        this.damage = damage;
        this.wins = wins;
    }

    /** One AI player's previews; they are good for as long as the board looks the same. */
    public static final class Cache {
        private String board = "";
        private final Map<Integer, AttackPreview> byDefender = new HashMap<>();
        private Set<String> withoutAttack;
    }

    /** Whether nothing would come of attacking this, whoever attacks. */
    public static boolean isPointless(final Player ai, final GameEntity defender) {
        final AttackPreview p = of(ai, defender);
        return p != null && p.pointless;
    }

    /** Whether this creature should not attack it: it achieves nothing, or dies for a few points of damage. */
    public static boolean refuses(final Player ai, final Card attacker, final GameEntity defender) {
        final AttackPreview p = of(ai, defender);
        if (p == null) {
            return false;
        }
        if (p.pointless) {
            return true;
        }
        return p.lost.contains(attacker.getId()) && !p.wins && !attacker.hasSVar("SacMe")
                && ComputerUtilCard.evaluateCreature(attacker) > DAMAGE_WORTH * Math.min(p.damage, Math.max(0, attacker.getNetCombatDamage()));
    }

    private static AttackPreview of(final Player ai, final GameEntity defender) {
        if (ai == null || defender == null || ai.getGame().isSimulationCopy() || !(ai.getController() instanceof PlayerControllerAi)
                || !ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().isPlayerTurn(ai) || !couldMatter(ai)) {
            return null;
        }
        final AiController controller = ((PlayerControllerAi) ai.getController()).getAi();
        final Cache cache = controller.getAttackPreviews();
        final String board = board(ai.getGame());
        if (!board.equals(cache.board)) {
            cache.board = board;
            cache.byDefender.clear();
            cache.withoutAttack = null;
        }
        final int key = defender instanceof Player ? -1 - defender.getId() : defender.getId();
        if (!cache.byDefender.containsKey(key)) {
            final Random saved = MyRandom.getRandom();
            AttackPreview p = null;
            try {
                MyRandom.setRandom(new Random(key));
                p = play(ai, defender, cache);
            } catch (final AITimeoutTracker.Expired e) {
                throw e;
            } catch (final RuntimeException e) {
                p = null; // cannot be tried: left to the combat logic
            } finally {
                MyRandom.setRandom(saved);
            }
            cache.byDefender.put(key, p);
        }
        return cache.byDefender.get(key);
    }

    private static AttackPreview play(final Player ai, final GameEntity defender, final Cache cache) {
        final Map<Card, GameEntity> attack = new LinkedHashMap<>();
        for (final Card c : ai.getCreaturesInPlay()) {
            if (CombatUtil.canAttack(c, defender)) {
                attack.put(c, defender);
            }
        }
        if (attack.isEmpty()) {
            return null;
        }
        if (cache.withoutAttack == null) {
            cache.withoutAttack = afterCombat(ai, Collections.emptyMap()).lines;
        }
        final After after = afterCombat(ai, attack);
        final Set<Integer> lost = new HashSet<>();
        for (final Card c : attack.keySet()) {
            if (after.copy.getCardsIn(ZoneType.Battlefield).stream().noneMatch(x -> x.getId() == c.getId())) {
                lost.add(c.getId());
            }
        }
        int damage = 0;
        boolean wins = after.copy.isGameOver();
        if (defender instanceof Player) {
            final Player d = after.copy.getPlayer(defender.getId());
            damage = Math.max(0, ((Player) defender).getLife() - d.getLife());
            // nobody blocked in the preview: it only counts as a kill when nobody can
            wins |= !d.isInGame() && !((Player) defender).getCreaturesInPlay().anyMatch(c -> !c.isTapped());
        }
        return new AttackPreview(after.lines.equals(cache.withoutAttack), lost, damage, wins);
    }

    private static final class After {
        private final Game copy;
        private final Set<String> lines;

        private After(final Game copy, final Set<String> lines) {
            this.copy = copy;
            this.lines = lines;
        }
    }

    /** Plays this turn's combat with these attackers and no blocks on a copy. */
    private static After afterCombat(final Player ai, final Map<Card, GameEntity> attack) {
        final GameSimulator sim = GameSimulator.forRollout(ai.getGame(), ai, false);
        final Game copy = sim.getSimulatedGameState();
        final Player simAi = sim.getSimulatedAiPlayer();
        for (final Player opp : simAi.getOpponents()) {
            opp.getCreaturesInPlay().forEach(c -> c.setTapped(true)); // nobody blocks
        }
        final Map<Card, GameEntity> mapped = new LinkedHashMap<>();
        attack.forEach((c, d) -> mapped.put((Card) sim.getGameCopier().find(c), (GameEntity) sim.getGameCopier().find(d)));
        copy.getPhaseHandler().devModeSet(PhaseType.MAIN1, simAi, copy.getPhaseHandler().getTurn());
        ((PlayerControllerAi) simAi.getController()).getAi().setAttackOverride(mapped);
        copy.getPhaseHandler().devAdvanceToPhase(PhaseType.MAIN2, () -> {
            final Player opp = simAi.getWeakestOpponent();
            GameSimulator.resolveStack(copy, opp != null ? opp : simAi);
        });
        simAi.getCreaturesInPlay().forEach(c -> c.setTapped(false)); // having attacked is not an achievement
        return new After(copy, StateDigest.of(copy, null));
    }

    /** Whether anything in play has something to say about combat damage or attacks. */
    private static boolean couldMatter(final Player ai) {
        for (final Card c : ai.getGame().getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
            for (final ReplacementEffect re : c.getReplacementEffects()) {
                if (REPLACEMENTS.contains(re.getMode())) {
                    return true;
                }
            }
            for (final StaticAbility st : c.getStaticAbilities()) {
                if (STATICS.stream().anyMatch(st::checkMode)) {
                    return true;
                }
            }
            if (c.getController().isOpponentOf(ai) || c.isAura()) {
                for (final Trigger t : c.getTriggers()) {
                    if (TRIGGERS.contains(t.getMode())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static String board(final Game game) {
        final StringBuilder b = new StringBuilder().append(game.getPhaseHandler().getTurn());
        for (final Player p : game.getPlayers()) {
            b.append('|').append(p.getLife());
        }
        for (final Card c : game.getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES)) {
            b.append(',').append(c.getId()).append(c.isTapped() ? "t" : "").append(c.isCreature() ? c.getNetPower() : "");
        }
        return b.toString();
    }

    /**
     * A planeswalker worth attacking: one that can die of it. With Sanctum Lurker in play they stay at zero loyalty and
     * climb back up, so an attack only buys something when it stops an ultimate that is one activation away.
     */
    public static boolean isWorthwhilePlaneswalker(final Card pw) {
        final int loyalty = pw.getCurrentLoyalty();
        return loyalty > 0 && (!cannotDieOfDamage(pw) || aboutToUltimate(pw, loyalty));
    }

    /** A planeswalker that stays in play without loyalty: no amount of damage gets rid of it. */
    public static boolean cannotDieOfDamage(final Card pw) {
        return pw.isPlaneswalker() && !pw.isCreature() && pw.ignorePlaneswalkerZeroLoyaltyRule();
    }

    private static boolean aboutToUltimate(final Card pw, final int loyalty) {
        for (final SpellAbility sa : pw.getSpellAbilities()) {
            if (!sa.hasParam("Ultimate") || sa.getPayCosts() == null) {
                continue;
            }
            final forge.game.cost.CostRemoveCounter cost = sa.getPayCosts().getCostPartByType(forge.game.cost.CostRemoveCounter.class);
            final Integer needed = cost == null ? null : cost.convertAmount();
            if (needed != null && needed > 0 && needed - loyalty <= 1) {
                return true;
            }
        }
        return false;
    }
}
