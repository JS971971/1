package forge.player;

import java.io.File;

import forge.ai.AiProfileUtil;
import forge.util.FileUtil;

/** The folder with the characters the user made, with a file in it that says how to make one. */
public final class UserCharacters {
    private static final String HOW_TO = """
            Make your own character for the AI: one text file in this folder, named after the character, ending in .ai
            For example "Grandma.ai" with these lines:

            BASE=Pod Controlling
            POLITICS_VOICE=charming
            POLITICS_GRUDGE=150
            POLITICS_MERCY=80
            POLITICS_LOYALTY=100
            POLITICS_TALK=70

            BASE is how the character plays: Pod Balanced, Pod Aggressive, Pod Controlling, Pod Leader Hunter or Pod Opportunist.
            VOICE is how it talks: plain, proud, calm, charming, gruff or dry.
            GRUDGE (0-300) is how much it holds against you, MERCY (0-100) how easily it lets you off,
            LOYALTY (0-100) how likely it keeps its word, TALK (0-100) how often it says something.
            Any other setting from the .ai files in res/ai works here too. Restart the game after adding a file.
            """;

    private UserCharacters() {
    }

    public static void load(final File dir) {
        try {
            final File howTo = new File(dir, "How to make a character.txt");
            if (!howTo.exists() && (dir.isDirectory() || dir.mkdirs())) {
                FileUtil.writeFile(howTo, HOW_TO);
            }
            AiProfileUtil.loadUserCharacters(dir);
        } catch (final RuntimeException e) {
            System.err.println("The characters could not be loaded: " + e);
        }
    }
}
