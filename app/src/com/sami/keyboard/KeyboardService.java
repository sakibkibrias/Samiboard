package com.sami.keyboard;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.inputmethodservice.InputMethodService;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Toast;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONObject;

public class KeyboardService extends InputMethodService implements KeyboardView.Listener {
    private KeyboardView view;
    private SoundPool soundPool;
    // Original synthesized iOS-style clicks, one per key type (letter tak,
    // deeper space, delete, return, brighter shift/123 modifier). Indexed by
    // KeyboardView.FB_* kind; preloaded in onCreate for low latency.
    private final int[] clickIds = new int[5];
    private int loadedPack = -1;
    private void loadPack(int pack) {
        if (soundPool == null || pack == loadedPack) return;
        for (int i = 0; i < 5; i++) { if (clickIds[i] != 0) soundPool.unload(clickIds[i]); clickIds[i] = 0; }
        for (int i = 0; i < 5; i++) {
            int res = getResources().getIdentifier(String.format("snd%02d_%s", pack, Sounds.KINDS[i]), "raw", getPackageName());
            if (res != 0) clickIds[i] = soundPool.load(this, res, 1);
        }
        loadedPack = pack;
    }
    private final java.util.Random clickRandom = new java.util.Random();
    private final StringBuilder composing = new StringBuilder(); // Avro / Pinyin buffer
    private String composingLang = "bn-avro";
    // Korean jamo composition state
    private int koInit = -1, koMed = -1, koFin = 0;
    private static final String KO_INIT = "\u3131\u3132\u3134\u3137\u3138\u3139\u3141\u3142\u3143\u3145\u3146\u3147\u3148\u3149\u314a\u314b\u314c\u314d\u314e";
    private static final String KO_MED = "\u314f\u3150\u3151\u3152\u3153\u3154\u3155\u3156\u3157\u3158\u3159\u315a\u315b\u315c\u315d\u315e\u315f\u3160\u3161\u3162\u3163";
    private static final String KO_FIN = "\u0000\u3131\u3132\u3133\u3134\u3135\u3136\u3137\u3139\u313a\u313b\u313c\u313d\u313e\u313f\u3140\u3141\u3142\u3144\u3145\u3146\u3147\u3148\u314a\u314b\u314c\u314d\u314e";
    private long lastSpaceTime = 0;
    private ClipboardManager clipboard;
    private SpeechRecognizer recognizer;
    private boolean listening = false;
    // Live dictation: partial results are shown at the cursor as composing
    // text while speaking, so mistakes are visible before the final result.
    private boolean dictationActive = false;   // session running / awaiting final
    private boolean dictationComposing = false; // partial text currently at cursor
    private String dictationPrefix = "";        // space needed before dictated text
    private String lastPartial = "";            // last partial shown (no prefix)
    private int dictationSession = 0;           // guards stale callbacks after cancel
    private final android.os.Handler dictationHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable dictationTimeout;
    private final ClipboardManager.OnPrimaryClipChangedListener clipListener = () -> captureClip();

    @Override public void onCreate() {
        super.onCreate();
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
        soundPool = new SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build();
        loadPack(getSharedPreferences("kb", MODE_PRIVATE).getInt("soundPack", 4));
        clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.addPrimaryClipChangedListener(clipListener);
    }

