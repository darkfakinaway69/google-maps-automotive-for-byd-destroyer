package app.mapsvoice.extension.maps.byd;

import android.app.Application;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Arrays;

/**
 * The car's battery for Maps' own electric-car planner (owner, 2026-12-19: only the stock planner's look and elements).
 * <p>
 * Maps plans for an electric car only with an energy model from the car maker (content://google_maps_energy/model). A BYD
 * head unit has none, so the patch connects Maps to this class instead:
 * <ul>
 * <li>{@link #attach}: Maps' Application, before any of Maps' code. The choice (BYD Settings → EV/Hybrid not Off, Maps'
 * main process) is made here once, so every hook gives the same answer all along;</li>
 * <li>{@link #connectorTypes}: Maps sees an electric car with a Type 2 plug;</li>
 * <li>{@link #energyListener}, {@link #energyAuthority}, {@link #energyPermission}: Maps creates its energy-model
 * listener for this app's own authority (Maps' package + {@link #AUTHORITY_SUFFIX}, served by EnergyModelProvider), without the car maker's permission;</li>
 * <li>{@link #resolveProvider}: Maps accepts that provider (it looks among system apps only);</li>
 * <li>{@link #ownsEnergyModel}, {@link #openEnergyModel}: Maps reads the model from here.</li>
 * </ul>
 * Everything about the car comes from BYD Destroyer Services (owner, 2026-12-27: Maps can't work out a hybrid, so Services does):
 * every 10 s {@code get_arrivals} (API 16) gives the battery, the energy model it learned from this car's driving, in Google's own
 * parts, and what a trip leaves of the battery and the fuel ({@link #arrival}). Maps must be allowed there. A reading older than
 * 30 s withdraws the model, so Maps never plans with an old battery. Maps is told only when the model changes. An older Services has
 * no {@code get_arrivals}: then the battery and the model come from get_car_info, and there is no fuel on arrival. Logcat tag
 * {@code MapsEnergyFeed}.
 */
@SuppressWarnings("unused")
public final class EnergyFeed {
    private static final String TAG = "MapsEnergyFeed";
    /** After Maps' package name: must match the provider the patch adds to the manifest (which names it the same way). */
    static final String AUTHORITY_SUFFIX = ".mapsvoice.byd.energy";
    /** This app's authority and model URI, set at {@link #decide}. */
    private static volatile String authority = AUTHORITY_SUFFIX;
    private static volatile Uri modelUri = Uri.EMPTY;
    private static final Uri SERVICES = Uri.parse("content://com.gil.byd.destroyer.services.car");
    /** Maps' name for the Type 2 (AC) plug. */
    private static final String TYPE_2 = "MENNEKES";
    private static final long FIRST_READ_MS = 1_000, READ_EVERY_MS = 10_000, FRESH_MS = 30_000;

    /** Null until decided: at {@link #attach}, or at the first hook if Maps' Application was not reached. */
    private static volatile Boolean on;
    private static volatile Context context;
    private static volatile byte[] model;
    private static volatile long readAt = Long.MIN_VALUE / 2;
    private static volatile int percent = -1;
    /** What Services says a trip leaves, by the percent of the battery's size it takes (API 16); null without. */
    private static volatile int[] arriveBattery, arriveFuel;
    /** The level the car keeps now, whether the learning has enough km and how many, from Services; -1 without. */
    private static volatile int keptLevel = -1, learnedKm = -1;
    private static volatile boolean learned, oldServices;
    private static volatile String lastNote;
    private static Handler reader;

    private EnergyFeed() {
    }

    // ---- The choice ----

    /** Maps' Application.attachBaseContext, first: decides for this process and starts reading. */
    public static void attach(Context base) {
        try {
            decide(base);
        } catch (Throwable t) {
            Log.w(TAG, "start failed", t);
        }
    }

    static boolean isOn() {
        Boolean o = on;
        if (o != null) return o;
        Context c = BydCar.context();
        return c != null && decide(c);
    }

