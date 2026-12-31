package forge.gamemodes.nights;

import java.util.Arrays;
import java.util.List;

import forge.StaticData;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.card.CardRules;
import forge.item.PaperCard;

/**
 * What is different at the table tonight: a rule for everybody, written as a card that lies in each player's command zone
 * (so that it can be read there), or a number that the game starts with.
 */
public enum HouseRule {
    NONE("A Quiet Night", "Ordinary Commander, no house rule.", 0),
    OPEN_BAR("Open Bar", "At the beginning of your upkeep, draw a card.", 0,
            "T:Mode$ Phase | Phase$ Upkeep | ValidPlayer$ You | TriggerZones$ Command | Execute$ TrigDraw | TriggerDescription$ At the beginning of your upkeep, draw a card.",
            "SVar:TrigDraw:DB$ Draw | Defined$ You | NumCards$ 1"),
    TREASURE_NIGHT("Treasure Night", "At the beginning of your upkeep, create a Treasure token.", 0,
            "T:Mode$ Phase | Phase$ Upkeep | ValidPlayer$ You | TriggerZones$ Command | Execute$ TrigToken | TriggerDescription$ At the beginning of your upkeep, create a Treasure token.",
            "SVar:TrigToken:DB$ Token | TokenScript$ c_a_treasure_sac | TokenOwner$ You | TokenAmount$ 1"),
    COMMANDERS_BALL("Commanders' Ball", "Commander spells you cast cost {2} less to cast.", 0,
            "S:Mode$ ReduceCost | ValidCard$ Card.IsCommander | Type$ Spell | Activator$ You | Amount$ 2 | EffectZone$ Command | Description$ Commander spells you cast cost {2} less to cast."),
    BIG_COMMANDERS("Larger than Life", "Commander creatures you control get +2/+2 and have trample.", 0,
            "S:Mode$ Continuous | Affected$ Creature.IsCommander+YouCtrl | AddPower$ 2 | AddToughness$ 2 | AddKeyword$ Trample | EffectZone$ Command | Description$ Commander creatures you control get +2/+2 and have trample."),
    LAND_RUSH("Land Rush", "You may play an additional land on each of your turns.", 0,
            "S:Mode$ Continuous | Affected$ You | AdjustLandPlays$ 1 | EffectZone$ Command | Description$ You may play an additional land on each of your turns."),
    BLOOD_SPORT("Blood Sport", "Whenever one or more creatures you control deal combat damage to a player, draw a card.", 0,
            "T:Mode$ DamageDoneOnce | CombatDamage$ True | ValidSource$ Creature.YouCtrl | ValidTarget$ Player | TriggerZones$ Command | Execute$ TrigDraw | TriggerDescription$ Whenever one or more creatures you control deal combat damage to a player, draw a card.",
            "SVar:TrigDraw:DB$ Draw | Defined$ You | NumCards$ 1"),
    ONE_AT_A_TIME("One at a Time", "Nobody can cast more than one spell each turn.", 0,
            "S:Mode$ CantBeCast | ValidCard$ Card | Caster$ You | NumLimitEachTurn$ 1 | EffectZone$ Command | Description$ You can't cast more than one spell each turn."),
    SHORT_NIGHT("Short Night", "The last train goes early: everybody starts at 25 life.", 25),
    LONG_NIGHT("Long Night", "Nobody has to get up tomorrow: everybody starts at 60 life.", 60);

    private final String title;
    private final String text;
    private final int life;
    private final List<String> script;
    private PaperCard card;

    HouseRule(final String title, final String text, final int life, final String... script) {
        this.title = title;
        this.text = text;
        this.life = life;
        this.script = Arrays.asList(script);
    }

    public String title() {
        return title;
    }

    public String text() {
        return text;
    }

    /** The life everybody starts with, 0 for the usual 40. */
    public int life() {
        return life;
    }

    /** The card for the command zone, or null when the rule needs none. */
    public synchronized PaperCard card() {
        if (script.isEmpty()) {
            return null;
        }
        if (card == null) {
            final List<String> lines = new java.util.ArrayList<>(List.of("Name:House Rule - " + title, "ManaCost:no cost", "Types:Trait"));
            lines.addAll(script);
            lines.add("Oracle:" + text);
            final CardRules rules = new CardRules.Reader().readCard(lines, "house_rule_" + name().toLowerCase());
            rules.setCustom();
            card = new PaperCard(rules, CardEdition.UNKNOWN_CODE, CardRarity.Special);
            if (StaticData.instance().getVariantCards().getCard(card.getName()) == null) {
                StaticData.instance().getVariantCards().addCard(card); // where the picture is looked up
            }
        }
        return card;
    }
}
