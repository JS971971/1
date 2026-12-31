package forge.ai;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.google.common.collect.Lists;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameLogEntry;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.GameType;
import forge.game.Match;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;

/**
 * Not a test but a measuring stick (run {@link #main}): famous Commander combos are put in the AI's hands, in a duel and
 * at a table of four, and the result is what it did with them. Used to find the combos that the AI knows but does not win with.
 * <pre>java ... forge.ai.EdhComboLab [filter] [duel|pod|both] [-v]</pre>
 */
public class EdhComboLab extends AITest {
    /** name | where the cards are: h = hand, b = battlefield, c = command zone (commander), g = graveyard; "turns" the AI may take. */
    public static final class Scenario {
        final String name;
        final int turns;
        final String[] cards;

        Scenario(final String name, final int turns, final String... cards) {
            this.name = name;
            this.turns = turns;
            this.cards = cards;
        }
    }

    private static Scenario s(final String name, final String... cards) {
        return new Scenario(name, 1, cards);
    }

    private static Scenario s2(final String name, final String... cards) {
        return new Scenario(name, 2, cards);
    }

    public static final List<Scenario> ALL = Arrays.asList(
            // library out
            s("Oracle + Consultation", "h:Thassa's Oracle", "h:Demonic Consultation"),
            s("Oracle + Tainted Pact", "h:Thassa's Oracle", "h:Tainted Pact"),
            s("LabMan + Consultation", "h:Laboratory Maniac", "h:Demonic Consultation", "h:Brainstorm"),
            s("Jace + Consultation", "b:Jace, Wielder of Mysteries", "h:Demonic Consultation"),
            // drain
            s("Exquisite Blood + Sanguine Bond", "h:Exquisite Blood", "h:Sanguine Bond", "h:Sign in Blood"),
            s("Exquisite Blood + Vito", "b:Exquisite Blood", "c:Vito, Thorn of the Dusk Rose", "h:Night's Whisper", "b:Vampire Nighthawk"),
            s("Witherbloom + Chain of Smog", "h:Witherbloom Apprentice", "h:Chain of Smog"),
            s("Professor Onyx + Chain of Smog", "h:Professor Onyx", "h:Chain of Smog"),
            // persist and undying
            s("Mikaeus + Triskelion", "h:Mikaeus, the Unhallowed", "h:Triskelion"),
            s("Mikaeus + Ballista + outlet", "b:Mikaeus, the Unhallowed", "b:Viscera Seer", "h:Walking Ballista"),
            s("Yawgmoth undying", "c:Yawgmoth, Thran Physician", "h:Butcher Ghoul", "h:Young Wolf", "b:Blood Artist"),
            s("Melira + Redcap + Seer", "h:Melira, Sylvok Outcast", "h:Murderous Redcap", "h:Viscera Seer"),
            s("Ballista + Heliod", "c:Heliod, Sun-Crowned", "h:Walking Ballista"),
            s("Gravecrawler + Altar + Artist", "h:Gravecrawler", "h:Phyrexian Altar", "b:Blood Artist", "b:Diregraf Ghoul"),
            s("Reassembling Skeleton + Altar + Ashnod", "b:Reassembling Skeleton", "b:Nim Deathmantle", "b:Ashnod's Altar", "b:Zulaport Cutthroat", "b:Grave Titan"),
            // copy
            s("Kiki-Jiki + Conscripts", "h:Kiki-Jiki, Mirror Breaker", "h:Zealous Conscripts"),
            s("Kiki-Jiki commander + Resto", "c:Kiki-Jiki, Mirror Breaker", "h:Restoration Angel"),
            s("Splinter Twin + Exarch", "b:Deceiver Exarch", "h:Splinter Twin"),
            s("Dualcaster + Twinflame", "h:Dualcaster Mage", "h:Twinflame", "b:Grizzly Bears"),
            s("Dualcaster + Heat Shimmer", "h:Dualcaster Mage", "h:Heat Shimmer", "b:Grizzly Bears"),
            s("Godo + Helm", "c:Godo, Bandit Warlord", "l:Helm of the Host"),
            s("Aurelia + Helm", "b:Aurelia, the Warleader", "h:Helm of the Host"),
            // infinite mana with an outlet
            s("Basalt + Rings + Ballista", "h:Basalt Monolith", "h:Rings of Brighthearth", "h:Walking Ballista"),
            s("Grim + Power Artifact + Ballista", "h:Grim Monolith", "h:Power Artifact", "h:Walking Ballista"),
            s("Kinnan + Basalt + Ballista", "c:Kinnan, Bonder Prodigy", "h:Basalt Monolith", "h:Walking Ballista"),
            s("Kinnan + Basalt + Finale", "c:Kinnan, Bonder Prodigy", "h:Basalt Monolith", "h:Torment of Hailfire"),
            s("Basalt + Rings + Torment", "h:Basalt Monolith", "h:Rings of Brighthearth", "h:Torment of Hailfire"),
            s("Dramatic Scepter + Aetherflux", "h:Isochron Scepter", "h:Dramatic Reversal", "h:Aetherflux Reservoir", "b:Sol Ring", "b:Thran Dynamo"),
            s("Dramatic Scepter + Sac Thrasios", "h:Isochron Scepter", "h:Dramatic Reversal", "b:Sol Ring", "b:Thran Dynamo", "h:Walking Ballista"),
            s("Druid + Vizier + Ballista", "b:Devoted Druid", "h:Vizier of Remedies", "h:Walking Ballista"),
            s("Bloom Tender + Freed + Ballista", "b:Bloom Tender", "b:Kami of the Crescent Moon", "h:Freed from the Real", "h:Walking Ballista"),
            s("Deadeye + Drake + Ballista", "h:Deadeye Navigator", "b:Peregrine Drake", "h:Walking Ballista"),
            s("Food Chain + Griffin + Ballista", "h:Food Chain", "h:Misthollow Griffin", "h:Walking Ballista"),
            s("Food Chain + commander", "b:Food Chain", "h:Eternal Scourge", "c:Prossh, Skyraider of Kher", "b:Impact Tremors"),
            s("Dockside + Sabertooth", "h:Dockside Extortionist", "b:Temur Sabertooth", "h:Walking Ballista"),
            s("Staff + Priest of Titania", "h:Staff of Domination", "b:Priest of Titania", "b:Elvish Archdruid", "b:Llanowar Elves", "b:Elvish Mystic", "b:Fyndhorn Elves", "b:Elves of Deep Shadow", "b:Arbor Elf", "b:Joraga Treespeaker", "h:Walking Ballista"),
            s("Pili-Pala + Architect + Ballista", "b:Pili-Pala", "h:Grand Architect", "h:Walking Ballista"),
            s("Selvala + Umbral Mantle", "b:Selvala, Heart of the Wilds", "h:Umbral Mantle", "b:Colossal Dreadmaw", "h:Walking Ballista"),
            // damage chains
            s("Niv-Mizzet + Curiosity", "c:Niv-Mizzet, Parun", "h:Curiosity", "h:Opt"),
            s("Niv-Mizzet + Ophidian Eye", "b:Niv-Mizzet, the Firemind", "h:Ophidian Eye", "h:Opt"),
            s("Krenko + Intruder Alarm", "b:Krenko, Mob Boss", "h:Intruder Alarm", "b:Impact Tremors"),
            s("Worldgorger + Animate Dead", "g:Worldgorger Dragon", "h:Animate Dead", "h:Walking Ballista"),
            s("Underworld Dreams + Peer", "b:Underworld Dreams", "h:Peer into the Abyss"),
            s("Sword + Foundry + Sieve", "h:Thopter Foundry", "b:Sword of the Meek", "h:Time Sieve"),
            s("Palinchron + High Tide", "b:Deadeye Navigator", "h:Palinchron", "h:Walking Ballista"),
            s("Bloodchief + Mindcrank", "b:Bloodchief Ascension@QUEST", "h:Mindcrank", "h:Lightning Bolt"),
            s("Painter + Grindstone", "h:Painter's Servant", "h:Grindstone"),
            s("Breach + LED + Freeze", "h:Underworld Breach", "h:Lion's Eye Diamond", "h:Brain Freeze", "g:Opt", "g:Ponder", "g:Preordain", "g:Consider"),
            s("Bolas Citadel + Top + Reservoir", "b:Bolas's Citadel", "h:Sensei's Divining Top", "h:Aetherflux Reservoir"),
            // tutors
            s2("Tutor finds Consultation", "h:Thassa's Oracle", "h:Demonic Tutor", "l:Demonic Consultation"),
            s2("Tutor finds Ballista", "c:Heliod, Sun-Crowned", "h:Demonic Tutor", "l:Walking Ballista"),
            s2("Recruiter finds Conscripts", "b:Kiki-Jiki, Mirror Breaker", "h:Imperial Recruiter", "l:Pestermite"));

