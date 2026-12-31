package forge.gamemodes.nights;

import java.util.ArrayList;
import java.util.List;

/** A season of Commander Nights: the group, their decks, where everybody stands and what happened so far. Saved as it is. */
public final class Season {
    /** Nights before the final. */
    public static final int NIGHTS = 8;
    public static final int GUESTS = 3;

    public enum Stage {
        /** Pick one of tonight's tables. */ INVITATIONS,
        /** Something was won: pick a card and what it replaces. */ SPOILS,
        /** The season is over. */ OVER
    }

    /** Somebody in the group. */
    public static final class Member {
        public String name;
        /** The AI profile, empty for the person at the screen. */
        public String character = "";
        public String commander = "";
        /** The deck in Forge's own text format. */
        public List<String> deck = new ArrayList<>();
        public int points;
        public int wins;
        public int knockouts;
        public int nightsPlayed;
        /** The combo that is being put together: all of its cards, and how many are in the deck by now. */
        public List<String> plan = new ArrayList<>();
        public int planHave;
        /** What changed in the deck last. */
        public List<String> lastChanges = new ArrayList<>();
        public boolean reigning;
        public int avatar;

        public boolean isYou() {
            return character.isEmpty();
        }
    }

    /** One of the tables of a night. */
    public static final class Table {
        public List<String> guests = new ArrayList<>();
        public HouseRule rule = HouseRule.NONE;
        public NightGoal goal = NightGoal.LAST_TWO;
        public String target = "";
    }

    public enum OfferKind {
        SYNERGY("Fits your commander"), ANSWER("Stops what beat you"), COMBO("Completes a combo"), LOOT("From a deck you beat"), STAPLE("Good in any deck");

        public final String text;

        OfferKind(final String text) {
            this.text = text;
        }
    }

    /** A card to be had after a night. */
    public static final class Offer {
        public String card;
        public OfferKind kind = OfferKind.SYNERGY;
        public String note = "";
    }

    public int number = 1;
    /** 1 to {@link #NIGHTS}, one more is the final. */
    public int night = 1;
    public RuleZero ruleZero = RuleZero.TUNED;
    public Stage stage = Stage.INVITATIONS;
    public Member you;
    public List<Member> rivals = new ArrayList<>();
    public List<Table> tables = new ArrayList<>();
    public List<Offer> offers = new ArrayList<>();
    /** How many of the offers may still be taken tonight. */
    public int picks;
    /** What happened, the newest first. */
    public List<String> chronicle = new ArrayList<>();
    /** The champions of earlier seasons, the newest first. */
    public List<String> hallOfFame = new ArrayList<>();

    public boolean isFinal() {
        return night > NIGHTS;
    }

    public List<Member> everybody() {
        final List<Member> all = new ArrayList<>(rivals);
        all.add(you);
        return all;
    }

    /** Everybody, the leader first. */
    public List<Member> standings() {
        final List<Member> all = everybody();
        all.sort((a, b) -> a.points != b.points ? b.points - a.points : a.wins != b.wins ? b.wins - a.wins : b.knockouts - a.knockouts);
        return all;
    }

    public Member member(final String name) {
        for (final Member m : everybody()) {
            if (m.name.equals(name)) {
                return m;
            }
        }
        return null;
    }

    public void tell(final String what) {
        chronicle.add(0, what);
        while (chronicle.size() > 80) {
            chronicle.remove(chronicle.size() - 1);
        }
    }
}
