package forge.gamemodes.nights;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.CardRelationMatrixGenerator;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.deck.DeckgenUtil;
import forge.deck.io.DeckSerializer;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.util.FileSection;

/** Builds the decks of the rivals, tunes them from night to night, and finds the cards that are offered to the person at the screen. */
public final class DeckWorkshop {
    /**
     * Combos that the AI has been seen to win with at a table of four (see EdhComboLab): what a rival may be working on.
     * All the cards that are needed, the ones that give it away last.
     */
    static final List<List<String>> COMBOS = List.of(
            List.of("Thassa's Oracle", "Demonic Consultation"),
            List.of("Thassa's Oracle", "Tainted Pact"),
            List.of("Exquisite Blood", "Sanguine Bond"),
            List.of("Exquisite Blood", "Vito, Thorn of the Dusk Rose"),
            List.of("Witherbloom Apprentice", "Chain of Smog"),
            List.of("Professor Onyx", "Chain of Smog"),
            List.of("Mikaeus, the Unhallowed", "Triskelion"),
            List.of("Viscera Seer", "Murderous Redcap", "Melira, Sylvok Outcast"),
            List.of("Walking Ballista", "Heliod, Sun-Crowned"),
            List.of("Restoration Angel", "Kiki-Jiki, Mirror Breaker"),
            List.of("Zealous Conscripts", "Kiki-Jiki, Mirror Breaker"),
            List.of("Aurelia, the Warleader", "Helm of the Host"),
            List.of("Walking Ballista", "Grim Monolith", "Power Artifact"),
            List.of("Torment of Hailfire", "Basalt Monolith", "Rings of Brighthearth"),
            List.of("Walking Ballista", "Devoted Druid", "Vizier of Remedies"),
            List.of("Walking Ballista", "Bloom Tender", "Freed from the Real"),
            List.of("Walking Ballista", "Peregrine Drake", "Deadeye Navigator"),
            List.of("Walking Ballista", "Misthollow Griffin", "Food Chain"),
            List.of("Aetherflux Reservoir", "Sensei's Divining Top", "Bolas's Citadel"),
            List.of("Zulaport Cutthroat", "Ashnod's Altar", "Nim Deathmantle"),
            List.of("Krenko, Mob Boss", "Impact Tremors", "Intruder Alarm"));

    private static final List<String> TUTORS = List.of("Demonic Tutor", "Vampiric Tutor", "Diabolic Intent", "Enlightened Tutor", "Mystical Tutor",
            "Worldly Tutor", "Eladamri's Call", "Gamble", "Fabricate", "Diabolic Tutor", "Idyllic Tutor", "Chord of Calling");
    private static final List<String> ANSWERS = List.of("Swords to Plowshares", "Path to Exile", "Counterspell", "Swan Song", "Beast Within", "Chaos Warp",
            "Generous Gift", "Anguished Unmaking", "Assassin's Trophy", "Nature's Claim", "Dovin's Veto", "An Offer You Can't Refuse", "Infernal Grasp",
            "Krosan Grip", "Vandalblast", "Pongify", "Rapid Hybridization", "Mortify", "Terminate", "Bedevil", "Arcane Denial", "Negate", "Feed the Swarm");
    private static final List<String> HATE = List.of("Drannith Magistrate", "Aven Mindcensor", "Cursed Totem", "Torpor Orb", "Rule of Law", "Pithing Needle",
            "Grafdigger's Cage", "Damping Sphere", "Collector Ouphe", "Stony Silence", "Notion Thief", "Opposition Agent");
    private static final List<String> WIPES = List.of("Wrath of God", "Damnation", "Blasphemous Act", "Toxic Deluge", "Austere Command", "Cyclonic Rift",
            "Farewell", "Crux of Fate", "Chain Reaction", "Evacuation", "Day of Judgment", "Merciless Eviction", "Oblivion Stone", "Nevinyrral's Disk",
            "Ezuri's Predation", "Starstorm");
    private static final List<String> STAPLES = List.of("Sol Ring", "Arcane Signet", "Lightning Greaves", "Swiftfoot Boots", "Rhystic Study", "Mystic Remora",
            "Smothering Tithe", "Phyrexian Arena", "Esper Sentinel", "Sylvan Library", "Skullclamp", "Beast Whisperer", "Guardian Project", "Faithless Looting",
            "Wheel of Fortune", "Night's Whisper", "Sign in Blood", "Cultivate", "Kodama's Reach", "Nature's Lore", "Three Visits", "Mind Stone",
            "Thought Vessel", "Fellwar Stone", "Solemn Simulacrum", "Heroic Intervention", "Teferi's Protection", "Eternal Witness", "Reanimate",
            "Animate Dead", "Jeska's Will", "Deflecting Swat", "Fierce Guardianship", "Deadly Rollick", "Toxic Deluge");