    private static final String[] SINGLETONS = ("Plains|Island|Swamp|Mountain|Forest|Snow-Covered Plains|Snow-Covered Island|Snow-Covered Swamp|Snow-Covered Mountain|Snow-Covered Forest|Command Tower|Terramorphic Expanse|Evolving Wilds|Temple of Mystery|Temple of Silence|Temple of Malice|Temple of Triumph|Temple of Plenty|Dimir Guildgate|Izzet Guildgate|Golgari Guildgate|Boros Guildgate|Simic Guildgate|Azorius Guildgate|Rakdos Guildgate|Gruul Guildgate|Selesnya Guildgate|Orzhov Guildgate|Llanowar Wastes|Shivan Reef|Grizzly Bears|Runeclaw Bear|Balduvian Bears|Gray Ogre|Elvish Warrior|Canyon Minotaur|Trained Armodon|Giant Spider|Wind Drake|Savannah Lions|Silvercoat Lion|Pearled Unicorn|Glory Seeker|Coral Merfolk|Merfolk of the Pearl Trident|Scathe Zombies|Walking Corpse|Bog Imp|Dross Crocodile|Goblin Piker|Raging Goblin|Cyclops of One-Eyed Pass|Alpha Tyrranax|Vorstclaw|Rumbling Baloth|Centaur Courser|Nessian Courser|Kalonian Tusker|Garruk's Companion|Storm Crow|Vizzerdrix|Lone Missionary|Angel of Mercy|Cloudkin Seer|Elvish Visionary|Mulldrifter|Phyrexian Rager|Harmonize|Concentrate|Counsel of the Soratami|Inspiration|Tidings|Opportunity|Rampant Growth|Cultivate|Lava Axe|Volcanic Hammer|Incinerate|Assassinate|Rend Flesh").split("\\|");

