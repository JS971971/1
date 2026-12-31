package forge.screens.match.winlose;

import forge.game.GameView;
import forge.gamemodes.nights.CommanderNights;

/** The result of a Commander night: the points, and back to the group. */
public class NightsWinLose extends ControlWinLose {
    public NightsWinLose(final ViewWinLose view, final GameView game) {
        super(view, game);
        CommanderNights.matchOver();
        view.getBtnContinue().setEnabled(false); // disabled buttons are left out of the layout
        view.getBtnRestart().setEnabled(false);
        view.getBtnQuit().setText("Back to the group");
    }

    @Override
    public void showRewards() {
        getView().setTitle(CommanderNights.lastHeadline());
        getView().setOutcomes(CommanderNights.lastTally());
    }

    @Override
    public void actionOnQuit() {
        CommanderNights.matchOver();
        super.actionOnQuit();
    }
}
