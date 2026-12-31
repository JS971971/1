package forge.ai;

import java.util.Arrays;

import org.testng.Assert;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import forge.game.zone.ZoneType;

/** Combos at a table of four at 40 life each: the finder has to see them, and go on until nobody else is left. */
public class ComboSeekerTest extends AITest {
    @DataProvider(name = "winning")
    public Object[][] winning() {
        return new Object[][] {
            // one of each kind: a win outright, a drain chain, a loop of single points, tokens, mana with an outlet, combat after combat
            { "Oracle + Consultation" }, { "Exquisite Blood + Sanguine Bond" }, { "Ballista + Heliod" }, { "Mikaeus + Triskelion" },
            { "Gravecrawler + Altar + Artist" }, { "Kiki-Jiki + Conscripts" }, { "Kiki-Jiki commander + Resto" }, { "Godo + Helm" },
            { "Grim + Power Artifact + Ballista" }, { "Dramatic Scepter + Aetherflux" }, { "Dockside + Sabertooth" }, { "Deadeye + Drake + Ballista" },
            { "Tutor finds Ballista" } };
    }

    private static EdhComboLab play(final String name, final int comboFromTurn) {
        final EdhComboLab.Scenario s = EdhComboLab.ALL.stream().filter(x -> x.name.equals(name)).findFirst().orElseThrow();
        final EdhComboLab lab = new EdhComboLab();
        lab.initializeModel();
        lab.table(3, "Pod Balanced", 40);
        ((LobbyPlayerAi) lab.ai.getLobbyPlayer()).setComboFromTurn(comboFromTurn);
        lab.deal(s.cards);
        lab.play(s.turns, 170);
        return lab;
    }

    @Test(dataProvider = "winning", timeOut = 180000)
    public void theWholeTableIsTakenOut(final String name) {
        System.setProperty("combo.patience", "4"); // build machines are slow
        final EdhComboLab lab = play(name, 0);
        Assert.assertEquals(lab.result(), "WON", name + ": " + Arrays.toString(new String[] { lab.ai.getController() instanceof PlayerControllerAi pc
                ? pc.getAi().getComboSeeker().report() : "" }));
    }

    @Test(timeOut = 180000)
    public void nobodyGoesForItWhenTheTableAgreedNotTo() {
        final EdhComboLab lab = play("Ballista + Heliod", 99);
        Assert.assertNotEquals(lab.result(), "WON");
        Assert.assertEquals(lab.alive(), 3);
    }

    /** Divination with two cards left in the library loses the game: it used to be cast. */
    @Test(timeOut = 180000)
    public void theLastCardsOfTheLibraryAreNotDrawn() {
        final EdhComboLab lab = new EdhComboLab();
        lab.initializeModel();
        lab.table(1, "Hardest", 40);
        lab.deal("h:Divination", "h:Harmonize");
        while (lab.ai.getCardsIn(ZoneType.Library).size() > 2) {
            lab.ai.getZone(ZoneType.Library).remove(lab.ai.getCardsIn(ZoneType.Library).get(0));
        }
        lab.play(1, 100);
        Assert.assertFalse(lab.ai.hasLost());
        Assert.assertEquals(lab.ai.getCardsIn(ZoneType.Library).size(), 2);
    }
}
