package forge.gamemodes.match;

import java.util.ArrayList;
import java.util.List;

import forge.ai.politics.TableMemory;
import forge.ai.politics.TablePolitics;
import forge.ai.politics.TablePolitics.Answer;
import forge.ai.politics.TablePolitics.Reaction;
import forge.ai.politics.TablePolitics.Request;
import forge.game.Game;
import forge.game.player.Player;
import forge.gamemodes.match.input.InputLockUI;
import forge.player.PlayerControllerHuman;

/** Talking to the AI players: asks what is needed, passes it on and shows the answer. Not for the UI thread. */
public final class TableTalkDialog {
    private static final String TITLE = "Table talk";

    private TableTalkDialog() {
    }

    /** @param what the menu entry, or null to choose one */
    public static void show(final PlayerControllerHuman me, final TableTalk what) {
        final TableTalk topic = what != null ? what : me.getGui().oneOrNone(TITLE, List.of(TableTalk.values()));
        if (topic == null) {
            return;
        }
        switch (topic) {
            case REACT -> {
                final TablePolitics table = table(me);
                final Player who = table == null || isBusy(me) ? null : choose(me, "Say something to whom?", table.partners(me.getPlayer()));
                if (who != null) {
                    react(me, table, who);
                }
            }
            case MERCY -> ask(me, Request.MERCY, null);
            case HELP -> ask(me, Request.HELP, null);
            case TRUCE -> ask(me, Request.TRUCE, null);
            case MOODS -> {
                final TablePolitics table = table(me);
                if (table != null) {
                    tell(me, table.moods(me.getPlayer()), "How they feel about you", "Nobody is left to have an opinion.");
                }
            }
            case RECENT -> {
                final TablePolitics table = table(me);
                if (table != null) {
                    tell(me, table.recentTalk(), "What was said", "Nobody has said anything yet.");
                }
            }
            case MEMORY -> tell(me, TableMemory.describe(), "What they remember", "Nothing yet. Characters like Celthric remember a game when it's over.");
            case SETTINGS -> settings(me);
        }
    }

    /** Whether there is anything to say to this player: an AI player at a table with politics. */
    public static boolean canTalkTo(final PlayerControllerHuman me, final Player who) {
        final TablePolitics table = TablePolitics.of(me.getGame());
        return table != null && who != null && me.getGame().getPlayers().size() > 2 && table.partners(me.getPlayer()).contains(who);
    }

    /** Somebody's portrait was clicked: everything that can be said to that player. */
    public static void talkTo(final PlayerControllerHuman me, final Player who) {
        final TablePolitics table = TablePolitics.of(me.getGame());
        if (table == null || isBusy(me)) {
            return;
        }
        // they just did something: that comes first
        if (!table.whatTheyDid(who).isEmpty() && !table.hasSpokenTo(me.getPlayer(), who) && !react(me, table, who)) {
            return;
        }
        final String say = "Say something";
        final String more = "More politics";
        final List<String> choices = new ArrayList<>(List.of(TableTalk.MERCY.toString(), TableTalk.HELP.toString(), TableTalk.TRUCE.toString(),
                TableTalk.RECENT.toString(), more));
        if (table.whatTheyDid(who).isEmpty() && !table.hasSpokenTo(me.getPlayer(), who)) {
            choices.add(0, say);
        }
        final String chosen = me.getGui().oneOrNone(who.getName() + ": " + table.moodAbout(who, me.getPlayer()), choices);
        if (chosen == null || isBusy(me)) {
            return;
        }
        if (chosen.equals(say)) {
            react(me, table, who);
        } else if (chosen.equals(more)) {
            show(me, null);
        } else if (chosen.equals(TableTalk.RECENT.toString())) {
            show(me, TableTalk.RECENT);
        } else {
            ask(me, chosen.equals(TableTalk.MERCY.toString()) ? Request.MERCY : chosen.equals(TableTalk.HELP.toString()) ? Request.HELP : Request.TRUCE, who);
        }
    }

    /**
     * Tell somebody what you think of what they did.
     *
     * @return whether the person would rather do something else than that
     */
    private static boolean react(final PlayerControllerHuman me, final TablePolitics table, final Player who) {
        if (table.hasSpokenTo(me.getPlayer(), who)) {
            me.getGui().message("You've said enough to " + who.getName() + " this turn.", TITLE);
            return false;
        }
        final String deed = table.whatTheyDid(who);
        final String other = "Something else";
        final List<String> choices = new ArrayList<>();
        for (final Reaction r : Reaction.values()) {
            if (!deed.isEmpty() || !r.needsADeed()) {
                choices.add(r.toString());
            }
        }
        if (!deed.isEmpty()) {
            choices.add(other);
        }
        final String chosen = me.getGui().oneOrNone(who.getName() + (deed.isEmpty() ? ": " + table.moodAbout(who, me.getPlayer())
                : " " + deed + ". What do you say?"), choices);
        if (chosen == null || isBusy(me)) {
            return false;
        }
        for (final Reaction r : Reaction.values()) {
            if (r.toString().equals(chosen)) {
                final List<String> heard = table.react(me.getPlayer(), who, r);
                if (!heard.isEmpty()) {
                    me.getGui().message(String.join("\n", heard), who.getName());
                }
                return false;
            }
        }
        return true;
    }

