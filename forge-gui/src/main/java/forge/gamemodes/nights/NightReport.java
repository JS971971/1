package forge.gamemodes.nights;

import java.util.ArrayList;
import java.util.List;

/** How a night went, as far as the season is concerned. */
public final class NightReport {
    public static final class Seat {
        public String name;
        /** 1 = won. */
        public int place;
        public int life;
        /** Name of whoever knocked them out, empty when it was nobody in particular. */
        public String knockedOutBy = "";
        public boolean commanderDamage;
        /** The turn of the table on which they went out, 0 when they did not. */
        public int outOnTurn;
        /** The most creatures they had at once. */
        public int mostCreatures;
    }

    public final List<Seat> seats = new ArrayList<>();
    /** Turns of the table, all players counted. */
    public int turns;
    /** Turns of the player who had the most. */
    public int rounds;
    /** Whether the last players went out in one turn without having been attacked: somebody had a combo. */
    public boolean comboFinish;

    public Seat seat(final String name) {
        return seats.stream().filter(s -> s.name.equals(name)).findFirst().orElse(null);
    }

    public Seat winner() {
        return seats.stream().filter(s -> s.place == 1).findFirst().orElse(null);
    }

    public int knockouts(final String by) {
        return (int) seats.stream().filter(s -> by.equals(s.knockedOutBy)).count();
    }
}
