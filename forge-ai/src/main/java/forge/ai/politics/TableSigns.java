package forge.ai.politics;

import java.util.Map;

/**
 * What a person can see of the politics at a glance: a face on the portrait of each AI player. Kept apart from the game,
 * because the screen draws it many times a second and must not wait for a player who is thinking.
 */
public final class TableSigns {
    public enum Mood { ANGRY, ANNOYED, NEUTRAL, FRIENDLY }

    /**
     * @param mood  how the player feels about the person at the screen
     * @param peace whether the player promised not to attack them
     * @param text  the same in words
     * @param deed  what they just did to that person, who has not said anything about it yet; empty for nothing
     */
    public record Sign(Mood mood, boolean peace, String text, String deed) {
    }

    private static volatile int game = -1;
    private static volatile Map<Integer, Sign> signs = Map.of();
    private static volatile Runnable repaint;

    private TableSigns() {
    }

    /** Called, on any thread, whenever a face changes. */
    public static void setRepaintHook(final Runnable hook) {
        repaint = hook;
    }

    /** The face on a player's portrait, or null for none. */
    public static Sign get(final int gameId, final int playerId) {
        return gameId == game && TableMemory.isPoliticsOn() ? signs.get(playerId) : null;
    }

    static void show(final int gameId, final Map<Integer, Sign> now) {
        if (gameId == game && now.equals(signs)) {
            return;
        }
        signs = Map.copyOf(now);
        game = gameId;
        redraw();
    }

    static void redraw() {
        final Runnable hook = repaint;
        if (hook != null) {
            hook.run();
        }
    }

    static Mood moodOf(final double feeling) {
        return feeling <= -30 ? Mood.ANGRY : feeling <= -12 ? Mood.ANNOYED : feeling < 12 ? Mood.NEUTRAL : Mood.FRIENDLY;
    }
}
