package forge.player;

import forge.ai.LobbyPlayerAi;
import forge.ai.politics.TableSigns;
import forge.game.GameLogEntryType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.gamemodes.match.TableTalk;
import forge.gamemodes.match.TableTalkDialog;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputLockUI;
import forge.gamemodes.match.input.InputPassPriority;
import forge.gamemodes.match.input.InputProxy;
import forge.gui.interfaces.IGuiGame;
import org.mockito.Mockito;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;

/** What a person sees when they talk to the AI players at a table of four. */
public class TableTalkDialogShould {
    private HumanControlledGame g;
    private PlayerControllerHuman me;
    private final List<String> questions = new ArrayList<>();
    private final List<String> messages = new ArrayList<>();

    @BeforeMethod
    public void aTableOfFour() {
        questions.clear();
        messages.clear();
        g = new HumanControlledGame(new LobbyPlayerAi("Celthric", null), new LobbyPlayerAi("Sutlin", null), new LobbyPlayerAi("Augusta", null));
        g.game.getPhaseHandler().devModeSet(PhaseType.MAIN1, g.human);
        final IGuiGame gui = g.gui.asGui();
        // the first choice of every list
        Mockito.doAnswer(invocation -> {
            questions.add(invocation.getArgument(0));
            return ((List<?>) invocation.getArgument(1)).get(0);
        }).when(gui).oneOrNone(any(), any());
        Mockito.doAnswer(invocation -> messages.add(invocation.getArgument(1) + ": " + invocation.getArgument(0))).when(gui).message(any(), any());
        me = Mockito.spy(g.controller);
        waitingFor(InputPassPriority.class);
    }

    private void waitingFor(final Class<? extends Input> what) {
        final InputProxy proxy = Mockito.mock(InputProxy.class);
        final Input input = Mockito.mock(what);
        Mockito.doReturn(input).when(proxy).getInput();
        Mockito.doReturn(proxy).when(me).getInputProxy();
    }

    @Test
    public void askSomebodyAndShowTheAnswer() {
        TableTalkDialog.show(me, TableTalk.MERCY);
        assertThat(questions).containsExactly("Ask whom for mercy?");
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0)).startsWith("Celthric: \"");
        assertThat(g.game.getGameLog().getAllEntries()).anyMatch(e -> e.type() == GameLogEntryType.TABLE_TALK && e.message().startsWith("Celthric: "));
    }

    @Test
    public void askWhomTheHelpIsAgainst() {
        TableTalkDialog.show(me, TableTalk.HELP);
        assertThat(questions).containsExactly("Ask whom for help?", "Help against whom?");
        assertThat(messages).hasSize(1);
    }

    @Test
    public void openTheWholeMenuWithoutATopic() {
        TableTalkDialog.show(me, null);
        assertThat(questions).containsExactly("Table talk", "Ask whom for mercy?");
        assertThat(messages).hasSize(1);
    }

    @Test
    public void notDisturbTheAiWhileItThinks() {
        waitingFor(InputLockUI.class);
        TableTalkDialog.show(me, TableTalk.TRUCE);
        assertThat(questions).isEmpty();
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0)).contains("Wait");
    }

    @Test
    public void talkToTheOneWhosePortraitWasClicked() {
        final Player augusta = g.game.getPlayers().get(3);
        assertThat(TableTalkDialog.canTalkTo(me, augusta)).isTrue();
        assertThat(TableTalkDialog.canTalkTo(me, g.human)).isFalse();
        TableTalkDialog.talkTo(me, augusta);
        assertThat(questions).hasSize(1);
        assertThat(questions.get(0)).startsWith("Augusta: Neutral");
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0)).startsWith("Augusta: \"");
    }

    @Test
    public void putAFaceOnEveryOpponentsPortrait() {
        TableTalkDialog.show(me, TableTalk.MOODS); // the politics start here, or with the first turn
        for (final Player p : g.game.getPlayers()) {
            final TableSigns.Sign sign = TableSigns.get(g.game.getId(), p.getId());
            if (p == g.human) {
                assertThat(sign).isNull();
            } else {
                assertThat(sign.mood()).isEqualTo(TableSigns.Mood.NEUTRAL);
                assertThat(sign.peace()).isFalse();
            }
        }
    }

    @Test
    public void listHowEverybodyFeels() {
        TableTalkDialog.show(me, TableTalk.MOODS);
        assertThat(messages).hasSize(1);
        assertThat(messages.get(0)).contains("Celthric: Neutral").contains("Sutlin: Neutral").contains("Augusta: Neutral");
    }

    @Test
    public void showAnOfferWithItsTerms() {
        final List<String> shown = new ArrayList<>();
        Mockito.doAnswer(invocation -> {
            shown.add(invocation.getArgument(0));
            return true;
        }).when(g.gui.asGui()).showConfirmDialog(any(), any(), any(), any(), anyBoolean());
        assertThat(me.considerOffer("Augusta", "A truce?")).isTrue();
        assertThat(shown).hasSize(1);
        assertThat(shown.get(0)).contains("A truce?").contains("one turn each");
    }
}
