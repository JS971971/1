package forge.gamemodes.match;

/** What a person can do about the politics of a table: the entries of the menu, on the desktop and on the phone. */
public enum TableTalk {
    REACT("Say something to someone"),
    MERCY("Ask for mercy"),
    HELP("Ask for help against someone"),
    TRUCE("Offer a truce"),
    MOODS("How they feel about you"),
    RECENT("What was said"),
    MEMORY("What they remember from other games"),
    SETTINGS("Politics settings");

    private final String caption;

    TableTalk(final String caption) {
        this.caption = caption;
    }

    @Override
    public String toString() {
        return caption;
    }
}
