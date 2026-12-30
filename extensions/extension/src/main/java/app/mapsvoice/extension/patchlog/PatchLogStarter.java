package app.mapsvoice.extension.patchlog;

import android.util.Log;

import app.mapsvoice.extension.StartsWithApp;

/**
 * Added to the app's manifest by the "Patch log" patch. Android creates it when the app starts (before the app's own
 * start-up code), so recording begins early enough to catch start-up problems. It holds no data.
 */
public final class PatchLogStarter extends StartsWithApp {
    @Override
    protected void started() {
        try {
            if (getContext() != null) PatchLog.start(getContext());
        } catch (Throwable error) {
            Log.w(PatchLog.TAG, "start failed", error);
        }
    }
}