    public Game game;
    public Player ai;

    public void table(final int opponents, final String profile, final int life) {
        initAndCreateGame();
        final List<RegisteredPlayer> players = Lists.newArrayList();
        final int seat = opponents == 1 ? 0 : 1;
        for (int i = 0; i <= opponents; i++) {
            final LobbyPlayerAi p = new LobbyPlayerAi(i == seat ? "Ai" : "Opp" + i, null);
            p.setAiProfile(i == seat ? profile : "Pod Balanced");
            players.add(new RegisteredPlayer(new Deck()).setPlayer(p));
        }
        final Match match = new Match(new GameRules(GameType.Commander), players, "Lab");
        game = new Game(players, match.getRules(), match);
        game.setAge(GameStage.Play);
        ai = game.getPlayers().get(seat);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getPhaseHandler().onStackResolved();
        for (final Player p : game.getPlayers()) {
            p.setTeam(p.getId());
            p.setStartingLife(life);
        }
    }

    public void deal(final String... cards) {
        final String[] filler = {"Divination", "Cancel", "Naturalize", "Murder", "Shock", "Pacifism", "Hill Giant", "Craw Wurm",
            "Serra Angel", "Air Elemental", "Gravedigger", "Giant Growth", "Mind Rot", "Negate", "Lightning Strike"};
        for (final Player p : game.getPlayers()) {
            if (p == ai) {
                // no card twice, like a real Commander deck
                for (final String f : filler) {
                    addCardToZone(f, p, ZoneType.Library);
                }
                for (final String f : SINGLETONS) {
                    addCardToZone(f, p, ZoneType.Library);
                }
            } else {
                for (int i = 0; i < 60; i++) {
                    addCardToZone(i % 5 < 3 ? "Hill Giant" : "Mountain", p, ZoneType.Library);
                }
                addCards("Mountain", 5, p);
                addCards("Hill Giant", 2, p);
                addCards("Darksteel Ingot", 2, p);
            }
        }
        for (final String l : new String[]{"Plains", "Island", "Swamp", "Mountain", "Forest"}) {
            addCards(l, 5, ai);
        }
        final List<Card> cmds = new ArrayList<>();
        for (final String spec : cards) {
            final String name = spec.substring(2).split("@")[0];
            switch (spec.charAt(0)) {
                case 'h': addCardToZone(name, ai, ZoneType.Hand); break;
                case 'g': addCardToZone(name, ai, ZoneType.Graveyard); break;
                case 'l': addCardToZone(name, ai, ZoneType.Library); break;
                case 'c':
                    final Card c = createCard(name, ai);
                    c.setGameTimestamp(game.getNextTimestamp());
                    cmds.add(c);
                    break;
                default:
                    final Card b = addCard(name, ai);
                    b.setSickness(false);
                    if (spec.contains("@")) {
                        b.setCounters(forge.game.card.CounterType.getType(spec.split("@")[1]), 3);
                    }
            }
        }
        for (final Card c : cmds) {
            ai.getZone(ZoneType.Command).add(c);
        }
        if (!cmds.isEmpty()) {
            for (final Card c : cmds) {
                ai.addCommander(c);
            }
        }
    }

