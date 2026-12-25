package forge.gui.card.creator;

/** The counters offered by the form. The engine knows many more; the script box takes any of them. */
public enum CounterKind {
    P1P1("+1/+1"), M1M1("-1/-1"), CHARGE("charge"), LOYALTY("loyalty"), STUN("stun"), SHIELD("shield"), LORE("lore"),
    TIME("time"), OIL("oil"), VERSE("verse"), Flying("flying"), Trample("trample"), Lifelink("lifelink"),
    Deathtouch("deathtouch"), Indestructible("indestructible"), Hexproof("hexproof");

    private final String label;

    CounterKind(final String label) {
        this.label = label;
    }

    @Override
    public String toString() {
        return label;
    }

    static String textOf(final String script) {
        for (final CounterKind k : values()) {
            if (k.name().equals(script)) {
                return k.label;
            }
        }
        return script.toLowerCase(java.util.Locale.ROOT);
    }
}
