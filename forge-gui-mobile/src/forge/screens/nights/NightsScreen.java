package forge.screens.nights;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Align;

import forge.Forge;
import forge.Graphics;
import forge.deck.Deck;
import forge.gamemodes.nights.CommanderNights;
import forge.gamemodes.nights.NightGoal;
import forge.gamemodes.nights.RuleZero;
import forge.gamemodes.nights.Season;
import forge.gui.FThreads;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import forge.screens.FScreen;
import forge.screens.LoadingOverlay;
import forge.screens.home.NewGameMenu;
import forge.screens.nights.NightsPieces.BigPortrait;
import forge.screens.nights.NightsPieces.CardImage;
import forge.screens.nights.NightsPieces.Columns;
import forge.screens.nights.NightsPieces.Control;
import forge.screens.nights.NightsPieces.Line;
import forge.screens.nights.NightsPieces.Person;
import forge.screens.nights.NightsPieces.Piece;
import forge.screens.nights.NightsPieces.Press;
import forge.screens.nights.NightsPieces.Stack;
import forge.screens.nights.NightsPieces.Text;
import forge.toolbox.FComboBox;
import forge.toolbox.FOptionPane;
import forge.toolbox.FScrollPane;
import forge.toolbox.GuiChoose;
import forge.util.MyRandom;
import forge.util.storage.IStorage;

/** Commander Nights on a phone or tablet: the talk before a season, the tables of a night, the spoils, and who stands where. */
public class NightsScreen extends FScreen {
    private static final String TITLE = "Commander Nights";

    /** A deck in the list before a season. */
    private static final class Choice {
        private final Deck deck;
        private final String label;

        private Choice(final Deck deck, final String label) {
            this.deck = deck;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Page page = add(new Page());
    private Stack content = Stack.plain();
    private boolean planning;
    private List<Choice> decks = List.of();
    private Choice deck;
    private RuleZero rule = RuleZero.TUNED;
    private String shown = "";

    public NightsScreen() {
        super(null, NewGameMenu.getMenu());
        CommanderNights.setListener(() -> FThreads.invokeInEdtNowOrLater(this::render));
    }

    @Override
    public void onActivate() {
        super.onActivate();
        render();
    }

    @Override
    protected void doLayout(final float startY, final float width, final float height) {
        page.setBounds(0, startY, width, height - startY);
    }

    private final class Page extends FScrollPane {
        @Override
        protected ScrollBounds layoutAndGetScrollBounds(final float width, final float height) {
            final float pad = NightsPieces.GAP * 1.5f;
            final float w = width - 2 * pad;
            final float h = content.heightAt(w);
            content.setBounds(pad, pad, w, h);
            return new ScrollBounds(width, h + 2 * pad);
        }

        @Override
        protected void drawBackground(final Graphics g) {
            g.fillRect(new Color(0, 0, 0, 0.45f), 0, 0, getWidth(), getHeight());
        }
    }

    // ---- the page ----------------------------------------------------------------------------------------------------------

    private void render() {
        final Season s = CommanderNights.season();
        final Stack all = Stack.plain();
        if (s == null || planning) {
            if (decks.isEmpty()) {
                all.put(new Text("Getting the decks...", 14, NightsPieces.INK, Align.center));
                show(all);
                findDecks();
                return;
            }
            planSeason(s, all);
        } else {
            header(s, all);
            final Stack main = Stack.plain();
            if (s.stage == Season.Stage.INVITATIONS) {
                tables(s, main);
            } else if (s.stage == Season.Stage.SPOILS) {
                spoils(s, main);
            } else {
                over(s, main);
            }
            final Stack side = Stack.plain();
            standings(s, side);
            yourDeck(s, side);
            if (Forge.isLandscapeMode()) {
                chronicle(s, main);
                hall(s, side);
                all.put(new Columns(List.of(main, side), false, 7, 3));
            } else {
                all.put(main);
                all.put(side);
                chronicle(s, side);
                hall(s, side);
            }
        }
        show(all);
        final String now = s == null || planning ? "plan" : s.number + "/" + s.night + "/" + s.stage;
        if (!now.equals(shown)) { // another page, not the same one after a tap
            shown = now;
            page.scrollToTop();
        }
    }

    private void show(final Stack all) {
        page.clear();
        content = page.add(all);
        page.revalidate();
    }

    /** Checking two hundred precons takes a phone a moment. */
    private void findDecks() {
        LoadingOverlay.runBackgroundTask("Getting the decks...", true, loader -> {
            final List<Choice> mine = new ArrayList<>();
            for (final Deck d : FModel.getDecks().getCommander()) {
                if (CommanderNights.problemWith(d) == null) {
                    mine.add(new Choice(d, "Mine: " + d.getName()));
                }
            }
            mine.sort(Comparator.comparing(c -> c.label.toLowerCase()));
            final List<Choice> precons = new ArrayList<>();
            for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
                if (CommanderNights.problemWith(d) == null) {
                    precons.add(new Choice(d, d.getName() + " - "
                            + d.getCommanders().stream().map(PaperCard::getName).collect(Collectors.joining(" & "))));
                }
            }
            precons.sort(Comparator.comparing(c -> c.label.toLowerCase()));
            mine.addAll(precons);
            FThreads.invokeInEdtLater(() -> {
                decks = mine;
                if (!decks.isEmpty()) {
                    deck = decks.get(0);
                    render();
                } else {
                    final Stack none = Stack.plain();
                    none.put(new Text("There is no Commander deck to bring. Make one in the Deck Manager first.", 14, NightsPieces.INK));
                    show(none);
                }
            });
        });
    }

