package forge.ai;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The play styles for games with several opponents, for installations whose resource files do not have them: the Android
 * app gets its resources from the official Forge download. A file of the same name in res/ai always comes first.
 * Each style is the Hardest profile with a few settings changed; keep them in step with the "Pod *.ai" files.
 */
final class PodStyles {
    static final String BASE = "Hardest";
    private static final Map<String, Map<AiProps, String>> STYLES = new LinkedHashMap<>();

    static {
        style("Pod Balanced", 100, 60);
        style("Pod Aggressive", 220, 45,
                AiProps.PLAY_AGGRO, "true", AiProps.CHANCE_TO_ATTACK_INTO_TRADE, "60",
                AiProps.ATTACK_INTO_TRADE_WHEN_TAPPED_OUT, "true", AiProps.CHANCE_TO_ATKTRADE_WHEN_OPP_HAS_MANA, "70",
                AiProps.FLAT_MC_RISK_WEIGHT, "70", AiProps.FLAT_MC_HOLD_MANA_WEIGHT, "60");
        style("Pod Controlling", 60, 75, AiProps.FLAT_MC_HOLD_MANA_WEIGHT, "200", AiProps.FLAT_MC_RISK_WEIGHT, "180");
        style("Pod Leader Hunter", 120, 95);
        style("Pod Opportunist", 200, 33, AiProps.FLAT_MC_RISK_WEIGHT, "120");
    }

    private PodStyles() {
    }

    private static void style(final String name, final int aggression, final int threatFocus, final Object... settings) {
        final Map<AiProps, String> style = new HashMap<>();
        style.put(AiProps.TABLE_AWARE, "true");
        style.put(AiProps.TABLE_AGGRESSION, String.valueOf(aggression));
        style.put(AiProps.TABLE_THREAT_FOCUS, String.valueOf(threatFocus));
        for (int i = 0; i < settings.length; i += 2) {
            style.put((AiProps) settings[i], (String) settings[i + 1]);
        }
        STYLES.put(name, style);
    }

    /** Adds the styles that are not among the loaded profiles, on top of the profile they are built on. */
    static void addMissing(final Map<String, Map<AiProps, String>> profiles) {
        final Map<AiProps, String> base = profiles.get(BASE);
        if (base == null) {
            return;
        }
        for (final Map.Entry<String, Map<AiProps, String>> e : STYLES.entrySet()) {
            if (!profiles.containsKey(e.getKey())) {
                final Map<AiProps, String> all = new HashMap<>(base);
                all.putAll(e.getValue());
                profiles.put(e.getKey(), all);
            }
        }
    }

    static Iterable<String> names() {
        return STYLES.keySet();
    }
}
