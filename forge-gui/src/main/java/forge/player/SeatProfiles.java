package forge.player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import forge.ai.AiProfileUtil;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;

/** Which AI profile was last picked for each seat, so that a table does not have to be set up again every time. */
public final class SeatProfiles {
    private SeatProfiles() {
    }

    /** The profile of a seat, or null when none was picked or it does not exist any more. */
    public static String get(final int seat) {
        final String[] all = FModel.getPreferences().getPref(FPref.UI_SEAT_AI_PROFILES).split("\\|", -1);
        final String profile = seat < all.length ? all[seat] : "";
        return !profile.isEmpty() && AiProfileUtil.getAvailableProfiles().contains(profile) ? profile : null;
    }

    public static void set(final int seat, final String profile) {
        final String before = FModel.getPreferences().getPref(FPref.UI_SEAT_AI_PROFILES);
        final List<String> all = new ArrayList<>(Arrays.asList(before.split("\\|", -1)));
        while (all.size() <= seat) {
            all.add("");
        }
        all.set(seat, profile == null ? "" : profile);
        final String after = String.join("|", all);
        if (!after.equals(before)) {
            FModel.getPreferences().setPref(FPref.UI_SEAT_AI_PROFILES, after);
            FModel.getPreferences().save();
        }
    }
}
