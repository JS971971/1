package forge.screens.home.nights;

import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import forge.deck.Deck;
import forge.gamemodes.nights.CommanderNights;
import forge.gamemodes.nights.RuleZero;
import forge.gamemodes.nights.Season;
import forge.gui.FThreads;
import forge.gui.GuiChoose;
import forge.gui.SOverlayUtils;
import forge.gui.framework.ICDoc;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import forge.util.storage.IStorage;
import forge.toolbox.FOptionPane;

/** What the buttons of the Commander Nights page do. */
public enum CSubmenuCommanderNights implements ICDoc {
    SINGLETON_INSTANCE;

    private boolean planning;

    @Override
    public void register() {
    }

    @Override
    public void initialize() {
        CommanderNights.setListener(() -> FThreads.invokeInEdtNowOrLater(this::refresh));
    }

    @Override
    public void update() {
        refresh();
    }

    void refresh() {
        VSubmenuCommanderNights.SINGLETON_INSTANCE.render(CommanderNights.season(), planning);
    }

    void plan(final boolean on) {
        planning = on;
        refresh();
    }

    void start(final Deck deck, final RuleZero rule) {
        final String problem = CommanderNights.problemWith(deck);
        if (problem != null) {
            FOptionPane.showErrorDialog(problem, "Commander Nights");
            return;
        }
        final Season now = CommanderNights.season();
        if (now != null && now.stage != Season.Stage.OVER && !FOptionPane.showConfirmDialog(
                "Season " + now.number + " is not over yet. Leave it and start another one?", "Commander Nights", "Start another", "Stay", false)) {
            return;
        }
        if (FModel.getPreferences().getPref(FPref.PLAYER_NAME).isBlank()) {
            GamePlayerUtil.setPlayerName(); // otherwise the match asks when it is already on the table
        }
        final String name = FModel.getPreferences().getPref(FPref.PLAYER_NAME);
        final int avatar = Integer.parseInt(FModel.getPreferences().getPref(FPref.UI_AVATARS).split(",")[0]);
        SOverlayUtils.startGameOverlay("The others are building their decks...");
        SOverlayUtils.showOverlay();
        FThreads.invokeInBackgroundThread(() -> {
            try {
                CommanderNights.start(name == null || name.isBlank() ? "You" : name, avatar, deck, rule);
            } finally {
                SwingUtilities.invokeLater(() -> {
                    SOverlayUtils.hideOverlay();
                    plan(false);
                });
            }
        });
    }

    void play(final Season.Table table) {
        SOverlayUtils.startGameOverlay();
        SOverlayUtils.showOverlay();
        SwingUtilities.invokeLater(() -> {
            try {
                CommanderNights.play(table);
            } finally {
                SOverlayUtils.hideOverlay();
            }
        });
    }

    /** The deck of the season among the decks of the deck editor. */
    void export() {
        final Season s = CommanderNights.season();
        final Deck deck = new Deck(CommanderNights.yourDeck(), "Commander Nights - " + s.you.commander);
        final IStorage<Deck> decks = FModel.getDecks().getCommander();
        decks.add(deck);
        FOptionPane.showMessageDialog("Saved as \"" + deck.getName() + "\". Change it in the deck editor, then bring it back with \"Bring my edited version\".",
                "Commander Nights");
    }

    void bringEdited() {
        final Season s = CommanderNights.season();
        final List<String> names = new ArrayList<>();
        for (final Deck d : FModel.getDecks().getCommander()) {
            if (d.getCommanders().stream().anyMatch(c -> s.you.commander.contains(c.getName()))) {
                names.add(d.getName());
            }
        }
        if (names.isEmpty()) {
            FOptionPane.showMessageDialog("None of your decks has " + s.you.commander + ". Save a copy first and change that one.", "Commander Nights");
            return;
        }
        final String name = GuiChoose.oneOrNone("Which version do you bring?", names);
        if (name != null) {
            final String problem = CommanderNights.replaceDeck(FModel.getDecks().getCommander().get(name));
            if (problem != null) {
                FOptionPane.showErrorDialog(problem, "Commander Nights");
            }
        }
    }
}
