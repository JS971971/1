package forge.gamemodes.nights;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.common.eventbus.Subscribe;

import forge.game.Game;
import forge.game.card.CardView;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.GameLossReason;
import forge.game.player.Player;
import forge.game.player.PlayerView;

/** Watches a game and writes down who went out when, and because of whom. */
public final class NightLedger {
    private final Game game;
    private final Map<Integer, Integer> lastHurtBy = new HashMap<>();
    private final Map<Integer, Integer> outOnTurn = new HashMap<>();
    private final Map<Integer, Integer> attackedOn = new HashMap<>();
    private final Map<Integer, Integer> mostCreatures = new HashMap<>();
    private final Map<Integer, Integer> turnsOf = new HashMap<>();
    private int turnOwner = -1;

    public NightLedger(final Game game) {
        this.game = game;
        game.subscribeToEvents(this);
    }

    @Subscribe
    public void onDamage(final GameEventPlayerDamaged ev) {
        final CardView source = ev.source();
        final PlayerView from = source == null ? null : source.getController();
        if (from != null && ev.target() != null && from.getId() != ev.target().getId() && ev.amount() > 0) {
            lastHurtBy.put(ev.target().getId(), from.getId());
            if (ev.combat()) {
                attackedOn.put(ev.target().getId(), turn());
            }
        }
    }

    @Subscribe
    public void onTurn(final GameEventTurnBegan ev) {
        look(turn() - 1);
        turnOwner = ev.turnOwner() == null ? -1 : ev.turnOwner().getId();
        turnsOf.merge(turnOwner, 1, Integer::sum);
    }

    private int turn() {
        return game.getPhaseHandler().getTurn();
    }

    /** Notes who is gone since the last look. */
    private void look(final int turn) {
        for (final Player p : game.getRegisteredPlayers()) {
            if (!won(p) && (!p.isInGame() || p.hasLost())) {
                outOnTurn.putIfAbsent(p.getId(), Math.max(1, turn));
            } else {
                mostCreatures.merge(p.getId(), p.getCreaturesInPlay().size(), Math::max);
            }
        }
    }

    /** The report, once the game is over (or was left early: then life totals decide among those who are left). */
    public NightReport report() {
        final int owner = turnOwner;
        look(turn());
        final NightReport r = new NightReport();
        r.turns = turn();
        r.rounds = turnsOf.values().stream().mapToInt(Integer::intValue).max().orElse(1);
        final List<Player> order = new ArrayList<>();
        game.getRegisteredPlayers().forEach(order::add);
        order.sort(Comparator.comparingInt((Player p) -> won(p) ? 0 : p.hasLost() || !p.isInGame() ? 2 : 1)
                .thenComparingInt(p -> -outOnTurn.getOrDefault(p.getId(), Integer.MAX_VALUE)).thenComparingInt(p -> -p.getLife()));
        int place = 1;
        int lastTurnOut = 0;
        boolean attacked = false;
        for (final Player p : order) {
            final NightReport.Seat s = new NightReport.Seat();
            s.name = p.getName();
            s.place = place++;
            s.life = p.getLife();
            s.outOnTurn = outOnTurn.getOrDefault(p.getId(), 0);
            s.mostCreatures = mostCreatures.getOrDefault(p.getId(), 0);
            if (s.place > 1 && s.outOnTurn > 0) {
                final GameLossReason why = p.getOutcome() == null ? null : p.getOutcome().lossState;
                s.commanderDamage = why == GameLossReason.CommanderDamage;
                // a drain, a mill or a "you win the game" hurts nobody in the way of damage: it was the player whose turn it was
                Integer by = lastHurtBy.get(p.getId());
                final boolean damage = why == GameLossReason.CommanderDamage || why == GameLossReason.LifeReachedZero || why == GameLossReason.Poisoned;
                if (why == GameLossReason.OpponentWon && !order.isEmpty()) {
                    by = order.get(0).getId();
                } else if (!damage && s.outOnTurn == r.turns) {
                    by = owner;
                }
                final Integer killer = why == GameLossReason.Conceded ? null : by;
                if (killer != null && killer != p.getId()) {
                    s.knockedOutBy = order.stream().filter(o -> o.getId() == killer).map(Player::getName).findFirst().orElse("");
                }
                if (s.outOnTurn == r.turns) {
                    lastTurnOut++;
                    attacked |= attackedOn.getOrDefault(p.getId(), 0) == r.turns;
                }
            }
            r.seats.add(s);
        }
        r.comboFinish = lastTurnOut >= 2 && !attacked;
        return r;
    }

    private static boolean won(final Player p) {
        return p.getOutcome() != null && p.getOutcome().hasWon();
    }
}
