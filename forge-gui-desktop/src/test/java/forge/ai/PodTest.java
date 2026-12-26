package forge.ai;

import com.google.common.collect.Lists;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;

import java.util.List;

/** A table of four with 40 life each: the AI under test, and three others with nothing in play yet. */
public abstract class PodTest extends AITest {
    protected static final long LONG = 120000;

    protected Game game;
    protected Player ai;
    protected Player a;
    protected Player b;
    protected Player c;

    /** The AI is about to have its first main phase; everybody has a library to draw from. */
    protected void pod(final String profile, final boolean flatMonteCarlo) {
        initAndCreateGame();
        final List<RegisteredPlayer> players = Lists.newArrayList();
        for (final String name : new String[]{"Anna", "Ai", "Ben", "Cleo"}) {
            final LobbyPlayerAi p = new LobbyPlayerAi(name, null);
            p.setAiProfile("Ai".equals(name) ? profile : "Pod Balanced");
            players.add(new RegisteredPlayer(new Deck()).setPlayer(p));
        }
        final Match match = new Match(new GameRules(GameType.Constructed), players, "Test");
        game = new Game(players, match.getRules(), match);
        game.setAge(GameStage.Play);
        game.AI_FLAT_MONTE_CARLO = flatMonteCarlo;
        a = game.getPlayers().get(0);
        ai = game.getPlayers().get(1);
        b = game.getPlayers().get(2);
        c = game.getPlayers().get(3);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getPhaseHandler().onStackResolved();
        for (final Player p : game.getPlayers()) {
            p.setTeam(p.getId());
            p.setStartingLife(40);
            for (int i = 0; i < 30; i++) {
                addCardToZone("Wastes", p, ZoneType.Library);
            }
        }
    }

    protected Card ready(final String name, final Player p) {
        final Card card = addCard(name, p);
        card.setSickness(false);
        return card;
    }

    protected Card inHand(final String name) {
        return addCardToZone(name, ai, ZoneType.Hand);
    }

    protected void lands(final Player p, final int each, final String... names) {
        for (final String name : names) {
            addCards(name, each, p);
        }
    }

    /** By name: a card that changed zones is a new object. */
    protected boolean onBattlefield(final String name) {
        return game.getCardsIn(ZoneType.Battlefield).stream().anyMatch(x -> x.getName().equals(name));
    }

    protected void playTheTurn() {
        game.getAction().checkStateEffects(true);
        playUntilPhase(game, PhaseType.END_OF_TURN);
    }
}
