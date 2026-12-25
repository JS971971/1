package forge.ai.politics;

import forge.ai.AiProfileUtil;
import forge.ai.AiProps;
import forge.game.player.Player;

/**
 * How an AI player gets on with the others at a table: the traits of its profile (see {@link AiProps}, POLITICS_*).
 *
 * @param character name of the character, empty for a profile that is only a way to play; only characters remember earlier games
 * @param voice     the set of lines it speaks (see {@link Lines})
 * @param grudge    percent: how much it holds against those who hurt it
 * @param mercy     0-100: how readily it lets somebody off
 * @param loyalty   0-100: how likely it keeps its word when breaking it would pay
 * @param talk      percent of the occasions it says something
 */
public record Persona(String character, String voice, int grudge, int mercy, int loyalty, int talk) {

    static Persona of(final Player p) {
        return new Persona(AiProfileUtil.getProperty(p, AiProps.POLITICS_CHARACTER), AiProfileUtil.getProperty(p, AiProps.POLITICS_VOICE),
                number(p, AiProps.POLITICS_GRUDGE, 300), number(p, AiProps.POLITICS_MERCY, 100),
                number(p, AiProps.POLITICS_LOYALTY, 100), number(p, AiProps.POLITICS_TALK, 100));
    }

    public boolean isCharacter() {
        return !character.isEmpty();
    }

    private static int number(final Player p, final AiProps prop, final int max) {
        try {
            return Math.max(0, Math.min(max, AiProfileUtil.getIntProperty(p, prop)));
        } catch (final NumberFormatException e) {
            return Integer.parseInt(prop.getDefault()); // a typo in a profile somebody wrote themselves
        }
    }
}