    private void planSeason(final Season before, final Stack into) {
        final Stack b = into.put(new Stack(NightsPieces.WOOD, NightsPieces.LAMP));
        b.put(new Text("The same five people, every week. They have their own decks, they remember what you did to them, and they go home and "
                + "tune their lists. Eight nights, then a final. Pick a deck to bring and settle rule zero.", 12, NightsPieces.INK));
        b.put(new Text("Your deck", 15, NightsPieces.LAMP));
        final PaperCard face = deck.deck.getCommanders().isEmpty() ? null : deck.deck.getCommanders().get(0);
        final Stack choose = Stack.tight();
        choose.put(new Text(deck.label, 12, NightsPieces.INK));
        choose.put(new Press("Choose a deck", false, () -> GuiChoose.oneOrNone("Which deck do you bring?", decks, c -> {
            if (c != null) {
                deck = c;
                render();
            }
        })));
        choose.put(new Press("Surprise me", false, () -> {
            deck = decks.get(MyRandom.getRandom().nextInt(decks.size()));
            render();
        }));
        b.put(face == null ? choose : new Columns(List.of(new CardImage(face), choose), false, 3, 7));
        b.put(new Text("Rule zero", 15, NightsPieces.LAMP));
        for (final RuleZero r : RuleZero.values()) {
            b.put(new Option(r));
        }
        b.put(new Press(before == null ? "Start the first season" : "Start season " + (before.number + 1), true, this::start));
        if (before != null && before.stage != Season.Stage.OVER) {
            b.put(new Press("Back to the season", false, () -> plan(false)));
        }
    }

    /** One of the answers to rule zero. */
    private final class Option extends Piece {
        private final RuleZero value;
        private final Stack text;

        private Option(final RuleZero value) {
            this.value = value;
            text = new Stack(value == rule ? NightsPieces.FELT : NightsPieces.NIGHT, value == rule ? NightsPieces.LAMP : NightsPieces.EDGE);
            text.put(new Text(value.title(), 13, value == rule ? NightsPieces.LAMP : NightsPieces.INK));
            text.put(new Text(value.text(), 11, NightsPieces.FADED));
            add(text);
        }

        @Override
        float heightAt(final float width) {
            return text.heightAt(width);
        }

        @Override
        protected void doLayout(final float width, final float height) {
            text.setBounds(0, 0, width, height);
        }

        @Override
        public boolean tap(final float x, final float y, final int count) {
            rule = value;
            render();
            return true;
        }
    }

    private void header(final Season s, final Stack into) {
        final String when = s.stage == Season.Stage.OVER ? "The season is over" : s.isFinal() ? "The final" : "Night " + s.night + " of " + Season.NIGHTS;
        final Stack title = Stack.tight();
        title.put(new Text(when, 16, NightsPieces.LAMP));
        title.put(new Text("Season " + s.number + "  -  " + s.ruleZero.title(), 11, NightsPieces.FADED));
        into.put(new Columns(List.of(title, new Press("New season", false, () -> plan(true))), false, 6, 4));
    }