    private static synchronized boolean decide(Context c) {
        if (on != null) return on;
        String process = Application.getProcessName();
        boolean yes = HybridBattery.mode(c) != HybridBattery.OFF && (process == null || process.equals(c.getPackageName()));
        authority = c.getPackageName() + AUTHORITY_SUFFIX;
        modelUri = Uri.parse("content://" + authority + "/model");
        on = yes;
        if (yes) {
            context = c;
            HandlerThread thread = new HandlerThread(TAG);
            thread.start();
            reader = new Handler(thread.getLooper());
            reader.postDelayed(EnergyFeed::read, FIRST_READ_MS);
        }
        Log.i(TAG, yes ? "on: Maps plans with the car's battery from BYD Destroyer Services" : "off");
        return yes;
    }

    /** The car's battery (%) from a fresh reading, -1 without one. */
    static int percent() {
        return fresh() ? percent : -1;
    }

    /**
     * The battery and the fuel (%) on arrival, worked out by Services, when Maps' figure as for an electric car is [maps]; null without a
     * fresh answer. Maps' figure only says how much energy the trip takes: the battery now minus it.
     */
    static int[] arrival(int maps) {
        int[] b = arriveBattery, f = arriveFuel;
        int now = percent();
        if (now < 0 || b == null || f == null || b.length == 0 || b.length != f.length) return null;
        int takes = now - maps;
        if (takes <= 0) return new int[]{maps, f[0]};      // charged on the way
        int at = Math.min(takes, b.length - 1);
        return new int[]{b[at], f[at]};
    }

    /** The level the car keeps now (%), from Services; -1 without. */
    static int keptLevel() {
        return fresh() ? keptLevel : -1;
    }

    /** What Services works from, for the settings page. */
    static String source() {
        if (!fresh()) return "No reading from BYD Destroyer Services right now";
        if (oldServices) return "Update BYD Destroyer Services to see the fuel on arrival";
        return (learned ? "Learned from " + learnedKm + " km of your driving" : "A starting guess: " + learnedKm + " km learned so far")
                + ". The car keeps the battery at " + keptLevel + "%";
    }

    private static boolean fresh() {
        return SystemClock.elapsedRealtime() - readAt <= FRESH_MS;
    }

    // ---- Injection points ----

    /** Every read of Maps' demo_ev_connector_types setting. */
    public static String connectorTypes(String original) {
        return isOn() ? TYPE_2 : original;
    }

    /** The energy-model listener factory's switch (at first: an electric car outside the system user). */
    public static boolean energyListener(boolean original) {
        return original || isOn();
    }

    /** The listener's authority (google_maps_energy). */
    public static String energyAuthority(String original) {
        return isOn() ? authority : original;
    }

    /** The permission Maps checks before reading (android.car.permission.CAR_ENERGY): none for this app's provider. */
    public static String energyPermission(String original) {
        return isOn() ? null : original;
    }

    /** Every provider lookup in Maps: unchanged, except this app's own authority is found though it isn't a system app. */
    public static ProviderInfo resolveProvider(PackageManager packageManager, String name, int flags) {
        if (isOn() && authority.equals(name)) flags &= ~PackageManager.MATCH_SYSTEM_ONLY;
        return packageManager.resolveContentProvider(name, flags);
    }

    /** The listener's read: whether it is this app's model (then {@link #openEnergyModel} answers, not Maps' resolver). */
    public static boolean ownsEnergyModel(Uri uri) {
        return isOn() && modelUri.equals(uri);
    }

    /** The model, or null without a fresh reading (Maps then withdraws it). */
    public static InputStream openEnergyModel(Uri uri) {
        byte[] m = model;
        return m == null || !fresh() ? null : new ByteArrayInputStream(m);
    }

    // ---- Reading BYD Destroyer Services ----