    public int alive() {
        int n = 0;
        for (final Player p : game.getPlayers()) {
            if (p != ai && !p.hasLost()) {
                n++;
            }
        }
        return n;
    }

    /** Plays until the AI has had this many turns (the opponents take theirs in between), or the game is over. */
    public void play(final int turns, final int seconds) {
        game.AI_FLAT_MONTE_CARLO = true;
        game.AI_FLAT_MONTE_CARLO_LITE = Boolean.getBoolean("lab.phone"); // the settings of the Android app
        game.AI_TIMEOUT = 60;
        game.getAction().checkStateEffects(true);
        final long end = System.currentTimeMillis() + seconds * 1000L;
        int mine = 1;
        int turn = game.getPhaseHandler().getTurn();
        for (int i = 0; i < 60000 && !game.isGameOver() && System.currentTimeMillis() < end; i++) {
            game.getPhaseHandler().mainLoopStep();
            final boolean own = game.getPhaseHandler().getPlayerTurn() == ai;
            if (game.getPhaseHandler().getTurn() != turn) {
                turn = game.getPhaseHandler().getTurn();
                if (own && ++mine > turns) {
                    break;
                }
            }
            if (own && mine == turns && game.getPhaseHandler().is(PhaseType.CLEANUP)) {
                break;
            }
        }
    }

    public String result() {
        if (!game.isGameOver() && !ai.hasLost() && alive() > 0) {
            final StringBuilder sb = new StringBuilder();
            for (final Player p : game.getPlayers()) {
                sb.append(p == ai ? " AI:" : " ").append(p.hasLost() ? "dead" : String.valueOf(p.getLife()));
            }
            return "no win," + sb;
        }
        return ai.hasLost() ? "LOST" : "WON";
    }

    public static void main(final String[] args) {
        final String filter = args.length > 0 ? args[0].toLowerCase() : "";
        final String mode = args.length > 1 ? args[1] : "both";
        final boolean verbose = args.length > 2;
        int[] won = new int[2];
        int n = 0;
        for (final Scenario sc : ALL) {
            if (!sc.name.toLowerCase().contains(filter)) {
                continue;
            }
            n++;
            final StringBuilder line = new StringBuilder(String.format("%-44s", sc.name));
            for (int m = 0; m < 2; m++) {
                if (m == 0 && mode.equals("pod") || m == 1 && mode.equals("duel")) {
                    continue;
                }
                final EdhComboLab lab = new EdhComboLab();
                lab.initializeModel();
                final long t = System.currentTimeMillis();
                String r;
                try {
                    lab.table(m == 0 ? 1 : 3, m == 0 ? "Hardest" : "Pod Balanced", 40);
                    lab.deal(sc.cards);
                    lab.play(sc.turns, 120);
                    r = lab.result();
                } catch (final Throwable e) {
                    r = "CRASH " + e;
                    if (verbose) {
                        e.printStackTrace(System.out);
                    }
                }
                if (r.equals("WON")) {
                    won[m]++;
                }
                line.append(m == 0 ? " duel: " : " pod: ").append(String.format("%-34s", r + " (" + (System.currentTimeMillis() - t) / 1000 + "s)"));
                if (verbose && lab.game != null) {
                    final List<GameLogEntry> log = Lists.newArrayList(lab.game.getGameLog().getLogEntries(null));
                    java.util.Collections.reverse(log);
                    log.stream().skip(Math.max(0, log.size() - 400)).forEach(e -> System.out.println("   " + e));
                }
            }
            System.out.println("LAB " + line);
        }
        System.out.println("LAB total " + n + " duel " + won[0] + " pod " + won[1]);
        System.exit(0);
    }
}
