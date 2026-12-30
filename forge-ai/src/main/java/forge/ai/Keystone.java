package forge.ai;

import forge.game.card.Card;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.player.Player;
import forge.game.replacement.ReplacementEffect;
import forge.game.replacement.ReplacementLayer;
import forge.game.replacement.ReplacementType;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.zone.ZoneType;

/**
 * How much of its controller's position rests on a permanent because of the rule it changes: a Platinum Angel that keeps
 * a player at minus three alive, a Sanctum Lurker behind three planeswalkers, a Glacial Chasm, an Avacyn. Removing one of
 * those does more than its size or mana value says, so removal is aimed with this on top of both. It reads what the
 * permanent does and what it does it for right now; it knows no card names.
 */
public final class Keystone {
    /** The controller would already have lost, or is close to it. */
    private static final int KEEPS_ALIVE_NOW = 600;
    private static final int KEEPS_ALIVE_SOON = 220;
    private static final int KEEPS_ALIVE_LATER = 90;
    private static final int PREVENTS_DAMAGE = 150;
    private static final int PER_PLANESWALKER = 70;
    private static final int SHIELD_BASE = 30;
    private static final int PER_SHIELDED = 20;
    private static final int SHIELD_CAP = 170;
    private static final int LOCKS_OPPONENTS = 60;

    private Keystone() {
    }

    public static int bonus(final Card c) {
        final Player owner = c.getController();
        if (owner == null || !c.isInZone(ZoneType.Battlefield)) {
            return 0;
        }
        int bonus = 0;
        for (final ReplacementEffect re : c.getReplacementEffects()) {
            if (keepsControllerAlive(re)) {
                bonus = Math.max(bonus, aliveBonus(owner));
            } else if (preventsDamageToController(re)) {
                bonus = Math.max(bonus, PREVENTS_DAMAGE);
            }
        }
        for (final StaticAbility st : c.getStaticAbilities()) {
            bonus = Math.max(bonus, staticBonus(c, owner, st));
        }
        return bonus;
    }

    private static boolean keepsControllerAlive(final ReplacementEffect re) {
        final String who = re.getParamOrDefault("ValidPlayer", "");
        if (!who.startsWith("You") && !"Player".equals(who)) {
            return false;
        }
        if (re.getMode() == ReplacementType.GameLoss) {
            final String reason = re.getParamOrDefault("ValidLoseReason", "LifeReachedZero");
            return re.getLayer() == ReplacementLayer.CantHappen && reason.contains("LifeReachedZero");
        }
        return re.getMode() == ReplacementType.LifeReduced && re.getParamOrDefault("Result", "").startsWith("LT");
    }

    private static boolean preventsDamageToController(final ReplacementEffect re) {
        if (re.getMode() != ReplacementType.DamageDone || !(re.hasParam("Prevent") || re.hasParam("PreventionEffect"))) {
            return false;
        }
        final String source = re.getParamOrDefault("ValidSource", "");
        // a shield against one colour or one creature is an ordinary card
        return "You".equals(re.getParam("ValidTarget")) && (source.isEmpty() || source.contains("OppCtrl"));
    }

    private static int aliveBonus(final Player owner) {
        if (owner.getLife() <= 0) {
            return KEEPS_ALIVE_NOW;
        }
        return owner.getLife() <= 8 ? KEEPS_ALIVE_SOON : KEEPS_ALIVE_LATER;
    }

    private static int staticBonus(final Card c, final Player owner, final StaticAbility st) {
        if (st.checkMode(StaticAbilityMode.CantChangeLife) || st.checkMode(StaticAbilityMode.CantLoseLife)) {
            return st.matchesValidParam("ValidPlayer", owner) ? aliveBonus(owner) : 0;
        }
        if (st.checkMode(StaticAbilityMode.IgnorePlaneswalkerZeroLoyaltyRule)) {
            return PER_PLANESWALKER * CardLists.count(owner.getCardsIn(ZoneType.Battlefield), CardPredicates.PLANESWALKERS);
        }
        if (st.checkMode(StaticAbilityMode.CantBeCast) || st.checkMode(StaticAbilityMode.CantBeActivated)
                || st.checkMode(StaticAbilityMode.CantAttack) || st.checkMode(StaticAbilityMode.CantBlock)) {
            for (final String key : new String[] {"Caster", "Activator", "ValidCard", "Target"}) {
                final String who = st.getParamOrDefault(key, "");
                if (who.contains("Opponent") || who.contains("OppCtrl")) {
                    return LOCKS_OPPONENTS;
                }
            }
            return 0;
        }
        if (st.checkMode(StaticAbilityMode.Continuous) && !st.getParamOrDefault("Affected", "Self").contains("Self")
                && st.getParamOrDefault("AddKeyword", "").matches(".*(Indestructible|Hexproof|Shroud|Protection).*")) {
            int shielded = 0;
            for (final Card other : owner.getCardsIn(ZoneType.Battlefield)) {
                if (other != c && !other.isLand() && st.matchesValidParam("Affected", other)) {
                    shielded++;
                }
            }
            return shielded == 0 ? 0 : Math.min(SHIELD_CAP, SHIELD_BASE + PER_SHIELDED * shielded);
        }
        return 0;
    }
}