    private static void read() {
        try {
            Bundle car = null;
            boolean old = false;
            try {
                car = context.getContentResolver().call(SERVICES, "get_arrivals", null, null);
                old = car != null && !car.getBoolean("ok") && "unknown_method".equals(car.getString("error"));
                if (old) car = context.getContentResolver().call(SERVICES, "get_car_info", null, null);
            } catch (Throwable missing) {
                note("BYD Destroyer Services can't be read (not installed?)");
            }
            if (car != null && !car.getBoolean("ok")) {
                note("BYD Destroyer Services: " + car.getString("message"));
            } else if (car != null) {
                double energy = car.getDouble("battery_energy", Double.NaN);
                double capacity = car.getDouble("battery_capacity", Double.NaN);
                if (!(capacity > 0)) {
                    note("BYD Destroyer Services has no battery size: a version with API 9 or newer is needed");
                } else if (!(energy >= 0)) {
                    note("the car's battery is unknown right now");
                } else {
                    int capacityWh = (int) Math.round(capacity * 1000);
                    int energyWh = (int) Math.min(capacityWh, Math.round(energy * 1000));
                    percent = Math.round(100f * energyWh / capacityWh);
                    oldServices = old;
                    arriveBattery = car.getIntArray("arrive_battery");
                    arriveFuel = car.getIntArray("arrive_fuel");
                    keptLevel = car.getInt("kept_level", -1);
                    learnedKm = car.getInt("learned_km", 0);
                    learned = car.getBoolean("learned");
                    double constantN = car.getDouble("road_constant_n", Double.NaN), quadraticN = car.getDouble("road_quadratic_n", Double.NaN);
                    double baseW = car.getDouble("aux_base_w", Double.NaN), acWPerC = car.getDouble("aux_ac_w_per_c", Double.NaN);
                    Climate climate = new Climate(car.containsKey("ac_on") ? car.getBoolean("ac_on") : null,
                            car.containsKey("temp_outside") ? car.getInt("temp_outside") : null,
                            car.containsKey("temp_set") ? car.getInt("temp_set") : null);
                    readAt = SystemClock.elapsedRealtime();
                    Car c = Car.of(capacityWh, car.getInt("mass_kg"), car.getInt("motor_w"), car.getInt("charging_w"));
                    if (constantN > 0 && quadraticN > 0 && baseW >= 0 && acWPerC >= 0) {
                        // Services' formula in Google's own parts: the road load at the battery, and the car's own load and the A/C
                        // as watts over the trip's time.
                        show(c.model(energyWh, constantN, quadraticN, Car.LEARNED_LOSSES, baseW, acWPerC, climate));
                        note((learned || old ? "learned: " : "starting guess: ") + Math.round(constantN) + " N + "
                                + String.format(java.util.Locale.ROOT, "%.3f", quadraticN) + " N per (m/s)², " + Math.round(baseW) + " W + A/C "
                                + Math.round(acWPerC) + " W per °C; " + climate);
                    } else {
                        // An older Services that has learned nothing yet: the car's published figures at the wheels.
                        show(c.model(energyWh, c.rollingN, c.dragN, Car.ESTIMATED_LOSSES, Car.GUESS_BASE_W, Car.GUESS_AC_W_PER_C, climate));
                    }
                    note("battery " + energyWh + " of " + capacityWh + " Wh, kept level " + keptLevel
                            + (arriveFuel == null ? ", no fuel on arrival" : ", arrivals for trips up to " + (arriveFuel.length - 1) + "% of the battery"));
                }
            }
            if (!fresh()) show(null);
        } catch (Throwable t) {
            note("reading failed: " + t);
        }
        reader.postDelayed(EnergyFeed::read, READ_EVERY_MS);
    }

    /** Keeps [next] as Maps' model and tells Maps' listener, only when it changed. */
    private static void show(byte[] next) {
        if (Arrays.equals(model, next)) return;
        model = next;
        if (next == null) note("no fresh battery: Maps' model withdrawn");
        try {
            context.getContentResolver().notifyChange(modelUri, null);
        } catch (RuntimeException e) {
            Log.w(TAG, "Maps not told of the new model", e);
        }
    }

