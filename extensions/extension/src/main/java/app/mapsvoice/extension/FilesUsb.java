package app.mapsvoice.extension;

import android.content.Context;
import android.os.Process;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;

/**
 * Files by Google, "USB drives" patch: writes to Android's log what Files' USB drive lookup found, and every storage
 * volume Android reports (with the hidden details Files itself uses: disk type, state, user). The "Patch log" patch
 * records it, so a drive that doesn't show can be checked. Each different result is written once.
 */
@SuppressWarnings("unused")
public final class FilesUsb {
    private static final String TAG = "FilesUsb";
    private static String last;
    private static int reports;

    private FilesUsb() {
    }

    /** Injection point: right after Files' USB drive lookup, with its result (an Optional). */
    public static void report(Object result) {
        try {
            String found = describe(result, 0);
            synchronized (FilesUsb.class) {
                if (found.equals(last) || reports >= 20) return;
                last = found;
                reports++;
            }
            Log.i(TAG, "USB drive lookup found: " + found + " (Android user " + Process.myUserHandle() + ")");
            Context context = context();
            if (context == null) return;
            StorageManager storage = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
            if (storage == null) return;
            for (StorageVolume volume : storage.getStorageVolumes()) {
                Log.i(TAG, "volume: " + volume.getDescription(context) + ", uuid " + volume.getUuid() + ", "
                        + volume.getState() + ", removable " + volume.isRemovable() + ", primary " + volume.isPrimary()
                        + ", path " + call(volume, "getPath"));
            }
            try {
                List<?> volumes = (List<?>) StorageManager.class.getMethod("getVolumes").invoke(storage);
                if (volumes != null) {
                    for (Object info : volumes) {
                        Log.i(TAG, "volume info: " + oneLine(info));
                        Object disk = field(info, "disk");
                        if (disk != null) Log.i(TAG, "  disk: " + oneLine(disk));
                    }
                }
            } catch (Throwable error) {
                Log.i(TAG, "hidden volume list not available: " + error);
            }
        } catch (Throwable error) {
            Log.w(TAG, "report failed", error);
        }
    }

    /** Files' own objects have short obfuscated names: show their fields instead of a hash. */
    private static String describe(Object value, int depth) {
        if (value == null) return "null";
        Class<?> type = value.getClass();
        if (depth > 3 || type.getName().contains(".")) return String.valueOf(value);
        StringBuilder text = new StringBuilder("{");
        for (Class<?> c = type; c != null && !c.getName().contains("."); c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    if (text.length() > 1) text.append(", ");
                    text.append(describe(field.get(value), depth + 1));
                } catch (Throwable ignored) {
                }
            }
        }
        return text.append("}").toString();
    }

    private static String oneLine(Object value) {
        return String.valueOf(value).trim().replace("\n", " | ").replaceAll("\\s+", " ");
    }

    private static Object field(Object owner, String name) {
        try {
            Field field = owner.getClass().getField(name);
            return field.get(owner);
        } catch (Throwable error) {
            return null;
        }
    }

    private static Object call(Object owner, String name) {
        try {
            return owner.getClass().getMethod(name).invoke(owner);
        } catch (Throwable error) {
            return "?";
        }
    }

    private static Context context() {
        try {
            return (Context) Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
        } catch (Throwable error) {
            return null;
        }
    }
}