    private void tables(final Season s, final Stack into) {
        into.put(new Text(s.isFinal() ? "The last table of the season. Everything counts twice." : "Three tables tonight. Where do you sit?", 16,
                NightsPieces.INK));
        final List<Stack> row = new ArrayList<>();
        for (final Season.Table t : s.tables) {
            final Stack b = new Stack(NightsPieces.FELT, NightsPieces.EDGE);
            for (final String n : t.guests) {
                b.put(new Person(s.member(n), null, NightsPieces.FELT, n.equals(t.target) ? NightsPieces.LAMP : null));
            }
            b.put(new Line());
            b.put(new Text(t.rule.title(), 13, NightsPieces.LAMP));
            b.put(new Text(t.rule.text().replace("{", "").replace("}", ""), 11, NightsPieces.INK));
            final NightGoal g = t.goal;
            b.put(new Text(g.title() + "  +" + g.points(), 13, NightsPieces.LAMP));
            b.put(new Text(g.text(t.target), 11, NightsPieces.INK));
            b.put(new Press("Take a seat", true, () -> play(t)));
            row.add(b);
        }
        if (Forge.isLandscapeMode()) {
            into.put(new Columns(row, true));
        } else {
            row.forEach(into::put);
        }
    }

    private void spoils(final Season s, final Stack into) {
        final List<String> points = CommanderNights.lastTally();
        if (!points.isEmpty()) {
            final Stack tally = into.put(new Stack(NightsPieces.WOOD, NightsPieces.EDGE));
            tally.put(new Text("How the night went", 13, NightsPieces.LAMP));
            points.forEach(p -> tally.put(new Text(p, 11, p.startsWith(s.you.name) ? NightsPieces.LAMP : NightsPieces.INK)));
        }
        into.put(new Text("On the way out somebody opens a binder. Take " + (s.picks == 1 ? "one card" : s.picks + " cards") + " for your deck.", 16,
                NightsPieces.INK));
        final List<String> cuts = CommanderNights.yourCuts().stream().map(PaperCard::getName).collect(Collectors.toList());
        final List<Piece> row = new ArrayList<>();
        for (final Season.Offer o : s.offers) {
            final Stack b = new Stack(NightsPieces.FELT, NightsPieces.EDGE);
            final Stack about = Stack.tight();
            about.put(new Text(o.card, 13, NightsPieces.INK));
            about.put(new Text(o.kind.text, 10, NightsPieces.LAMP));
            if (!o.note.isEmpty()) {
                about.put(new Text(o.note, 10, NightsPieces.FADED));
            }
            about.put(new Text("goes in for", 10, NightsPieces.FADED));
            final FComboBox<String> out = new FComboBox<>(cuts);
            about.put(new Control(out));
            about.put(new Press("Take it", false, () -> CommanderNights.take(o, out.getSelectedItem())));
            final PaperCard card = FModel.getMagicDb().getCommonCards().getCard(o.card);
            if (card == null) {
                b.put(about);
            } else if (Forge.isLandscapeMode()) {
                b.put(new CardImage(card));
                b.put(about);
            } else {
                b.put(new Columns(List.of(new CardImage(card), about), false, 4, 6));
            }
            row.add(b);
        }
        if (Forge.isLandscapeMode() && !row.isEmpty()) {
            into.put(new Columns(row, true));
        } else {
            row.forEach(into::put);
        }
        into.put(new Press("My deck is fine as it is", false, CommanderNights::skip));
    }

    private void over(final Season s, final Stack into) {
        final Season.Member champion = s.standings().get(0);
        final Stack b = into.put(new Stack(NightsPieces.WOOD, NightsPieces.LAMP));
        b.put(new BigPortrait(champion));
        b.put(new Text(champion.isYou() ? "You win season " + s.number + "." : champion.name + " wins season " + s.number + ".", 19, NightsPieces.LAMP,
                Align.center));
        b.put(new Text(champion.commander + ", " + champion.points + " points", 12, NightsPieces.INK, Align.center));
        CommanderNights.lastTally().forEach(p -> b.put(new Text(p, 11, NightsPieces.FADED, Align.center)));
        b.put(new Press("Start season " + (s.number + 1), true, () -> plan(true)));
    }

    private void standings(final Season s, final Stack into) {
        final Stack b = into.put(new Stack(NightsPieces.NIGHT, NightsPieces.EDGE));
        b.put(new Text("Standings", 14, NightsPieces.LAMP));
        s.standings().forEach(m -> b.put(new Person(m, String.valueOf(m.points), NightsPieces.NIGHT, m.isYou() ? NightsPieces.LAMP : null)));
    }