    private DeckWorkshop() {
    }

    // ---- decks as text -------------------------------------------------------------------------------------------------

    public static Deck read(final List<String> lines) {
        final Map<String, List<String>> sections = FileSection.parseSections(lines);
        return DeckSerializer.fromSections(sections);
    }

    public static List<String> write(final Deck deck) {
        final List<String> lines = new ArrayList<>();
        DeckSerializer.serializeDeck(deck).forEach(part -> lines.addAll(Arrays.asList(part.split("\\r?\\n")))); // a section comes as one piece
        return lines;
    }

    public static String commanderOf(final Deck deck) {
        final List<PaperCard> all = deck.getCommanders();
        return all.isEmpty() ? "" : String.join(" & ", all.stream().map(PaperCard::getName).collect(Collectors.toList()));
    }

    static ColorSet identity(final Deck deck) {
        byte colors = 0;
        for (final PaperCard c : deck.getCommanders()) {
            colors |= c.getRules().getColorIdentity().getColor();
        }
        return ColorSet.fromMask(colors);
    }

    static PaperCard card(final String name) {
        return FModel.getMagicDb().getCommonCards().getCard(name);
    }

    private static Set<String> names(final Deck deck) {
        final Set<String> out = new HashSet<>();
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            out.add(e.getKey().getName());
        }
        deck.getCommanders().forEach(c -> out.add(c.getName()));
        return out;
    }

    private static boolean fits(final PaperCard c, final ColorSet identity, final Set<String> have) {
        return c != null && !have.contains(c.getName()) && DeckFormat.Commander.isLegalCard(c)
                && c.getRules().getColorIdentity().hasNoColorsExcept(identity);
    }

    // ---- what goes with a commander --------------------------------------------------------------------------------------

    private static Map<String, List<Map.Entry<PaperCard, Integer>>> pools() {
        final String key = DeckFormat.Commander.toString();
        if (!CardRelationMatrixGenerator.cardPools.containsKey(key)) {
            try {
                CardRelationMatrixGenerator.initializeFormat(DeckFormat.Commander);
            } catch (final RuntimeException e) {
                System.err.println("Commander Nights: no deck statistics, decks are made from the preconstructed ones: " + e);
            }
        }
        final Map<String, List<Map.Entry<PaperCard, Integer>>> pools = CardRelationMatrixGenerator.cardPools.get(key);
        return pools == null ? Map.of() : pools;
    }

    /** How often each card is played with the commander, for those that are. */
    private static Map<String, Integer> popularity(final Deck deck) {
        final Map<String, Integer> out = new HashMap<>();
        for (final PaperCard cmdr : deck.getCommanders()) {
            for (final Map.Entry<PaperCard, Integer> e : pools().getOrDefault(cmdr.getName(), List.of())) {
                out.merge(e.getKey().getName(), e.getValue(), Math::max);
            }
        }
        return out;
    }

    // ---- the rivals' decks -----------------------------------------------------------------------------------------------

    /** The colours a character likes; any deck that has one of them will do. */
    private static String taste(final String character) {
        switch (character) {
            case "Celthric": return "WR";
            case "Sutlin": return "WU";
            case "Augusta": return "BU";
            case "Garrick": return "RG";
            case "Mirelle": return "BG";
            default: return "WUBRG";
        }
    }

    /** A deck for a rival: a commander of the character's taste that enough is known about, else a preconstructed deck. */
    static Deck build(final String character, final RuleZero rule, final Set<String> takenCommanders, final Random random) {
        final byte taste = ColorSet.fromNames(taste(character).toCharArray()).getColor();
        final List<PaperCard> commanders = new ArrayList<>();
        if (rule != RuleZero.KITCHEN_TABLE) {
            for (final Map.Entry<String, List<Map.Entry<PaperCard, Integer>>> e : pools().entrySet()) {
                final PaperCard c = e.getValue().size() < 90 ? null : card(e.getKey());
                if (c != null && !takenCommanders.contains(c.getName()) && !c.getRules().getAiHints().getRemAIDecks()
                        && (c.getRules().getColorIdentity().getColor() & taste) != 0 && !c.getRules().canBePartnerCommander()) {
                    commanders.add(c);
                }
            }
        }
        commanders.sort(Comparator.comparing(PaperCard::getName));
        Collections.shuffle(commanders, random);
        for (int i = 0; i < Math.min(6, commanders.size()); i++) {
            try {
                final Deck deck = DeckgenUtil.generateRandomCommanderDeck(commanders.get(i), DeckFormat.Commander, true, true, rule.bracket());
                if (deck != null && !deck.getCommanders().isEmpty() && DeckFormat.Commander.getDeckConformanceProblem(deck) == null) {
                    return deck;
                }
            } catch (final RuntimeException e) {
                System.err.println("Commander Nights: no deck for " + commanders.get(i) + ": " + e);
            }
        }
        final List<Deck> precons = new ArrayList<>();
        for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
            // some have cards that Forge does not know yet and are short of them
            if (!d.getCommanders().isEmpty() && DeckFormat.Commander.getDeckConformanceProblem(d) == null && !takenCommanders.contains(commanderOf(d)) && (identity(d).getColor() & taste) != 0) {
                precons.add(d);
            }
        }
        precons.sort(Comparator.comparing(Deck::getName));
        if (precons.isEmpty()) {
            return DeckgenUtil.getRandomCommanderPreconDeck();
        }
        return new Deck(precons.get(random.nextInt(precons.size())));
    }

    /** A combo that goes into the deck, the commander being allowed to be a part of it; empty when there is none in its colours. */
    static List<String> comboFor(final Deck deck, final Set<List<String>> taken, final Random random) {
        final ColorSet identity = identity(deck);
        final Set<String> have = names(deck);
        final List<List<String>> fitting = new ArrayList<>();
        for (final List<String> combo : COMBOS) {
            if (!taken.contains(combo) && combo.stream().allMatch(n -> have.contains(n) || fits(card(n), identity, Set.of()))) {
                fitting.add(combo);
            }
        }
        // one that is half there already is the obvious one to finish
        fitting.sort(Comparator.comparingLong(c -> c.stream().filter(n -> !have.contains(n)).count()));
        return fitting.isEmpty() ? List.of() : new ArrayList<>(fitting.get(random.nextInt(Math.min(3, fitting.size()))));
    }

    /** Puts a card in for the one the deck misses least. Returns the name of the card that went out, or null when nothing changed. */
    static String swapIn(final Deck deck, final PaperCard in, final List<String> keep) {
        final List<PaperCard> out = cuts(deck, keep);
        if (in == null || out.isEmpty() || names(deck).contains(in.getName())) {
            return null;
        }
        PaperCard cut = out.get(0);
        for (final PaperCard c : out.subList(0, Math.min(12, out.size()))) {
            if (Math.abs(c.getRules().getManaCost().getCMC() - in.getRules().getManaCost().getCMC()) <= 1) {
                cut = c; // of about the same cost, so that the deck does not get slower and slower
                break;
            }
        }
        swap(deck, cut.getName(), in);
        return cut.getName();
    }

    static void swap(final Deck deck, final String out, final PaperCard in) {
        final CardPool main = deck.getOrCreate(DeckSection.Main);
        for (final Map.Entry<PaperCard, Integer> e : main) {
            if (e.getKey().getName().equals(out)) {
                main.remove(e.getKey());
                main.add(in);
                return;
            }
        }
    }

    /** The cards of a deck that could go, those it misses least first: no lands, no commander, nothing that is to be kept. */
    static List<PaperCard> cuts(final Deck deck, final List<String> keep) {
        final Map<String, Integer> popular = popularity(deck);
        final Set<String> staples = new HashSet<>(STAPLES);
        final List<PaperCard> out = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard c = e.getKey();
            if (!c.getRules().getType().isLand() && !keep.contains(c.getName())) {
                out.add(c);
            }
        }
        out.sort(Comparator.comparingInt((PaperCard c) -> popular.getOrDefault(c.getName(), 0) + (staples.contains(c.getName()) ? 1000 : 0))
                .thenComparingInt(c -> -c.getRules().getManaCost().getCMC()).thenComparing(PaperCard::getName));
        return out;
    }

    /**
     * What a rival does between two nights: a card of the combo it is after, a tutor when the combo is whole, answers to what
     * it lost to, and cards that go with its commander.
     */
    static List<String> tune(final Season season, final Season.Member m, final NightReport report, final int changes, final Random random) {
        final Deck deck = read(m.deck);
        final ColorSet identity = identity(deck);
        final List<String> news = new ArrayList<>();
        int left = changes;
        final boolean strong = season.ruleZero == RuleZero.NO_HOLDS_BARRED;
        if (season.ruleZero.combos() && m.plan.isEmpty() && (strong || season.night >= 2)) {
            final Set<List<String>> taken = new HashSet<>();
            season.rivals.forEach(r -> taken.add(r.plan));
            m.plan = new ArrayList<>(comboFor(deck, taken, random));
        }
        for (final String piece : m.plan) {
            if (left > 0 && !names(deck).contains(piece)) {
                if (swapIn(deck, card(piece), m.plan) != null) {
                    news.add(piece);
                    left--;
                }
                break; // one a night: there is time to notice
            }
        }
        m.planHave = (int) m.plan.stream().filter(names(deck)::contains).count();
        final List<String> wanted = new ArrayList<>();
        if (!m.plan.isEmpty() && m.planHave == m.plan.size()) {
            wanted.addAll(shuffled(TUTORS, random).subList(0, strong ? 4 : 2));
        }
        final NightReport.Seat winner = report == null ? null : report.winner();
        if (winner != null && !winner.name.equals(m.name)) {
            if (report.comboFinish) {
                wanted.addAll(shuffled(strong ? HATE : ANSWERS, random).subList(0, 4));
            } else if (winner.mostCreatures >= 8) {
                wanted.addAll(shuffled(WIPES, random).subList(0, 4));
            } else {
                wanted.addAll(shuffled(ANSWERS, random).subList(0, 3));
            }
        }
        final Map<String, Integer> popular = popularity(deck);
        final List<String> best = new ArrayList<>(popular.keySet());
        best.sort(Comparator.comparingInt((String n) -> -popular.get(n)).thenComparing(n -> n));
        wanted.addAll(best);
        wanted.addAll(shuffled(STAPLES, random));
        for (final String n : wanted) {
            final PaperCard c = left > 0 && !names(deck).contains(n) ? card(n) : null;
            if (fits(c, identity, names(deck)) && !c.getRules().getType().isLand() && (strong || !c.getRules().getAiHints().getRemAIDecks())
                    && swapIn(deck, c, m.plan) != null) {
                news.add(n);
                left--;
            }
        }
        m.deck = write(deck);
        m.lastChanges = news;
        return news;
    }

    private static List<String> shuffled(final List<String> list, final Random random) {
        final List<String> out = new ArrayList<>(list);
        Collections.shuffle(out, random);
        return out;
    }

    // ---- what the person is offered ---------------------------------------------------------------------------------------

    static List<Season.Offer> offers(final Season season, final NightReport report, final int count, final Random random) {
        final Deck deck = read(season.you.deck);
        final ColorSet identity = identity(deck);
        final Set<String> have = names(deck);
        final List<Season.Offer> out = new ArrayList<>();
        final NightReport.Seat winner = report.winner();
        final boolean won = winner != null && winner.name.equals(season.you.name);

        // the missing card of a combo that is all but there, when the group plays with combos
        if (season.ruleZero.combos()) {
            for (final List<String> combo : shuffledCombos(random)) {
                final List<String> missing = combo.stream().filter(n -> !have.contains(n)).collect(Collectors.toList());
                if (missing.size() == 1 && add(out, missing.get(0), Season.OfferKind.COMBO, "with " + String.join(" and ",
                        combo.stream().filter(have::contains).collect(Collectors.toList())), identity, have)) {
                    break;
                }
            }
        }
        // from the decks of those you knocked out
        for (final NightReport.Seat s : report.seats) {
            final Season.Member loser = season.member(s.name);
            if (season.you.name.equals(s.knockedOutBy) && loser != null && !loser.isYou()) {
                final Deck theirs = read(loser.deck);
                final Map<String, Integer> popular = popularity(theirs);
                final List<String> best = new ArrayList<>(names(theirs));
                Collections.shuffle(best, random);
                best.sort(Comparator.comparingInt(n -> -popular.getOrDefault(n, 0) / 4));
                for (final String n : best) {
                    if (add(out, n, Season.OfferKind.LOOT, "from " + loser.name, identity, have)) {
                        break;
                    }
                }
            }
        }
        if (!won) {
            final List<String> answers = report.comboFinish ? ANSWERS : winner != null && winner.mostCreatures >= 8 ? WIPES : ANSWERS;
            for (final String n : shuffled(answers, random)) {
                if (add(out, n, Season.OfferKind.ANSWER, winner == null ? "" : "with regards to " + winner.name, identity, have)) {
                    break;
                }
            }
        }
        final Map<String, Integer> popular = popularity(deck);
        final List<String> best = new ArrayList<>(popular.keySet());
        best.sort(Comparator.comparingInt((String n) -> -popular.get(n)).thenComparing(n -> n));
        final List<String> top = new ArrayList<>(best.subList(0, Math.min(60, best.size())));
        Collections.shuffle(top, random);
        for (final String n : top) {
            if (out.size() >= count - 1) {
                break;
            }
            add(out, n, Season.OfferKind.SYNERGY, "", identity, have);
        }
        for (final String n : shuffled(STAPLES, random)) {
            if (out.size() >= count) {
                break;
            }
            add(out, n, Season.OfferKind.STAPLE, "", identity, have);
        }
        return new ArrayList<>(out.subList(0, Math.min(count, out.size())));
    }

    private static List<List<String>> shuffledCombos(final Random random) {
        final List<List<String>> all = new ArrayList<>(COMBOS);
        Collections.shuffle(all, random);
        return all;
    }

    private static boolean add(final List<Season.Offer> out, final String name, final Season.OfferKind kind, final String note, final ColorSet identity,
                               final Set<String> have) {
        final PaperCard c = card(name);
        if (!fits(c, identity, have) || c.getRules().getType().isLand() || out.stream().anyMatch(o -> o.card.equals(name))) {
            return false;
        }
        final Season.Offer o = new Season.Offer();
        o.card = name;
        o.kind = kind;
        o.note = note;
        out.add(o);
        return true;
    }

    static List<String> comboNames() {
        final List<String> all = new ArrayList<>();
        COMBOS.forEach(all::addAll);
        for (final List<String> l : Arrays.asList(TUTORS, ANSWERS, HATE, WIPES, STAPLES)) {
            all.addAll(l);
        }
        return all;
    }
}
