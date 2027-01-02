package app.mapsvoice.extension.maps.byd;

import android.content.ContentProviderClient;
import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Messenger;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.atomic.AtomicReference;

/**
 * What BYD Destroyer Services sends by itself, asked for once (its API 21, {@code send_changes}): its answer at once, then on every change and at
 * least every 30 s (owner, 2027-01-02: "Maps should just take what services sends"). With an older Services {@link #start} says no, and whoever
 * wants the values asks for them every few seconds, as before.
 * <p>
 * Logcat tag {@code MapsServicesFeed}.
 */
public final class ServicesFeed {
    /** Who takes it, on the thread given to the constructor. */
    public interface Taker {
        /** What {@code get_car_info} or {@code get_arrivals} answers; with the first also "info", the car picked in Services. */
        void take(Bundle values);

        /** Nothing more comes (Services was updated, ended, or doesn't allow Maps any more): ask again. */
        void lost();
    }

    private static final String TAG = "MapsServicesFeed";
    private static final Uri SERVICES = Uri.parse("content://com.gil.byd.destroyer.services.car");
    private static final int API = 21;
    /** Services sends at least every 30 s: after this long without anything, it isn't there any more. */
    static final long SILENT_MS = 100_000;
    /** After a no: not asked again for this long. */
    private static final long OLD_MS = 60_000, REFUSED_MS = 10_000;

    private final class Link implements IBinder.DeathRecipient {
        /** Held so that Android keeps Services running. */
        final ContentProviderClient client;
        final IBinder sender;

        Link(ContentProviderClient client, IBinder sender) {
            this.client = client;
            this.sender = sender;
        }

        @Override
        public void binderDied() {
            handler.post(() -> lost(this, "Services ended"));
        }

        void close() {
            try {
                sender.unlinkToDeath(this, 0);
            } catch (RuntimeException gone) {   // it ended
                Log.d(TAG, "already gone");
            }
            client.close();
        }
    }

    private final String what;
    private final Taker taker;
    private final Handler handler;
    private final Messenger messenger;
    private final AtomicReference<Link> link = new AtomicReference<>();
    private final Runnable silent = () -> lost(link.get(), "nothing came any more");
    private volatile boolean wanted;
    private volatile long notBefore = Long.MIN_VALUE;

    /** [what]: "get_car_info" or "get_arrivals". */
    public ServicesFeed(String what, Looper thread, Taker taker) {
        this.what = what;
        this.taker = taker;
        handler = new Handler(thread, message -> {
            came(message.getData());
            return true;
        });
        messenger = new Messenger(handler);
    }

    /** Services sends it now. */
    public boolean on() {
        return link.get() != null;
    }

    /** Whether Services sends it from now on. Not on the main thread, and one at a time with {@link #stop}: it waits for the other app. */
    public boolean start(Context context) {
        if (on()) return true;
        long now = SystemClock.elapsedRealtime();
        if (now < notBefore) return false;
        ContentProviderClient client = null;
        try {
            client = context.getContentResolver().acquireUnstableContentProviderClient(SERVICES);
            if (client == null) return false;
            Bundle info = client.call("info", null, null);
            if (info == null || info.getInt("api") < API) {
                notBefore = now + OLD_MS;
                return false;
            }
            wanted = true;      // the first one can come before the answer
            Bundle answer = client.call("send_changes", null, asked(true));
            IBinder sender = answer == null || !answer.getBoolean("ok") ? null : answer.getBinder("sender");
            if (sender == null) {
                wanted = false;
                notBefore = now + REFUSED_MS;
                return false;
            }
            Link next = new Link(client, sender);
            sender.linkToDeath(next, 0);
            client = null;
            link.set(next);
            listen();
            Log.i(TAG, what + ": sent by Services");
            return true;
        } catch (Throwable error) {
            wanted = false;
            notBefore = now + REFUSED_MS;
            Log.i(TAG, what + ": not sent: " + error);
            return false;
        } finally {
            if (client != null) client.close();
        }
    }

    /** Nobody needs it now. Not on the main thread. */
    public void stop() {
        wanted = false;
        Link l = link.getAndSet(null);
        if (l == null) return;
        handler.removeCallbacks(silent);
        try {
            l.client.call("send_changes", null, asked(false));
        } catch (Throwable gone) {
            Log.d(TAG, "could not end it: " + gone);
        }
        l.close();
        Log.i(TAG, what + ": not needed now");
    }

    private Bundle asked(boolean on) {
        Bundle b = new Bundle();
        b.putString("what", what);
        b.putParcelable("to", messenger);
        b.putBoolean("on", on);
        return b;
    }

    private void listen() {
        handler.removeCallbacks(silent);
        handler.postDelayed(silent, SILENT_MS);
    }

    private void came(Bundle values) {
        if (!wanted) return;
        listen();
        taker.take(values);
        String error = values.getString("error");
        if ("not_allowed".equals(error) || "off".equals(error)) lost(link.get(), error);       // Services' last one
    }

    private void lost(Link l, String why) {
        if (l == null || !link.compareAndSet(l, null)) return;
        wanted = false;
        handler.removeCallbacks(silent);
        l.close();
        Log.i(TAG, what + ": " + why);
        taker.lost();
    }
}