    private static void tell(final PlayerControllerHuman me, final List<String> lines, final String title, final String nothing) {
        // the newest is what somebody wants to read, and a phone has room for a dozen lines
        final List<String> shown = lines.size() > 14 ? lines.subList(lines.size() - 14, lines.size()) : lines;
        me.getGui().message(shown.isEmpty() ? nothing : String.join("\n", shown), title);
    }

    private static TablePolitics table(final PlayerControllerHuman me) {
        final TablePolitics table = TablePolitics.of(me.getGame());
        if (table == null) {
            me.getGui().message(TableMemory.isPoliticsOn() ? "Politics needs at least two AI opponents, and starts with the first turn."
                    : "Politics is switched off. You can turn it on in the politics settings.", TITLE);
        }
        return table;
    }

    /** @param whom the player to ask, or null to choose one */
    private static void ask(final PlayerControllerHuman me, final Request request, final Player whom) {
        final TablePolitics table = table(me);
        if (table == null) {
            return;
        }
        if (isBusy(me)) {
            me.getGui().message("Wait until the game is waiting for you, then ask.", TITLE);
            return;
        }
        final Game game = me.getGame();
        if (game.getPlayers().size() < 3 || !me.getPlayer().isInGame()) {
            me.getGui().message("With only two of you left, all deals are off.", TITLE);
            return;
        }
        final Player ai = whom != null ? whom : choose(me, request == Request.HELP ? "Ask whom for help?" : request == Request.MERCY ? "Ask whom for mercy?" : "Offer whom a truce?",
                table.partners(me.getPlayer()));
        if (ai == null) {
            return;
        }
        Player against = null;
        if (request == Request.HELP) {
            final List<Player> others = new ArrayList<>(me.getPlayer().getOpponents());
            others.remove(ai);
            against = choose(me, "Help against whom?", others);
            if (against == null) {
                return;
            }
        }
        if (isBusy(me)) {
            return; // the game went on while the question was open
        }
        final Answer answer = table.ask(me.getPlayer(), ai, request, against);
        final StringBuilder text = new StringBuilder("\"").append(answer.text()).append("\"");
        if (answer.yes()) {
            text.append("\n\n");
            switch (request) {
                case MERCY -> text.append(ai.getName()).append(" agreed not to attack you on the next attack.");
                case HELP -> text.append(ai.getName()).append(" agreed to go after ").append(against.getName()).append(" for a couple of turns.");
                case TRUCE -> text.append("Neither of you attacks the other for one turn each. If you do, ").append(ai.getName())
                        .append(" will remember, and the others will see it.");
            }
        }
        me.getGui().message(text.toString(), ai.getName());
    }

    /** The AI is thinking or something is being resolved: nothing should look at the game, or change it, from the side. */
    private static boolean isBusy(final PlayerControllerHuman me) {
        return me.getInputProxy().getInput() == null || me.getInputProxy().getInput() instanceof InputLockUI;
    }

    private static Player choose(final PlayerControllerHuman me, final String title, final List<Player> players) {
        if (players.size() < 2) {
            return players.isEmpty() ? null : players.get(0);
        }
        final List<String> names = new ArrayList<>();
        for (final Player p : players) {
            names.add(p.getName() + " (" + p.getLife() + " life)");
        }
        final int chosen = names.indexOf(me.getGui().oneOrNone(title, names));
        return chosen < 0 ? null : players.get(chosen);
    }

    private static void settings(final PlayerControllerHuman me) {
        final String politics = TableMemory.isPoliticsOn() ? "Turn politics off" : "Turn politics on";
        final String memory = TableMemory.isMemoryOn() ? "Stop remembering earlier games" : "Remember earlier games";
        final String forget = "Make everyone forget everything";
        final String chosen = me.getGui().oneOrNone("Politics settings", List.of(politics, memory, forget));
        if (politics.equals(chosen)) {
            TableMemory.setPolitics(!TableMemory.isPoliticsOn());
        } else if (memory.equals(chosen)) {
            TableMemory.setMemory(!TableMemory.isMemoryOn());
        } else if (forget.equals(chosen) && me.getGui().showConfirmDialog("Wipe everything the characters remember about you and each other?", TITLE)) {
            TableMemory.forgetEverything();
        }
    }
}
