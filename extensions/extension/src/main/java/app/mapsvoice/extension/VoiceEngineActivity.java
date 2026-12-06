package app.mapsvoice.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Process;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The "Maps voice" tile: opened from the app list, it shows Maps' icon. Choose the engine, try it (Test voice) and see
 * what Maps' voice did (Status). It runs in Maps' process, so it sees Maps' own state.
 */
public final class VoiceEngineActivity extends Activity {
    private static final int THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        VoiceEngine.remember(this);
        showChooser();
    }

    private void showChooser() {
        String current = VoiceEngine.stored(this);
        List<String> choices = new ArrayList<>();
        choices.add(VoiceEngine.MAPS);
        choices.add(VoiceEngine.SYSTEM);
        for (String[] engine : VoiceEngine.installedEngines(this)) choices.add(engine[0]);
        // A chosen engine that was removed stays listed, so the dialog shows what is chosen.
        if (!choices.contains(current)) choices.add(current);
        String[] labels = new String[choices.size()];
        int checked = 0;
        for (int index = 0; index < labels.length; index++) {
            labels[index] = label(choices.get(index));
            if (choices.get(index).equals(current)) checked = index;
        }
        new AlertDialog.Builder(this, THEME)
                .setTitle("Maps voice engine")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    dialog.dismiss();
                    String picked = choices.get(which);
                    if (picked.equals(current)) showChooser();
                    else confirmRestart(picked);
                })
                .setPositiveButton("Test voice", (dialog, which) -> testVoice())
                .setNeutralButton("Status", (dialog, which) -> showStatus())
                .setNegativeButton("Close", (dialog, which) -> finish())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    // Maps reads the choice once per process, so it closes to use a new one.
    private void confirmRestart(String choice) {
        new AlertDialog.Builder(this, THEME)
                .setTitle("Maps voice engine")
                .setMessage("Maps closes to use " + label(choice) + ". Active navigation stops. Open Maps again after.")
                .setPositiveButton("Close Maps", (dialog, which) -> {
                    VoiceEngine.save(this, choice);
                    finishAffinity();
                    Process.killProcess(Process.myPid());
                })
                .setNegativeButton("Cancel", (dialog, which) -> showChooser())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    private void showStatus() {
        String inUse = VoiceEngine.appliedOrNull();
        String system = VoiceEngine.systemDefault(this);
        StringBuilder text = new StringBuilder()
                .append("Chosen: ").append(label(VoiceEngine.stored(this)))
                .append("\nIn use since Maps started: ").append(inUse == null ? "not read yet" : label(inUse))
                .append("\nAndroid default engine: ").append(system == null ? "none" : system)
                .append("\n\nMaps' voice uses: ")
                .append(VoiceEngine.givenEngine == null ? "not created yet (start navigation)" : VoiceEngine.givenEngine)
                .append("\nGoogle TTS names redirected: ").append(VoiceEngine.nameRedirects)
                .append("\nEngine: ").append(VoiceEngine.initResult)
                .append("\nLanguage: ").append(VoiceEngine.language)
                .append("\nPrompts asked: ").append(VoiceEngine.prompts)
                .append(VoiceEngine.refused > 0 ? " (" + VoiceEngine.refused + " refused)" : "")
                .append("\nPrompts made: ").append(VoiceEngine.done).append(", failed: ").append(VoiceEngine.failed)
                .append(VoiceEngine.failed > 0 && VoiceEngine.lastError != 0 ? " (last error " + VoiceEngine.lastError + ")" : "")
                .append("\n\nInstalled engines:");
        for (String[] engine : VoiceEngine.installedEngines(this)) {
            text.append("\n· ").append(engine[1]).append(" (").append(engine[0]).append(")");
        }
        new AlertDialog.Builder(this, THEME)
                .setTitle("Maps voice status")
                .setMessage(text.toString())
                .setPositiveButton("Back", (dialog, which) -> showChooser())
                .setNeutralButton("Refresh", (dialog, which) -> showStatus())
                .setOnCancelListener(dialog -> finish())
                .show();
    }

    /** Speaks a sentence with the engine Maps' voice gets for the saved choice, and shows which engine answered. */
    private void testVoice() {
        String asked = VoiceEngine.packageFor(this, VoiceEngine.stored(this));
        final TextToSpeech[] holder = new TextToSpeech[1];
        try {
            holder[0] = new TextToSpeech(getApplicationContext(), status -> {
                TextToSpeech tts = holder[0];
                if (tts == null) return;
                if (status != TextToSpeech.SUCCESS) {
                    showResult("The engine did not start (code " + status + ").");
                    tts.shutdown();
                    return;
                }
                String used = currentEngine(tts);
                tts.setLanguage(Locale.getDefault());
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) {
                    }

                    @Override
                    public void onDone(String id) {
                        tts.shutdown();
                    }

                    @Override
                    @SuppressWarnings("deprecation")
                    public void onError(String id) {
                        tts.shutdown();
                    }
                });
                tts.speak("In two hundred meters, turn right.", TextToSpeech.QUEUE_FLUSH, null, "maps_voice_test");
                showResult("Asked for: " + asked + "\nSpeaking with: " + (used == null ? "unknown" : label(used)));
            }, asked);
        } catch (Throwable error) {
            showResult("Test failed: " + error);
        }
    }

    private void showResult(String message) {
        runOnUiThread(() -> {
            if (isFinishing()) return;
            new AlertDialog.Builder(this, THEME)
                    .setTitle("Test voice")
                    .setMessage(message)
                    .setPositiveButton("Back", (dialog, which) -> showChooser())
                    .setOnCancelListener(dialog -> finish())
                    .show();
        });
    }

    /** The engine a TextToSpeech bound to (Android's own field; null if hidden). */
    private static String currentEngine(TextToSpeech tts) {
        try {
            Field field = TextToSpeech.class.getDeclaredField("mCurrentEngine");
            field.setAccessible(true);
            Object value = field.get(tts);
            return value instanceof String ? (String) value : null;
        } catch (Throwable error) {
            return null;
        }
    }

    private String label(String choice) {
        if (VoiceEngine.MAPS.equals(choice)) return "Maps' default (Google TTS)";
        if (VoiceEngine.SYSTEM.equals(choice)) {
            String engine = VoiceEngine.packageFor(this, choice);
            String name = VoiceEngine.engineLabel(this, engine);
            return "System default" + (name != null ? " (" + name + ")" : "");
        }
        String name = VoiceEngine.engineLabel(this, choice);
        return name != null ? name + " (" + choice + ")" : choice + " (not installed)";
    }
}
