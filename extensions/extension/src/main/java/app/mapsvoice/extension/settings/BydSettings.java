package app.mapsvoice.extension.settings;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.util.Log;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

import app.mapsvoice.extension.VoiceEngineSettings;
import app.mapsvoice.extension.livecard.nowplaying.NowPlayingSettings;
import app.mapsvoice.extension.maps.byd.BydGps;
import app.mapsvoice.extension.maps.byd.BydNavigationVoice;
import app.mapsvoice.extension.maps.display.DisplaySize;

/**
 * "Morphe BYD Settings": the one row this bundle adds to Maps' Settings (before About & help). It opens a page in
 * Maps' own look, in groups (Voice, Live cards, GPS, Display) with each patch's settings that is in this Maps.
 * <p>
 * Each patch that has settings says so by turning its {@code patched()} on (the patches change its body), so the page
 * lists only the patches in this Maps. The row itself is added once, by the first such patch.
 */
public final class BydSettings {
    public static final String TITLE = "Morphe BYD Settings";
    private static final String TAG = "BydSettings";

    private BydSettings() {
    }

    /** Turned on by the patches when they add the row (so it is added once). */
    public static boolean patched() {
        return false;
    }

    // Injection points: the row's title, summary and click action.

    public static String getSettingsTitle(Context context) {
        return TITLE;
    }

    public static String getSettingsSummary(Context context) {
        try {
            return String.join(", ", groups());
        } catch (Throwable t) {
            return "";
        }
    }

    public static Runnable getSettingsAction(Context context, View container) {
        return () -> {
            Activity host = activity(context);
            if (host == null && container != null) host = activity(container.getContext());
            if (host == null || host.isFinishing()) {
                Log.w(TAG, "no activity for the settings");
                return;
            }
            open(host, container);
        };
    }

    /**
     * One page in groups (owner, 2026-12-18: easier to use and to find things): simple switches right on it, choices and
     * longer lists one page deeper at most.
     */
    private static void open(Activity host, View sample) {
        SettingsPage.open(host, sample, TITLE, () -> {
            List<SettingsPage.Row> rows = new ArrayList<>();
            if (VoiceEngineSettings.patched() || BydNavigationVoice.patched()) {
                rows.add(SettingsPage.Row.header("Voice"));
                if (VoiceEngineSettings.patched()) VoiceEngineSettings.addRows(host, rows);
                if (BydNavigationVoice.patched()) BydNavigationVoice.addRows(host, rows);
            }
            if (NowPlayingSettings.patched()) {
                rows.add(SettingsPage.Row.header(NowPlayingSettings.TITLE));
                NowPlayingSettings.addRows(host, rows);
            }
            if (BydGps.patched()) {
                rows.add(SettingsPage.Row.header("GPS"));
                BydGps.addRows(host, rows);
            }
            if (DisplaySize.patched()) {
                rows.add(SettingsPage.Row.header("Display"));
                DisplaySize.addRows(host, rows);
            }
            if (rows.isEmpty()) rows.add(SettingsPage.Row.info("No settings", "None of the patches here has settings"));
            return rows;
        });
    }

    /** The groups on the page, for the row's summary in Maps' Settings. */
    private static List<String> groups() {
        List<String> list = new ArrayList<>();
        if (VoiceEngineSettings.patched() || BydNavigationVoice.patched()) list.add("Voice");
        if (NowPlayingSettings.patched()) list.add(NowPlayingSettings.TITLE);
        if (BydGps.patched()) list.add("GPS");
        if (DisplaySize.patched()) list.add("Display");
        return list;
    }

    static Activity activity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
    }
}