    // ---------- Clipboard history ----------
    private List<String> loadClips() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs().getString("clips", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception e) {}
        return out;
    }
    private void saveClips(List<String> clips) {
        JSONArray a = new JSONArray();
        for (String c : clips) a.put(c);
        prefs().edit().putString("clips", a.toString()).apply();
    }
    // Pinned clips: separate persistent list, never trimmed/auto-deleted.
    private List<String> loadPinned() {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs().getString("pinnedClips", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception e) {}
        return out;
    }
    private void savePinned(List<String> pinned) {
        JSONArray a = new JSONArray();
        for (String c : pinned) a.put(c);
        prefs().edit().putString("pinnedClips", a.toString()).apply();
    }
    private void pushClipsToView() {
        if (view != null) view.setClips(loadClips(), loadPinned());
    }
    private void captureClip() {
        try {
            if (clipboard == null || !clipboard.hasPrimaryClip()) return;
            ClipData cd = clipboard.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return;
            CharSequence t = cd.getItemAt(0).coerceToText(this);
            if (t == null) return;
            String text = t.toString().trim();
            if (text.isEmpty()) return;
            if (text.length() > 5000) text = text.substring(0, 5000);
            if (loadPinned().contains(text)) {
                // Already pinned: stays in Pinned, not duplicated into Recent.
                if (view != null && view.isClipboardOpen()) pushClipsToView();
                return;
            }
            List<String> clips = loadClips();
            clips.remove(text);
            clips.add(0, text);
            while (clips.size() > 20) clips.remove(clips.size() - 1); // recent only
            saveClips(clips);
            if (view != null && view.isClipboardOpen()) pushClipsToView();
        } catch (Exception e) {}
    }
    @Override public void onClipboard() {
        captureClip();
        if (view != null) { pushClipsToView(); view.showClipboard(true); }
    }
    @Override public void onTogglePin(String text, boolean pinned) {
        List<String> clips = loadClips(), pins = loadPinned();
        if (pinned) { // unpin -> back to top of Recent
            pins.remove(text);
            clips.remove(text); clips.add(0, text);
            while (clips.size() > 20) clips.remove(clips.size() - 1);
        } else {      // pin -> top of Pinned, out of Recent (never auto-deleted)
            clips.remove(text);
            pins.remove(text); pins.add(0, text);
        }
        saveClips(clips); savePinned(pins);
        pushClipsToView(); // panel stays open
    }
    @Override public void onPasteClip(String text) {
        finalizeDictationPartial();
        commitComposing();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(text, 1);
        if (view != null) view.showClipboard(false);
        updateSuggestions();
    }
    @Override public void onDeleteClip(String text, boolean pinned) {
        if (pinned) { List<String> pins = loadPinned(); pins.remove(text); savePinned(pins); }
        else { List<String> clips = loadClips(); clips.remove(text); saveClips(clips); }
        pushClipsToView(); // panel stays open
    }
    @Override public void onOpenSettings() {
        Intent i = new Intent(this, MainActivity.class);
        i.putExtra("openPage", 1);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        startActivity(i);
    }

    @Override public View onCreateInputView() {
        // Reuse the same view for the life of the service: recreating it on
        // editor restarts (e.g. Messenger after sending) caused the flicker.
        if (view == null) view = new KeyboardView(this, this);
        // Transparent window so rounded top corners show the app behind.
        try {
            getWindow().getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        } catch (Exception e) {}
        if (view.getParent() instanceof ViewGroup)
            ((ViewGroup) view.getParent()).removeView(view);
        return view;
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Phone dark mode toggled while keyboard is up: System appearance follows live.
        if (view != null) view.refreshInPlace();
    }

    @Override public void onWindowShown() {
        super.onWindowShown();
        // playOpenAnimation() in onStartInputView/onAttached already marked it
        // shown; nothing to replay here.
    }

    @Override public void onWindowHidden() {
        if (view != null) view.onWindowHidden();
        super.onWindowHidden();
    }

    // Last editor identity, to tell a same-field restart (message sent:
    // preserve everything, no flicker) from a genuinely new app/field
    // (start again from the ABC letter interface).
    private String lastPackage = null;
    private int lastFieldId = 0;

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (view == null) return;
        boolean freshOpen = !view.isWindowShown();
        String pkg = info == null ? null : info.packageName;
        int fieldId = info == null ? 0 : info.fieldId;
        boolean sameField = pkg != null && pkg.equals(lastPackage) && fieldId == lastFieldId;
        // New session = keyboard was hidden (left the app / dismissed), or
        // a different app/field while visible. A restart in the same field
        // (e.g. Messenger after sending) is NOT a new session.
        boolean newSession = freshOpen || (!restarting && !sameField);
        if (freshOpen) {
            // Keyboard was hidden: full refresh + open animation (guarded in view).
            composing.setLength(0);
            view.resetToLetters();
            view.refreshTheme();
            view.playOpenAnimation();
            view.setComposingPreview("");
        } else if (newSession) {
            // Switched to another app/field with the keyboard still up:
            // start from ABC letters, clipboard panel closed.
            composing.setLength(0);
            view.resetToLetters();
            view.refreshInPlace();
            view.setComposingPreview("");
        } else {
            // Already visible, same field: editor restart after sending a
            // message. No open/theme animation, no rebuild, layer/shift/
            // language preserved; only sync composing + suggestions.
            view.refreshInPlace();
            InputConnection ic = getCurrentInputConnection();
            CharSequence before = ic == null ? null : ic.getTextBeforeCursor(1, 0);
            if (before == null || before.length() == 0) {
                // Field is empty (message just sent): stale Avro buffer cleared.
                composing.setLength(0);
                view.setComposingPreview("");
            }
            // else: mid-word restart, keep composing buffer/preview as-is.
            // Clipboard panel persists across this restart only; it closes
            // on a new session (above) or via back/paste.
            if (view.isClipboardOpen()) { pushClipsToView(); view.showClipboard(true); }
        }
        lastPackage = pkg;
        lastFieldId = fieldId;
        autoShift();
        updateSuggestions();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        // Leaving this field: keep whatever partial text was already shown
        // at the cursor in THIS field, and cancel so a late final result
        // cannot land in the next field.
        if (dictationActive || dictationComposing) cancelDictation(true);
        if (finishingInput) {
            learnBanglaComposing(); // finished Avro word still counts
            koCommit();
            commitComposing();
        }
        // Layer/clipboard are NOT reset here (a same-field restart may
        // follow); reset happens on window hidden / new editor session.
        super.onFinishInputView(finishingInput);
    }

    private void autoShift() {
        if (view == null || view.isBangla() || !view.isLatinLang() || !pref("autoCap")) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence before = ic.getTextBeforeCursor(2, 0);
        if (before == null || before.length() == 0
                || before.toString().endsWith(". ") || before.toString().endsWith("\n"))
            view.setShiftOnce();
    }

    private SharedPreferences prefs() { return getSharedPreferences("kb", MODE_PRIVATE); }
    private boolean pref(String key) { return prefs().getBoolean(key, true); }
    private boolean pref(String key, boolean def) { return prefs().getBoolean(key, def); }

    @Override public void onKeyFeedback(int kind) {
        loadPack(prefs().getInt("soundPack", 4));
        if (pref("sound") && soundPool != null && kind >= 0 && kind < clickIds.length
                && clickIds[kind] != 0) {
            float vol = Math.min(1f, prefs().getInt("soundVol", 85) / 100f);
            // No pitch variation: same click every press, like iOS.
            soundPool.play(clickIds[kind], vol, vol, 1, 0, 1.0f);
        }
        if (pref("haptic")) {
            Vibrator v = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= 26) {
                    int inten = prefs().getInt("hapticIntensity", 40);
                    v.vibrate(VibrationEffect.createOneShot(5 + inten / 8, 15 + inten * 2));
                } else v.vibrate(9);
            }
        }
    }

    private void commitComposing() {
        if (composing.length() == 0) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            if (composingLang.equals("zh")) {
                String[] cand = Languages.pinyinCandidates(composing.toString());
                ic.commitText(cand.length > 0 ? cand[0] : composing.toString(), 1);
            } else ic.commitText(Transliterator.convert(composing.toString()), 1);
        }
        composing.setLength(0);
        if (view != null) view.setComposingPreview("");
    }

    // ---------- Korean Hangul composition (jamo -> syllable) ----------
    private String koCurrent() {
        if (koInit >= 0 && koMed >= 0)
            return String.valueOf((char) (0xAC00 + (koInit * 21 + koMed) * 28 + koFin));
        if (koInit >= 0) return String.valueOf(KO_INIT.charAt(koInit));
        if (koMed >= 0) return String.valueOf(KO_MED.charAt(koMed));
        return "";
    }
    private void koShow() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String cur = koCurrent();
        if (cur.isEmpty()) { ic.setComposingText("", 1); ic.finishComposingText(); }
        else ic.setComposingText(cur, 1);
    }
    private void koCommit() {
        if (koInit < 0 && koMed < 0) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(koCurrent(), 1);
        koInit = -1; koMed = -1; koFin = 0;
    }
    private static int koCombineFin(int fin, char c) {
        String pair = "" + KO_FIN.charAt(fin) + c;
        String[] combos = {"\u3131\u3145","\u3134\u3148","\u3134\u314e","\u3139\u3131",
            "\u3139\u3141","\u3139\u3142","\u3139\u3145","\u3139\u314c","\u3139\u314d",
            "\u3139\u314e","\u3142\u3145"};
        int[] results = {3,5,6,9,10,11,12,13,14,15,18};
        for (int i = 0; i < combos.length; i++) if (combos[i].equals(pair)) return results[i];
        return -1;
    }
    private static int koCombineMed(int med, char v) {
        String pair = "" + KO_MED.charAt(med) + v;
        String[] combos = {"\u3157\u314f","\u3157\u3150","\u3157\u3163",
            "\u315c\u3153","\u315c\u3154","\u315c\u3163","\u3161\u3163"};
        int[] results = {9,10,11,14,15,16,19};
        for (int i = 0; i < combos.length; i++) if (combos[i].equals(pair)) return results[i];
        return -1;
    }
    private boolean koInput(String text) {
        if (text.length() != 1) return false;
        char c = text.charAt(0);
        int initIdx = KO_INIT.indexOf(c);
        int medIdx = KO_MED.indexOf(c);
        if (initIdx < 0 && medIdx < 0) return false;
        if (initIdx >= 0) { // consonant
            if (koInit < 0 && koMed < 0) koInit = initIdx;
            else if (koMed < 0) { koCommit(); koInit = initIdx; }
            else if (koFin == 0) {
                int finIdx = KO_FIN.indexOf(c);
                if (finIdx > 0) koFin = finIdx;
                else { koCommit(); koInit = initIdx; }
            } else {
                int combined = koCombineFin(koFin, c);
                if (combined > 0) koFin = combined;
                else { koCommit(); koInit = initIdx; }
            }
        } else { // vowel
            if (koInit < 0 && koMed < 0) koMed = medIdx;
            else if (koMed < 0) koMed = medIdx;
            else if (koFin > 0) {
                // final consonant moves to the next syllable
                int fin = koFin;
                int[] doubleFin = {3,5,6,9,10,11,12,13,14,15,18};
                int[] stayFin   = {1,4,4,8,8,8,8,8,8,8,17};
                char[] moveInit = {'\u3145','\u3148','\u314e','\u3131','\u3141','\u3142',
                                   '\u3145','\u314c','\u314d','\u314e','\u3145'};
                int stay = 0; char move = KO_FIN.charAt(fin);
                for (int i = 0; i < doubleFin.length; i++)
                    if (doubleFin[i] == fin) { stay = stayFin[i]; move = moveInit[i]; break; }
                koFin = stay;
                String prev = koCurrent();
                koInit = -1; koMed = -1; koFin = 0;
                InputConnection ic = getCurrentInputConnection();
                if (ic != null) ic.commitText(prev, 1);
                koInit = KO_INIT.indexOf(move);
                koMed = medIdx;
            } else {
                int combined = koCombineMed(koMed, c);
                if (combined >= 0) koMed = combined;
                else { koCommit(); koMed = medIdx; }
            }
        }
        koShow();
        return true;
    }
    private boolean koDelete() {
        if (koInit < 0 && koMed < 0) return false;
        if (koFin > 0) koFin = 0;
        else if (koMed >= 0) koMed = -1;
        else koInit = -1;
        koShow();
        return true;
    }

    // ---------- Auto-learning: words + bigrams (next-word prediction) ----------
    // English and Banglish (roman Bangla in English mode) share the latin
    // store; Bangla (Avro output) has its own script store so predictions
    // never cross scripts. Persisted in prefs; Reset Dictionary clears all
    // four keys and bumps learnedVersion so this cache reloads.
    private final Map<String, Integer> latinWords = new HashMap<>();
    private final Map<String, Integer> bnWords = new HashMap<>();
    private final Map<String, Map<String, Integer>> latinBigrams = new HashMap<>();
    private final Map<String, Map<String, Integer>> bnBigrams = new HashMap<>();
    private int learnedVersionLoaded = -1;

    private void ensureLearnedLoaded() {
        int v = prefs().getInt("learnedVersion", 0);
        if (v == learnedVersionLoaded) return;
        learnedVersionLoaded = v;
        latinWords.clear(); bnWords.clear(); latinBigrams.clear(); bnBigrams.clear();
        loadWordMap("learned", latinWords);
        loadWordMap("learnedBn", bnWords);
        loadBigramMap("bigrams", latinBigrams);
        loadBigramMap("bigramsBn", bnBigrams);
    }
    private void loadWordMap(String key, Map<String, Integer> out) {
        try {
            JSONObject o = new JSONObject(prefs().getString(key, "{}"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) { String w = it.next(); out.put(w, o.optInt(w, 0)); }
        } catch (Exception e) {}
    }
    private void loadBigramMap(String key, Map<String, Map<String, Integer>> out) {
        try {
            JSONObject o = new JSONObject(prefs().getString(key, "{}"));
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String prev = it.next();
                JSONObject inner = o.optJSONObject(prev);
                if (inner == null) continue;
                Map<String, Integer> m = new HashMap<>();
                Iterator<String> it2 = inner.keys();
                while (it2.hasNext()) { String w = it2.next(); m.put(w, inner.optInt(w, 0)); }
                if (!m.isEmpty()) out.put(prev, m);
            }
        } catch (Exception e) {}
    }
    private void saveLearned() {
        try {
            SharedPreferences.Editor ed = prefs().edit();
            ed.putString("learned", wordMapJson(latinWords));
            ed.putString("learnedBn", wordMapJson(bnWords));
            ed.putString("bigrams", bigramMapJson(latinBigrams));
            ed.putString("bigramsBn", bigramMapJson(bnBigrams));
            ed.apply();
        } catch (Exception e) {}
    }
    private String wordMapJson(Map<String, Integer> m) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Integer> e : m.entrySet()) o.put(e.getKey(), e.getValue());
        return o.toString();
    }
    private String bigramMapJson(Map<String, Map<String, Integer>> m) throws Exception {
        JSONObject o = new JSONObject();
        for (Map.Entry<String, Map<String, Integer>> e : m.entrySet()) {
            JSONObject inner = new JSONObject();
            for (Map.Entry<String, Integer> e2 : e.getValue().entrySet())
                inner.put(e2.getKey(), e2.getValue());
            o.put(e.getKey(), inner);
        }
        return o.toString();
    }
    private void pruneWords(Map<String, Integer> m, int cap) {
        while (m.size() > cap) {
            String worst = null; int worstCount = Integer.MAX_VALUE;
            for (Map.Entry<String, Integer> e : m.entrySet())
                if (e.getValue() < worstCount) { worstCount = e.getValue(); worst = e.getKey(); }
            if (worst == null) break;
            m.remove(worst);
        }
    }
    private void pruneBigrams(Map<String, Map<String, Integer>> m) {
        for (Map<String, Integer> inner : m.values()) pruneWords(inner, 24);
        while (m.size() > 2500) {
            String worst = null; int worstTotal = Integer.MAX_VALUE;
            for (Map.Entry<String, Map<String, Integer>> e : m.entrySet()) {
                int total = 0;
                for (int c : e.getValue().values()) total += c;
                if (total < worstTotal) { worstTotal = total; worst = e.getKey(); }
            }
            if (worst == null) break;
            m.remove(worst);
        }
    }

    private static boolean isBnChar(char c) {
        return (c >= 0x0980 && c <= 0x09FF) || c == 0x200C || c == 0x200D;
    }
    private static boolean isBnWord(String w) {
        if (w == null) return false;
        for (int i = 0; i < w.length(); i++) if (isBnChar(w.charAt(i))) return true;
        return false;
    }
    // Normalized learnable form, or null. Latin: lowercase a-z + internal
    // apostrophe, >=2 chars (plus "i"/"a"). Bangla: Bengali block only.
    private static String normalizeWord(String w) {
        if (w == null) return null;
        w = w.trim();
        if (w.isEmpty() || w.length() > 30) return null;
        if (isBnWord(w)) {
            boolean hasLetter = false;
            for (int i = 0; i < w.length(); i++) {
                char c = w.charAt(i);
                if (!isBnChar(c)) return null;
                if (Character.isLetter(c)) hasLetter = true;
            }
            return hasLetter ? w : null;
        }
        String lw = w.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        int a = 0, b = lw.length();
        while (a < b && lw.charAt(a) == '\'') a++;
        while (b > a && lw.charAt(b - 1) == '\'') b--;
        lw = lw.substring(a, b);
        if (lw.length() < 2 && !lw.equals("i") && !lw.equals("a")) return null;
        for (int i = 0; i < lw.length(); i++) {
            char c = lw.charAt(i);
            if (!((c >= 'a' && c <= 'z') || c == '\'')) return null;
        }
        return lw;
    }

    // Never learn from password fields or fields that opt out of
    // personalized learning; Predictive toggle OFF also stops learning.
    private boolean canLearn() {
        if (!pref("predictive")) return false;
        EditorInfo ei = getCurrentInputEditorInfo();
        if (ei == null) return false;
        if ((ei.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        int type = ei.inputType;
        int cls = type & InputType.TYPE_MASK_CLASS;
        int var = type & InputType.TYPE_MASK_VARIATION;
        if (cls == InputType.TYPE_CLASS_TEXT && (var == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || var == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) return false;
        if (cls == InputType.TYPE_CLASS_NUMBER
                && var == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return false;
        return true;
    }
    private boolean canUseLearned() {
        if (!pref("predictive")) return false;
        EditorInfo ei = getCurrentInputEditorInfo();
        return ei == null
                || (ei.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0;
    }

    /** Learn a finished word and, when known, which word came before it. */
    private void learnWord(String prevRaw, String wordRaw) {
        if (!canLearn()) return;
        String word = normalizeWord(wordRaw);
        if (word == null) return;
        ensureLearnedLoaded();
        boolean bn = isBnWord(word);
        Map<String, Integer> words = bn ? bnWords : latinWords;
        words.put(word, words.getOrDefault(word, 0) + 1);
        String prev = normalizeWord(prevRaw);
        if (prev != null && isBnWord(prev) == bn) {
            Map<String, Map<String, Integer>> bigrams = bn ? bnBigrams : latinBigrams;
            Map<String, Integer> next = bigrams.computeIfAbsent(prev, k -> new HashMap<>());
            next.put(word, next.getOrDefault(word, 0) + 1);
            pruneBigrams(bigrams);
        }
        pruneWords(words, 2500);
        saveLearned();
    }
    private void learnSequence(String prevRaw, String phrase) {
        if (phrase == null) return;
        String prev = prevRaw;
        for (String tok : tokenize(phrase)) {
            learnWord(prev, tok);
            if (normalizeWord(tok) != null) prev = tok;
        }
    }
    // Finished Avro composing word (space/punct/return/leaving field).
    private void learnBanglaComposing() {
        if (composing.length() == 0) return;
        InputConnection ic = getCurrentInputConnection();
        String prev = ic == null ? null : parseContext(ic, true).prev;
        learnWord(prev, Transliterator.convert(composing.toString()));
    }

    // ---------- Cursor context: current partial word + previous word ----------
    private static class Ctx { String cur = ""; String prev = null; }
    private static class Tok { String text; int start; int end; boolean bn; }
    private static List<Tok> tokenizeWithPos(String s) {
        List<Tok> out = new ArrayList<>();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            boolean bn = isBnChar(c);
            boolean latin = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || c == '\'' || c == '\u2019';
            if (!bn && !latin) { i++; continue; }
            int start = i;
            while (i < n) {
                char ch = s.charAt(i);
                boolean ok = bn ? isBnChar(ch)
                        : ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z')
                                || ch == '\'' || ch == '\u2019');
                if (!ok) break;
                i++;
            }
            Tok t = new Tok();
            t.text = s.substring(start, i); t.start = start; t.end = i; t.bn = bn;
            out.add(t);
        }
        return out;
    }
    private static List<String> tokenize(String s) {
        List<String> out = new ArrayList<>();
        for (Tok t : tokenizeWithPos(s)) out.add(t.text);
        return out;
    }
    private static boolean sentenceBoundary(String between) {
        for (int i = 0; i < between.length(); i++) {
            char c = between.charAt(i);
            if (c == '.' || c == '!' || c == '?' || c == '\u0964' || c == '\n') return true;
        }
        return false;
    }
    private Ctx parseContext(InputConnection ic, boolean banglaMode) {
        Ctx ctx = new Ctx();
        if (ic == null) return ctx;
        CharSequence b = ic.getTextBeforeCursor(100, 0);
        String s = b == null ? "" : b.toString();
        if (banglaMode && composing.length() > 0) {
            ctx.cur = Transliterator.convert(composing.toString());
            if (s.endsWith(ctx.cur)) s = s.substring(0, s.length() - ctx.cur.length());
            List<Tok> toks = tokenizeWithPos(s);
            for (int i = toks.size() - 1; i >= 0; i--) {
                if (!toks.get(i).bn) continue;
                if (!sentenceBoundary(s.substring(toks.get(i).end)))
                    ctx.prev = toks.get(i).text;
                break;
            }
            return ctx;
        }
        if (s.isEmpty()) return ctx;
        List<Tok> toks = tokenizeWithPos(s);
        if (toks.isEmpty()) return ctx;
        char last = s.charAt(s.length() - 1);
        boolean endsWithWord = isBnChar(last) || Character.isLetter(last)
                || last == '\'' || last == '\u2019';
        Tok lastTok = toks.get(toks.size() - 1);
        if (endsWithWord && lastTok.end == s.length()) {
            if (lastTok.bn == banglaMode) ctx.cur = lastTok.text;
            // previous word of the same script, unless a sentence ended
            for (int i = toks.size() - 2; i >= 0; i--) {
                Tok t = toks.get(i);
                if (t.bn != banglaMode) continue;
                if (!sentenceBoundary(s.substring(t.end, lastTok.start)))
                    ctx.prev = t.text;
                break;
            }
        } else {
            // After space/punctuation: last word predicts the next one,
            // unless it ended a sentence (then it is a fresh start).
            if (lastTok.bn == banglaMode
                    && !sentenceBoundary(s.substring(lastTok.end)))
                ctx.prev = lastTok.text;
        }
        return ctx;
    }

    private Map<String,String> replacements() {
        Map<String,String> m = new LinkedHashMap<>();
        String raw = prefs().getString("replacements", "");
        for (String line : raw.split("\n")) {
            int t = line.indexOf('\t');
            if (t > 0) m.put(line.substring(0, t), line.substring(t + 1));
        }
        return m;
    }

    // On space/punct: text replacement + learn. Returns true if handled (incl. separator).
    private boolean finishWord(InputConnection ic, String sep) {
        Ctx ctx = parseContext(ic, false);
        String word = ctx.cur;
        if (word.isEmpty()) return false;
        String repl = replacements().get(word);
        if (repl != null) {
            ic.deleteSurroundingText(word.length(), 0);
            ic.commitText(repl + sep, 1);
            learnSequence(ctx.prev, repl);
            return true;
        }
        // NO automatic correction (SAMi request): the correct spelling is
        // only SHOWN in the suggestion strip; it changes the text only if
        // he taps it. Space/punctuation never rewrites the typed word.
        // The word as typed (English or Banglish) is learned with its
        // previous word, so it can be completed/predicted next time.
        if (view == null || view.currentLangCode().equals("en")) learnWord(ctx.prev, word);
        return false;
    }

    private static String displayWord(String w, boolean capitalize) {
        if (w == null || w.isEmpty()) return "";
        if (w.equals("i")) return "I";
        if (capitalize && !isBnWord(w))
            return Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return w;
    }
    // Ranked learned completions for a typed prefix: bigram followers of
    // prev first, then by overall frequency.
    private List<String> learnedCompletions(boolean bn, String prefix, String prev) {
        ensureLearnedLoaded();
        Map<String, Integer> words = bn ? bnWords : latinWords;
        Map<String, Integer> next = prev == null ? null
                : (bn ? bnBigrams : latinBigrams).get(normalizeWord(prev));
        List<String> out = new ArrayList<>();
        for (String w : words.keySet())
            if (w.startsWith(prefix) && !w.equals(prefix)) out.add(w);
        out.sort((x, y) -> {
            int bx = next == null ? 0 : next.getOrDefault(x, 0);
            int by = next == null ? 0 : next.getOrDefault(y, 0);
            if (bx != by) return Integer.compare(by, bx);
            return Integer.compare(words.getOrDefault(y, 0), words.getOrDefault(x, 0));
        });
        return out;
    }
    // Likely next words after prev (bigram), filled with frequent learned
    // words, then defaults. Best first.
    private List<String> nextWords(boolean bn, String prev, String[] defaults) {
        ensureLearnedLoaded();
        Map<String, Integer> words = bn ? bnWords : latinWords;
        List<String> out = new ArrayList<>();
        String prevNorm = normalizeWord(prev);
        Map<String, Integer> next = prevNorm == null ? null
                : (bn ? bnBigrams : latinBigrams).get(prevNorm);
        if (next != null) {
            List<String> cands = new ArrayList<>(next.keySet());
            cands.sort((x, y) -> {
                int c = Integer.compare(next.getOrDefault(y, 0), next.getOrDefault(x, 0));
                return c != 0 ? c
                        : Integer.compare(words.getOrDefault(y, 0), words.getOrDefault(x, 0));
            });
            out.addAll(cands);
        }
        List<String> frequent = new ArrayList<>(words.keySet());
        frequent.sort((x, y) -> Integer.compare(
                words.getOrDefault(y, 0), words.getOrDefault(x, 0)));
        for (String w : frequent)
            if (!out.contains(w) && !w.equals(prevNorm)) out.add(w);
        for (String d : defaults) {
            String nd = normalizeWord(d);
            if (nd != null && !out.contains(nd) && !nd.equals(prevNorm)) out.add(nd);
        }
        return out;
    }

    private void updateSuggestions() {
        if (view == null) return;
        String lang = view.currentLangCode();
        if (lang.equals("zh")) {
            if (composing.length() > 0) {
                String[] cand = Languages.pinyinCandidates(composing.toString());
                view.setSuggestions(new String[]{
                        cand.length > 0 ? cand[0] : composing.toString(),
                        cand.length > 1 ? cand[1] : "",
                        cand.length > 2 ? cand[2] : ""});
            } else view.setSuggestions(new String[]{"", "", ""});
            return;
        }
        if (!lang.equals("en") && !lang.equals("bn-avro")) {
            // Downloaded dictionary pack completions (layout-only if none).
            InputConnection ic0 = getCurrentInputConnection();
            CharSequence b = ic0 == null ? null : ic0.getTextBeforeCursor(40, 0);
            String before = b == null ? "" : b.toString();
            int i = before.length();
            while (i > 0) {
                char ch = before.charAt(i - 1);
                int type = Character.getType(ch);
                if (Character.isLetter(ch) || type == Character.NON_SPACING_MARK
                        || type == Character.COMBINING_SPACING_MARK) i--;
                else break;
            }
            String cur = before.substring(i);
            List<String> dict = Languages.dictDownloaded(this, lang)
                    ? Languages.dictWords(this, lang) : Collections.emptyList();
            if (!cur.isEmpty()) {
                String low = cur.toLowerCase(Locale.ROOT);
                List<String> matches = new ArrayList<>();
                for (String w : dict) {
                    if (w.toLowerCase(Locale.ROOT).startsWith(low) && !w.equals(cur)) {
                        matches.add(w);
                        if (matches.size() >= 2) break;
                    }
                }
                view.setSuggestions(new String[]{"\u201c" + cur + "\u201d",
                        matches.size() > 0 ? matches.get(0) : "",
                        matches.size() > 1 ? matches.get(1) : ""});
            } else if (!dict.isEmpty() && canUseLearned()) {
                view.setSuggestions(new String[]{
                        dict.size() > 1 ? dict.get(1) : "",
                        dict.get(0),
                        dict.size() > 2 ? dict.get(2) : ""});
            } else view.setSuggestions(new String[]{"", "", ""});
            return;
        }
        boolean bangla = view.isBangla();
        InputConnection ic = getCurrentInputConnection();
        Ctx ctx = parseContext(ic, bangla);
        boolean predictive = canUseLearned();
        if (!ctx.cur.isEmpty()) {
            // While typing: [typed as-is] [BEST completion/correction] [alt]
            String curNorm = bangla ? ctx.cur : ctx.cur.toLowerCase(Locale.ROOT);
            boolean cap = !bangla && Character.isUpperCase(ctx.cur.charAt(0));
            Map<String, Integer> scored = new LinkedHashMap<>();
            if (predictive) {
                ensureLearnedLoaded();
                Map<String, Integer> words = bangla ? bnWords : latinWords;
                Map<String, Integer> next = ctx.prev == null ? null
                        : (bangla ? bnBigrams : latinBigrams).get(normalizeWord(ctx.prev));
                for (String w : learnedCompletions(bangla, curNorm, ctx.prev)) {
                    int big = next == null ? 0 : next.getOrDefault(w, 0);
                    int score = 60 + big * 40 + Math.min(words.getOrDefault(w, 0), 10) * 5;
                    scored.put(w, Math.max(scored.getOrDefault(w, 0), score));
                }
            }
            if (!bangla && lang.equals("en") && pref("autoCorrect") && curNorm.length() >= 2) {
                // Correct-spelling suggestions (tap only, never automatic).
                // A word the user uses often as-is (Banglish) is intentional:
                // do not push an English correction over it.
                ensureLearnedLoaded();
                boolean intentional = latinWords.getOrDefault(curNorm, 0) >= 2;
                if (!intentional) {
                    String typo = Words.correct(curNorm);
                    if (typo != null) {
                        String t = typo.toLowerCase(Locale.ROOT);
                        if (!t.equals(curNorm))
                            scored.put(t, Math.max(scored.getOrDefault(t, 0), 120));
                    }
                    int s = 50;
                    for (String w : Words.suggestions(curNorm)) {
                        if (!w.equals(curNorm))
                            scored.put(w, Math.max(scored.getOrDefault(w, 0), s));
                        s -= 5;
                    }
                }
            }
            List<String> ranked = new ArrayList<>(scored.keySet());
            ranked.sort((x, y) -> Integer.compare(scored.get(y), scored.get(x)));
            String best = ranked.size() > 0 ? displayWord(ranked.get(0), cap) : "";
            String alt = ranked.size() > 1 ? displayWord(ranked.get(1), cap) : "";
            if (best.isEmpty() && bangla && composing.length() > 0) {
                // No learned completion yet: show the Avro preview instead
                // (display-only; the view never inserts it on tap).
                view.setSuggestions(new String[]{"", composing + " \u2192 " + ctx.cur, ""});
            } else {
                view.setSuggestions(new String[]{"\u201c" + ctx.cur + "\u201d", best, alt});
            }
            return;
        }
        // After space / at start: likely next words, best in the middle.
        if (!predictive) {
            view.setSuggestions(new String[]{"", "", ""});
            return;
        }
        String[] defaults = bangla
                ? new String[]{"\u0986\u09ae\u09bf", "\u09ad\u09be\u09b2\u09cb", "\u09a7\u09a8\u09cd\u09af\u09ac\u09be\u09a6"}
                : new String[]{"I", "the", "thanks"};
        List<String> next = nextWords(bangla, ctx.prev, defaults);
        boolean cap = ctx.prev == null && !bangla;
        String best = next.size() > 0 ? displayWord(next.get(0), cap) : "";
        String alt1 = next.size() > 1 ? displayWord(next.get(1), cap) : "";
        String alt2 = next.size() > 2 ? displayWord(next.get(2), cap) : "";
        view.setSuggestions(new String[]{alt1, best, alt2});
    }

    @Override public void onSuggestion(String word) {
        finalizeDictationPartial();
        if (word == null || word.isEmpty() || word.contains("\u2192")) return;
        if (word.length() > 2 && word.startsWith("\u201c"))
            word = word.substring(1, word.length() - 1); // keep typed spelling
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (view != null && view.currentLangCode().equals("zh")) {
            composing.setLength(0);
            ic.commitText(word, 1);
            updateSuggestions();
            return;
        }
        koCommit();
        boolean bangla = view != null && view.isBangla();
        Ctx ctx = parseContext(ic, bangla);
        String prefix = "";
        if (bangla && composing.length() > 0) {
            // commitText replaces the composing region at the cursor.
            composing.setLength(0);
            if (view != null) view.setComposingPreview("");
        } else if (!ctx.cur.isEmpty()) {
            ic.deleteSurroundingText(ctx.cur.length(), 0);
        } else {
            CharSequence before = ic.getTextBeforeCursor(1, 0);
            if (before != null && before.length() == 1
                    && !Character.isWhitespace(before.charAt(0))) prefix = " ";
        }
        ic.commitText(prefix + word + " ", 1);
        if (bangla || (view != null && view.currentLangCode().equals("en")))
            learnWord(ctx.prev, word);
        updateSuggestions(); autoShift();
    }

    @Override public void onDictation() {
        if (listening) { stopListening(); return; }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Intent i = new Intent(this, MicPermissionActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech recognition not available on this phone", Toast.LENGTH_SHORT).show();
            return;
        }
        commitComposing();
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle p) { if (dictationActive) setListeningUi(true); }
                public void onBeginningOfSpeech() {}
                public void onRmsChanged(float v) {}
                public void onBufferReceived(byte[] b) {}
                // Keep the partial composing text at the cursor and keep the
                // session active until onResults/onError commits or clears it.
                public void onEndOfSpeech() {}
                public void onError(int error) {
                    if (!dictationActive) return; // stale callback after cancel
                    // If words were already shown live, keep them instead of
                    // making the text vanish; only a session with nothing
                    // heard shows the error toast.
                    boolean kept = commitDictationText(lastPartial);
                    endDictationSession();
                    if (!kept) {
                        String msg = error == SpeechRecognizer.ERROR_NO_MATCH ? "Didn't catch that, try again"
                            : error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ? "No speech heard"
                            : error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ? "Mic permission needed"
                            : error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                                ? "Voice typing needs internet on this phone"
                            : "Voice typing error (" + error + ")";
                        Toast.makeText(KeyboardService.this, msg, Toast.LENGTH_SHORT).show();
                    } else { updateSuggestions(); autoShift(); }
                }
                public void onResults(Bundle results) {
                    if (!dictationActive) return; // stale callback after cancel
                    ArrayList<String> list = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String fin = (list != null && !list.isEmpty() && list.get(0) != null) ? list.get(0).trim() : "";
                    // Final replaces the live partial at the cursor; if the
                    // engine returns nothing, keep the last partial shown.
                    boolean kept = commitDictationText(fin.isEmpty() ? lastPartial : fin);
                    endDictationSession();
                    if (kept) { updateSuggestions(); autoShift(); }
                }
                public void onPartialResults(Bundle p) {
                    if (!dictationActive || p == null) return;
                    ArrayList<String> list = p.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list == null || list.isEmpty()) return;
                    String partial = list.get(0) == null ? "" : list.get(0).trim();
                    if (partial.isEmpty() || partial.equals(lastPartial)) return;
                    lastPartial = partial;
                    InputConnection ic = getCurrentInputConnection();
                    if (ic != null) {
                        // Live at the cursor, underlined as composing text,
                        // replaced in place by each new partial.
                        ic.setComposingText(dictationPrefix + partial, 1);
                        dictationComposing = true;
                    }
                }
                public void onEvent(int t, Bundle p) {}
            });
        }
        // Space before the dictated words if the cursor follows a word.
        dictationPrefix = "";
        InputConnection ic0 = getCurrentInputConnection();
        CharSequence before = ic0 == null ? null : ic0.getTextBeforeCursor(1, 0);
        if (before != null && before.length() == 1) {
            char c = before.charAt(0);
            if (!Character.isWhitespace(c) && c != '(' && c != '[' && c != '{'
                    && c != '\u201c' && c != '\u2018') dictationPrefix = " ";
        }
        lastPartial = "";
        dictationComposing = false;
        dictationActive = true;
        ++dictationSession;
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        boolean bn = view != null && view.isBangla();
        String dictLocale = view == null ? "en-US" : view.currentLang().locale;
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, dictLocale);
        // Live partial results: words appear at the cursor while speaking.
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        try {
            recognizer.startListening(intent);
            setListeningUi(true);
            Toast.makeText(this, bn ? "\u09ac\u09b2\u09c1\u09a8\u2026" : "Listening\u2026 tap mic to stop", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            endDictationSession();
            Toast.makeText(this, "Could not start voice typing", Toast.LENGTH_SHORT).show();
        }
    }

    // Commit dictated text over the live composing partial. Returns false
    // (and clears any composing region) when there is nothing to keep.
    private boolean commitDictationText(String text) {
        InputConnection ic = getCurrentInputConnection();
        String t = text == null ? "" : text.trim();
        if (ic == null) return false;
        if (t.isEmpty()) {
            if (dictationComposing) { ic.setComposingText("", 1); ic.finishComposingText(); }
            return false;
        }
        // commitText replaces the composing region at the cursor.
        ic.commitText(dictationPrefix + t + " ", 1);
        return true;
    }

    private void endDictationSession() {
        dictationActive = false;
        dictationComposing = false;
        lastPartial = "";
        dictationPrefix = "";
        if (dictationTimeout != null) dictationHandler.removeCallbacks(dictationTimeout);
        setListeningUi(false);
    }

    // User tapped a key / left the field mid-dictation: keep the words
    // already shown live, cancel the recognizer, ignore late callbacks.
    private void finalizeDictationPartial() {
        if (!dictationActive && !dictationComposing) return;
        cancelDictation(true);
    }
    private void cancelDictation(boolean keepPartial) {
        dictationSession++;
        try { if (recognizer != null) recognizer.cancel(); } catch (Exception e) {}
        if (keepPartial) commitDictationText(lastPartial);
        else if (dictationComposing) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) { ic.setComposingText("", 1); ic.finishComposingText(); }
        }
        endDictationSession();
    }

    private void setListeningUi(boolean l) {
        listening = l;
        if (view != null) view.setListening(l);
    }
    private void stopListening() {
        // Stop capturing; the final result then commits over the live
        // partial. Mic stays red until that arrives (or the safety
        // timeout keeps the last partial if the engine never replies).
        try { if (recognizer != null) recognizer.stopListening(); } catch (Exception e) {}
        final int session = dictationSession;
        if (dictationTimeout != null) dictationHandler.removeCallbacks(dictationTimeout);
        dictationTimeout = () -> {
            if (dictationActive && session == dictationSession) {
                boolean kept = commitDictationText(lastPartial);
                endDictationSession();
                if (kept) { updateSuggestions(); autoShift(); }
            }
        };
        dictationHandler.postDelayed(dictationTimeout, 4000);
    }

    @Override public void onText(String text) {
        finalizeDictationPartial();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        boolean bangla = view != null && view.isBangla();
        String lang = view == null ? "en" : view.currentLangCode();
        if (lang.equals("ko") && koInput(text)) { updateSuggestions(); return; }
        if (!lang.equals("ko")) koCommit();
        if (lang.equals("zh") && text.length() == 1 && Character.isLetter(text.charAt(0))) {
            composingLang = "zh";
            composing.append(Character.toLowerCase(text.charAt(0)));
            ic.setComposingText(composing.toString(), 1);
            if (view != null) view.setComposingPreview(composing.toString());
            updateSuggestions();
            return;
        }
        if (bangla && text.length() == 1 && Character.isLetter(text.charAt(0))) {
            composingLang = "bn-avro";
            composing.append(text);
            String bn = Transliterator.convert(composing.toString());
            ic.setComposingText(bn, 1);
            if (view != null) view.setComposingPreview(composing + " \u2192 " + bn);
            updateSuggestions(); // learned Bangla completions while composing
            return;
        }
        // Space/punctuation finishes the Avro word: learn it (with the
        // previous Bangla word) before committing.
        if (bangla && (text.equals(" ") || text.equals(".") || text.equals(",")
                || text.equals("?") || text.equals("!") || text.equals("\n")))
            learnBanglaComposing();
        commitComposing();
        if (bangla && text.length() == 1 && Character.isDigit(text.charAt(0)))
            text = Transliterator.convert(text);

        // "." Shortcut: double-tap space -> ". "
        if (text.equals(" ") && pref("dotShortcut") && !bangla) {
            long now = System.currentTimeMillis();
            CharSequence b = ic.getTextBeforeCursor(2, 0);
            if (now - lastSpaceTime < 700 && b != null && b.length() == 2
                    && b.charAt(1) == ' ' && Character.isLetterOrDigit(b.charAt(0))) {
                ic.deleteSurroundingText(1, 0);
                ic.commitText(". ", 1);
                lastSpaceTime = 0;
                autoShift(); updateSuggestions();
                return;
            }
            lastSpaceTime = now;
        }

        // Smart Punctuation
        if (pref("smartPunct") && text.length() == 1) {
            CharSequence b = ic.getTextBeforeCursor(2, 0);
            String before = b == null ? "" : b.toString();
            if (text.equals("\"")) text = (before.isEmpty() || before.endsWith(" ") || before.endsWith("\n") || before.endsWith("(")) ? "\u201c" : "\u201d";
            else if (text.equals("'")) text = (before.isEmpty() || before.endsWith(" ") || before.endsWith("\n")) ? "\u2018" : "\u2019";
            else if (text.equals("-") && before.endsWith("-")) {
                ic.deleteSurroundingText(1, 0); ic.commitText("\u2014", 1); updateSuggestions(); return;
            } else if (text.equals(".") && before.endsWith("..")) {
                ic.deleteSurroundingText(2, 0); ic.commitText("\u2026", 1); updateSuggestions(); return;
            }
        }

        boolean sep = text.equals(" ") || text.equals(".") || text.equals(",") || text.equals("?")
                || text.equals("!") || text.equals("\n");
        if (sep && !bangla && finishWord(ic, text)) {
            if (text.equals(" ") || text.equals(".")) autoShift();
            updateSuggestions();
            return;
        }
        ic.commitText(text, 1);
        if (text.equals(" ") || text.equals(".")) autoShift();
        updateSuggestions();
    }

    @Override public void onDelete() {
        finalizeDictationPartial();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        if (koDelete()) { updateSuggestions(); return; }
        if (composing.length() > 0) {
            composing.deleteCharAt(composing.length() - 1);
            if (composing.length() == 0) {
                ic.setComposingText("", 1); ic.finishComposingText();
                if (view != null) view.setComposingPreview("");
            } else if (composingLang.equals("zh")) {
                ic.setComposingText(composing.toString(), 1);
                if (view != null) view.setComposingPreview(composing.toString());
            } else {
                String bn = Transliterator.convert(composing.toString());
                ic.setComposingText(bn, 1);
                if (view != null) view.setComposingPreview(composing + " \u2192 " + bn);
            }
            updateSuggestions();
            return;
        }
        ic.deleteSurroundingText(1, 0);
        updateSuggestions();
    }

    @Override public void onReturn() {
        finalizeDictationPartial();
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        // Return/send finishes the current word: learn it first.
        if (view != null && view.isBangla()) learnBanglaComposing();
        else if (view != null && view.currentLangCode().equals("en")) {
            Ctx ctx = parseContext(ic, false);
            if (!ctx.cur.isEmpty()) learnWord(ctx.prev, ctx.cur);
        }
        koCommit();
        commitComposing();
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei != null ? (ei.imeOptions & EditorInfo.IME_MASK_ACTION) : 0;
        if (action != 0 && action != EditorInfo.IME_ACTION_NONE
                && (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) {
            ic.performEditorAction(action);
        } else {
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
            ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        }
    }

    @Override public void onDestroy() {
        if (clipboard != null) clipboard.removePrimaryClipChangedListener(clipListener);
        if (dictationTimeout != null) dictationHandler.removeCallbacks(dictationTimeout);
        if (recognizer != null) { try { recognizer.cancel(); recognizer.destroy(); } catch (Exception e) {} }
        if (soundPool != null) soundPool.release();
        super.onDestroy();
    }
}