    private static void note(String text) {
        if (text.equals(lastNote)) return;
        lastNote = text;
        Log.i(TAG, text);
    }

    // ---- The car ----

    /**
     * What Maps needs to know about the car besides its battery: figures for the BYD Destroyer 05 (DM-i), by the two
     * batteries Services offers. The smaller (8.3 kWh, Dynamic) with a 132 kW motor and 3.3 kW AC charging, the larger
     * (18.3 kWh, Premium) with 145 kW and 6.6 kW. Mass: kerb weight plus a 75 kg driver. Road load: rolling resistance
     * 0.009 × weight; drag ½ · 1.2 kg/m³ · Cd 0.28 · 2.33 m² frontal area (1,837 × 1,495 mm body). Estimates from the
     * car's published size and weight, not measured.
     */
    static final class Car {
        final int capacityWh, massKg, motorW, chargingW;
        final float rollingN, dragN;

        private Car(int capacityWh, int massKg, int motorW, int chargingW) {
            this.capacityWh = capacityWh;
            this.massKg = massKg;
            this.motorW = motorW;
            this.chargingW = chargingW;
            this.rollingN = 0.009f * 9.81f * massKg;
            this.dragN = 0.5f * 1.2f * 0.28f * 2.33f;
        }

        /** With Services' figures; an older Services has none: by the battery, the smaller one's car up to 12 kWh, the larger's above. */
        static Car of(int capacityWh, int massKg, int motorW, int chargingW) {
            if (massKg > 0 && motorW > 0 && chargingW > 0) return new Car(capacityWh, massKg, motorW, chargingW);
            return capacityWh <= 12_000
                    ? new Car(capacityWh, 1_500 + 75, 132_000, 3_300)
                    : new Car(capacityWh, 1_620 + 75, 145_000, 6_600);
        }

        /** Losses as fractions of the power: [0] driving, [1] braking (regen). */
        static final double[] LEARNED_LOSSES = {0, 0.3}, ESTIMATED_LOSSES = {0.12, 0.3};
        /** Before anything is learned: the car's own load and the A/C per °C (Services' starting guess). */
        static final double GUESS_BASE_W = 250, GUESS_AC_W_PER_C = 100;

        /**
         * Google's energy model (its VehicleEnergyModel, as BYD's DiCarServer carries it; speeds in m/s, powers in W):
         * 1 vehicle {2 mass, 3 battery Wh, 4 capacity Wh (each {1 mean}), 5 HVAC status (1 off, 2 on), 6 reference air
         * density kg/m³, 7 outside °C, 9 motor W, 10 charging W}; 2 road load {1 constant N, 2 per m/s, 3 per (m/s)²,
         * each {1 mean}}; 3 drivetrain losses {7 per speed: {1 m/s, 2 per power: {1 W (sint32), 2 loss {1 W}}}};
         * 7 drain by outside temperature: {1 °C, 2 HVAC W, 4 total W (each {1 mean})}.
         * <p>
         * [losses]: what the drivetrain loses, as fractions of the power when driving and braking. Learned figures are
         * measured at the battery, so they lose nothing more when driving; braking gets back 70% (a usual regen).
         * [baseW], [acWPerC]: the car's own load and the A/C per °C the outside is above the set temperature (at least 1
         * °C, as Services learns it); the A/C only while it cools. The air density is the outside air's, so Google keeps
         * the drag as learned.
         */
        byte[] model(int energyWh, double constantN, double quadraticN, double[] losses, double baseW, double acWPerC,
                Climate climate) {
            float outside = climate.outside();
            Proto vehicle = new Proto()
                    .message(2, new Proto().number(1, massKg))
                    .message(3, new Proto().number(1, energyWh))
                    .message(4, new Proto().number(1, capacityWh));
            if (climate.ac != null) vehicle.number(5, climate.ac ? 2 : 1);
            vehicle.decimal(6, Climate.airDensity(outside))
                    .decimal(7, outside)
                    .number(9, motorW)
                    .number(10, chargingW);
            Proto road = new Proto()
                    .message(1, new Proto().decimal(1, (float) constantN))
                    .message(2, new Proto().decimal(1, 0f))
                    .message(3, new Proto().decimal(1, (float) quadraticN));
            Proto drivetrain = new Proto();
            for (int speed = 0; speed <= 50; speed += 10) {
                Proto series = new Proto().decimal(1, speed);
                for (int kw : new int[]{-100, -75, -50, -25, 0, 25, 50, 75, 100, 150}) {
                    int watts = kw * 1000;
                    int loss = (int) Math.round(Math.abs(watts) * (watts < 0 ? losses[1] : losses[0]));
                    series.message(2, new Proto().signed(1, watts).message(2, new Proto().number(1, loss)));
                }
                drivetrain.message(7, series);
            }
            Proto model = new Proto().message(1, vehicle).message(2, road).message(3, drivetrain);
            for (int t = -10; t <= 45; t += 5) {
                int hvac = (int) Math.round(climate.cooling(t) ? acWPerC * Math.max(1, t - climate.set()) : 0);
                int total = (int) Math.round(baseW) + hvac;
                model.message(7, new Proto().decimal(1, t)
                        .message(2, new Proto().number(1, hvac))
                        .message(4, new Proto().number(1, total)));
            }
            return model.bytes();
        }
    }