    private void yourDeck(final Season s, final Stack into) {
        final Stack b = into.put(new Stack(NightsPieces.NIGHT, NightsPieces.EDGE));
        b.put(new Text("Your deck", 14, NightsPieces.LAMP));
        b.put(new Text(s.you.commander, 12, NightsPieces.INK));
        if (!s.you.lastChanges.isEmpty()) {
            b.put(new Text("New: " + String.join(", ", s.you.lastChanges.subList(0, Math.min(5, s.you.lastChanges.size()))), 10, NightsPieces.FADED));
        }
        b.put(new Press("Save a copy to my decks", false, this::export));
        b.put(new Press("Bring my edited version", false, this::bringEdited));
    }

    private void hall(final Season s, final Stack into) {
        if (!s.hallOfFame.isEmpty()) {
            final Stack b = into.put(new Stack(NightsPieces.NIGHT, NightsPieces.EDGE));
            b.put(new Text("Hall of fame", 14, NightsPieces.LAMP));
            s.hallOfFame.stream().limit(6).forEach(x -> b.put(new Text(x, 11, NightsPieces.INK)));
        }
    }

    private void chronicle(final Season s, final Stack into) {
        final Stack b = into.put(new Stack(NightsPieces.NIGHT, NightsPieces.EDGE));
        b.put(new Text("What people say", 14, NightsPieces.LAMP));
        s.chronicle.stream().limit(12).forEach(x -> b.put(new Text(x, 11, x.startsWith("Rumour") ? NightsPieces.LAMP : NightsPieces.INK)));
    }

    // ---- what the buttons do -----------------------------------------------------------------------------------------------

    private void plan(final boolean on) {
        planning = on;
        if (on) {
            decks = List.of(); // there may be new ones since the last time
        }
        page.scrollToTop();
        render();
    }

    private void start() {
        final Season now = CommanderNights.season();
        if (now != null && now.stage != Season.Stage.OVER) {
            FOptionPane.showConfirmDialog("Season " + now.number + " is not over yet. Leave it and start another one?", TITLE, "Start another", "Stay",
                    yes -> {
                        if (yes) {
                            begin();
                        }
                    });
        } else {
            begin();
        }
    }

    private void begin() {
        final Deck chosen = deck.deck;
        final RuleZero agreed = rule;
        FThreads.invokeInBackgroundThread(() -> {
            if (FModel.getPreferences().getPref(FPref.PLAYER_NAME).isBlank()) {
                GamePlayerUtil.setPlayerName();
            }
            final String name = FModel.getPreferences().getPref(FPref.PLAYER_NAME);
            final int avatar = Integer.parseInt(FModel.getPreferences().getPref(FPref.UI_AVATARS).split(",")[0]);
            FThreads.invokeInEdtLater(() -> LoadingOverlay.runBackgroundTask("The others are building their decks...", true, loader -> {
                CommanderNights.start(name.isBlank() ? "You" : name, avatar, chosen, agreed);
                FThreads.invokeInEdtLater(() -> plan(false));
            }));
        });
    }

    private void play(final Season.Table table) {
        if (Forge.isLoadingaMatch()) {
            return;
        }
        Forge.setLoadingaMatch(true);
        LoadingOverlay.show(Forge.getLocalizer().getMessage("lblLoadingNewGame"), true, () -> CommanderNights.play(table));
    }

    /** The deck of the season among the decks of the deck manager. */
    private void export() {
        final Season s = CommanderNights.season();
        final Deck copy = new Deck(CommanderNights.yourDeck(), TITLE + " - " + s.you.commander);
        final IStorage<Deck> mine = FModel.getDecks().getCommander();
        mine.add(copy);
        FOptionPane.showMessageDialog("Saved as \"" + copy.getName() + "\". Change it in the Deck Manager, then bring it back with \"Bring my edited version\".",
                TITLE);
    }

    private void bringEdited() {
        final Season s = CommanderNights.season();
        final List<String> names = new ArrayList<>();
        for (final Deck d : FModel.getDecks().getCommander()) {
            if (d.getCommanders().stream().anyMatch(c -> s.you.commander.contains(c.getName()))) {
                names.add(d.getName());
            }
        }
        if (names.isEmpty()) {
            FOptionPane.showMessageDialog("None of your decks has " + s.you.commander + ". Save a copy first and change that one.", TITLE);
            return;
        }
        GuiChoose.oneOrNone("Which version do you bring?", names, name -> {
            if (name != null) {
                final String problem = CommanderNights.replaceDeck(FModel.getDecks().getCommander().get(name));
                if (problem != null) {
                    FOptionPane.showErrorDialog(problem, TITLE);
                }
            }
        });
    }
}
