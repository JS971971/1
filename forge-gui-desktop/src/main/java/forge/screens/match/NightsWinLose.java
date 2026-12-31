package forge.screens.match;

import java.awt.Color;

import forge.game.GameView;
import forge.gamemodes.nights.CommanderNights;
import forge.gui.framework.EDocID;
import forge.screens.home.CHomeUI;
import forge.toolbox.FSkin;

/** The result of a Commander night: the points, and back to the page of the season. */
public class NightsWinLose extends ControlWinLose {
    public NightsWinLose(final ViewWinLose view0, final GameView game0, final CMatchUI matchUI) {
        super(view0, game0, matchUI);
    }

    @Override
    public final boolean populateCustomPanel() {
        CommanderNights.matchOver();
        getView().getBtnContinue().setVisible(false);
        getView().getBtnRestart().setVisible(false);
        getView().getBtnQuit().setText("Back to the group");
        for (final String line : CommanderNights.lastTally()) {
            final FSkin.SkinnedLabel l = new FSkin.SkinnedLabel(line);
            l.setFont(FSkin.getFont(16));
            l.setForeground(Color.WHITE);
            getView().getPnlCustom().add(l, "w 95%!, gap 2% 0 4px 4px");
        }
        return true;
    }

    @Override
    public String getOutcomeTitleOverride() {
        CommanderNights.matchOver(); // asked for before the panel is filled
        return CommanderNights.lastHeadline();
    }

    @Override
    public boolean shouldShowPlayerScores() {
        return false;
    }

    @Override
    public void actionOnQuit() {
        CommanderNights.matchOver();
        CHomeUI.SINGLETON_INSTANCE.itemClick(EDocID.HOME_COMMANDERNIGHTS);
        super.actionOnQuit();
    }
}