    /**
     * The climate for Google's model: whether the A/C cools (null: not reported), the outside and the set temperature.
     * Without a reported outside temperature, the last one reported, else 30 °C; without a set one, 24 °C.
     */
    static final class Climate {
        private static volatile float lastOutside = 30f;
        final Boolean ac;
        private final Integer outside, set;

        Climate(Boolean ac, Integer outside, Integer set) {
            this.ac = ac;
            this.outside = outside;
            this.set = set;
            if (outside != null) lastOutside = outside;
        }

        float outside() {
            return outside != null ? outside : lastOutside;
        }

        int set() {
            return set != null ? set : 24;
        }

        /** Whether the A/C draws power at [t] °C outside: as reported; not reported, from 24 °C up (a hot climate). */
        boolean cooling(int t) {
            return ac != null ? ac : t >= 24;
        }

        /** Dry air at sea level, kg/m³. */
        static float airDensity(float celsius) {
            return (float) (101325.0 / (287.05 * (celsius + 273.15)));
        }

        @Override
        public String toString() {
            return "A/C " + (ac == null ? "?" : ac ? "on" : "off") + ", outside " + outside() + " °C, set " + set() + " °C";
        }
    }

    /** Writes protobuf fields: whole numbers, floats and nested messages. */
    static final class Proto {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream();

        Proto number(int field, int value) {
            tag(field, 0);
            unsigned(value);
            return this;
        }

        /** A signed whole number (sint32: zigzag). */
        Proto signed(int field, int value) {
            tag(field, 0);
            unsigned((value << 1) ^ (value >> 31));
            return this;
        }

        Proto decimal(int field, float value) {
            tag(field, 5);
            int bits = Float.floatToIntBits(value);
            for (int i = 0; i < 4; i++) out.write(bits >> (8 * i));
            return this;
        }

        Proto message(int field, Proto inner) {
            byte[] b = inner.bytes();
            tag(field, 2);
            unsigned(b.length);
            out.write(b, 0, b.length);
            return this;
        }

        byte[] bytes() {
            return out.toByteArray();
        }

        private void tag(int field, int wireType) {
            unsigned(field << 3 | wireType);
        }

        private void unsigned(int value) {
            while ((value & ~0x7F) != 0) {
                out.write(value & 0x7F | 0x80);
                value >>>= 7;
            }
            out.write(value);
        }
    }
}
