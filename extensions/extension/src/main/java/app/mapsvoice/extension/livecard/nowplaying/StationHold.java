package app.mapsvoice.extension.livecard.nowplaying;

/**
 * Keeps the radio's station still on the card. BYD's Media Center sends the station again whenever anything about it changes, and
 * on one and the same frequency it goes back and forth between "RDS" with the name, "RDS" without one and "FM 89.1 MHz" as the
 * reception changes; some stations also send their name in pieces (read from its code, 2027-01-02). The card followed each.
 */
final class StationHold {
    /** Another name on the same frequency is shown once it stayed this long: names sent in pieces never do. */
    static final long NAME_MS = 10_000;

    private String shown;
    private boolean named;
    private long frequency;
    private String waiting;
    private long waitingSince;

    /**
     * Whether the card should show this station now. [title] as the radio sends it, [name]: it is a name and not a frequency or
     * nothing, [frequency] as the radio says it, 0 if it doesn't, [now] in ms.
     */
    boolean take(String title, boolean name, long frequency, long now) {
        boolean same = shown != null && frequency != 0 && frequency == this.frequency;
        if (same && named && !title.equals(shown)) {
            if (!name) return false;   // the reception got worse: the name is still right
            if (!title.equals(waiting)) {
                waiting = title;
                waitingSince = now;
                return false;
            }
            if (now - waitingSince < NAME_MS) return false;
        }
        shown = title;
        named = name;
        this.frequency = frequency;
        waiting = null;
        return true;
    }

    /** How long until the name that waits may be shown, or -1. */
    long left(long now) {
        return waiting == null ? -1 : Math.max(0, waitingSince + NAME_MS - now);
    }

    void clear() {
        shown = waiting = null;
        named = false;
        frequency = 0;
    }
}
