package com.sami.keyboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import java.util.*;

public class KeyboardView extends View {
    public interface Listener {
        void onText(String text);
        void onDelete();
        void onReturn();
        void onKeyFeedback(int kind);
        void onSuggestion(String word);
        void onDictation();
        void onClipboard();
        void onOpenSettings();
        void onPasteClip(String text);
        void onDeleteClip(String text, boolean pinned);
        void onTogglePin(String text, boolean pinned);
    }

    static final int T_LETTER = 0, T_SPECIAL = 1, T_SPACE = 2, T_RETURN = 3;
    // Click-sound kinds (iOS-style variation per key type).
    static final int FB_LETTER = 0, FB_SPACE = 1, FB_DELETE = 2, FB_RETURN = 3, FB_MODIFIER = 4;
    static class Key {
        String label, output, action; float weight; int type;
        String altLabel, altOutput; // shift-layer label/output
        RectF rect = new RectF();
        Key(String label, String output, float w, int type) { this.label=label; this.output=output; this.weight=w; this.type=type; }
        Key(String label, String output, String action, float w, int type) { this(label,output,w,type); this.action=action; }
    }

    private final Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final android.text.TextPaint textPaint = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface inter;
    private boolean dark; // system night mode
    private int appearance = 2; // 0=Light 1=Dark 2=System (default)
    private Themes.Theme theme = Themes.get(0);
    private int themeIndex = 0;
    private boolean bangla = false; // true only in Bangla Avro mode
    private String langCode = "en";
    private java.util.List<String> enabledLangs = new ArrayList<>(Arrays.asList("en", "bn-avro"));
    private int layer = 0; //0 letters 1 numbers 2 symbols 3 emoji
    private int shift = 0; //0 off 1 once 2 caps
    private long lastShiftTap = 0;
    private List<List<Key>> rows = new ArrayList<>();
    // ALL layers pre-built once and pre-laid-out; switching only swaps the
    // reference + a short label fade. No rebuild, no layout, no snapshot
    // ghost, no alpha-to-zero on switch = no blink (v1.14 fix).
    @SuppressWarnings("unchecked")
    private final List<List<Key>>[] layerRows = new List[4];
    private int emojiCat = 0;
    private float emojiScroll = 0, emojiDownY = 0, emojiScrollStart = 0;
    private boolean emojiMoved = false;
    private Key pressed = null;
    private long pressTime = 0;
    private Key releasedKey = null;
    private long releaseTime = 0;
    private long openAnimStart = 0;   // keyboard slide-up on open
    private long themeAnimStart = 0;  // bounce/fade when theme applies
    private boolean tickerOn = false;
    private final Runnable ticker = new Runnable() {
        public void run() {
            invalidate();
            long now = System.currentTimeMillis();
            if (now - pressTime < 260 || now - releaseTime < 300 || now - layerAnimStart < 160
                    || now - openAnimStart < 500 || now - themeAnimStart < 500)
                handler.postDelayed(this, 16);
            else tickerOn = false;
        }
    };
    private void kickTicker() { if (!tickerOn) { tickerOn = true; handler.post(ticker); } }
    private static float easeOutCubic(float t) { t = Math.max(0f, Math.min(1f, t)); return 1f - (1f-t)*(1f-t)*(1f-t); }
    private static float easeInOutCubic(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t < 0.5f ? 4f*t*t*t : 1f - (float)Math.pow(-2f*t + 2f, 3) / 2f;
    }
    private static float easeOutBack(float t) {
        t = Math.max(0f, Math.min(1f, t)); float c = 1.9f, u = t - 1f;
        return 1f + (c + 1f) * u * u * u + c * u * u;
    }
    private boolean windowShown = false;
    public boolean isWindowShown() { return windowShown; }
    public void onWindowHidden() {
        windowShown = false;
        // Leaving the app / dismissing the keyboard: silently return to the
        // main ABC letter interface while hidden, so the next open (in any
        // app/field) never resumes emoji/123/symbols/clipboard. Language
        // (English/Bangla) is a user choice and is preserved.
        resetToLetters();
    }
    /** Back to ABC letters, clipboard panel closed, no layer-fade replay.
        Called while hidden or on a genuinely new editor session only --
        never on a same-field restart after sending, so no flicker. */
    public void resetToLetters() {
        layer = 0;
        if (layerRows[0] != null) rows = layerRows[0];
        clipboardOpen = false;
        clipScroll = 0;
        emojiScroll = 0;
        pressed = null;
        downKey = null;
        deleting = false;
        handler.removeCallbacks(deleteRepeat);
        layerAnim = 1f;
        layerAnimStart = 0;
        invalidate();
    }
    public void playOpenAnimation() {
        // Only animate a genuinely fresh open. Editor restarts after sending a
        // message (Messenger etc.) must not replay the slide-up: that was the
        // on/off flicker. windowShown stays true across detach/attach cycles
        // during a restart and is only cleared by onWindowHidden().
        if (windowShown) return;
        windowShown = true;
        openAnimStart = System.currentTimeMillis(); kickTicker(); invalidate();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); playOpenAnimation(); }
    private float layerAnim = 1f; // 0..1 crossfade/slide
    private long layerAnimStart = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean deleting = false;
    private String composingPreview = "";
    public void setComposingPreview(String p){
        String v = p==null?"":p;
        if (v.equals(composingPreview)) return;
        composingPreview = v; invalidate(0, 0, getWidth(), (int) dp(38));
    }
    private float downX, downY; private Key downKey = null; private boolean spaceSwiped = false;
    // settings
    private boolean charPreview = true, capsLock = true, slideType = false, dictationBtn = true;
    private boolean glassUI = true; // 3D Glass Animation UI toggle
    private int glassTransparency = 40;
    private boolean langEn = true, langBn = true, predictive = true;
    private int oneHanded = 0; //0 off 1 left 2 right
    private int keyHeightPct = 100;
    private String[] suggestions = null;
    private final StringBuilder slideWord = new StringBuilder();
    private Key lastSlideKey = null;
    public void setSuggestions(String[] s) {
        if (java.util.Arrays.equals(suggestions, s)) return;
        suggestions = s; invalidate(0, 0, getWidth(), (int) dp(38));
    }
    private boolean clipboardOpen = false;
    private List<String> clips = new ArrayList<>();       // recent (unpinned)
    private List<String> pinnedClips = new ArrayList<>(); // pinned, shown on top
    static class ClipHit { String text; boolean pinned; ClipHit(String t, boolean p) { text=t; pinned=p; } }
    // Display layout: [Pinned header + pinned rows] then [Recent header + rows].
    private float clipContentHeight() {
        float h = 0;
        if (!pinnedClips.isEmpty()) h += dp(26) + pinnedClips.size() * dp(38);
        if (!clips.isEmpty()) h += (pinnedClips.isEmpty() ? 0 : dp(26)) + clips.size() * dp(38);
        return h;
    }
    private ClipHit clipHitAt(float y) {
        float cy = dp(44) - clipScroll;
        if (!pinnedClips.isEmpty()) {
            cy += dp(26);
            for (String t : pinnedClips) { if (y >= cy && y < cy + dp(38)) return new ClipHit(t, true); cy += dp(38); }
        }
        if (!clips.isEmpty()) {
            if (!pinnedClips.isEmpty()) cy += dp(26);
            for (String t : clips) { if (y >= cy && y < cy + dp(38)) return new ClipHit(t, false); cy += dp(38); }
        }
        return null;
    }
    private float clipScroll = 0, clipDownY = 0, clipScrollStart = 0; private boolean clipMoved = false;
    // True only when the current touch gesture STARTED with the panel already
    // open. The tap that opens the panel (DOWN on toolbar icon) must not be
    // reinterpreted on UP as a tap on the panel header/back area, which was
    // closing the panel instantly (comes then disappears).
    private boolean clipGestureStartedOpen = false;
    private boolean listening = false;
    public void setClips(List<String> c, List<String> pinned) {
        clips = c == null ? new ArrayList<>() : new ArrayList<>(c);
        pinnedClips = pinned == null ? new ArrayList<>() : new ArrayList<>(pinned);
        if (!clipboardOpen) clipScroll = 0; // keep scroll while panel is open
        float maxScroll = Math.max(0, clipContentHeight() - (getHeight() - dp(48)));
        clipScroll = Math.max(0, Math.min(maxScroll, clipScroll));
        invalidate();
    }
    public void showClipboard(boolean show) { clipboardOpen = show; invalidate(); }
    public boolean isClipboardOpen() { return clipboardOpen; }
    public void setListening(boolean l) { listening = l; invalidate(); }

    private final Runnable deleteRepeat = new Runnable() {
        public void run() { if (deleting) { listener.onKeyFeedback(FB_DELETE); listener.onDelete(); handler.postDelayed(this, 55); } }
    };

    public KeyboardView(Context c, Listener l) {
        super(c); listener = l;
        Typeface tf = null;
        try { tf = Typeface.createFromAsset(c.getAssets(), "Inter-Variable.ttf"); } catch (Exception e) {}
        inter = tf != null ? tf : Typeface.SANS_SERIF;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        loadTheme();
        android.content.SharedPreferences pr0 = c.getSharedPreferences("kb", Context.MODE_PRIVATE);
        appearance = pr0.getInt("appearance", 2);
        glassUI = pr0.getBoolean("glassUI", true);
        glassTransparency = pr0.getInt("glassTransparency", 40);
        enabledLangs = Languages.enabled(pr0);
        langCode = Languages.current(pr0);
        bangla = langCode.equals("bn-avro");
        buildAllLayers();
    }

    private void loadTheme() {
        themeIndex = getContext().getSharedPreferences("kb", Context.MODE_PRIVATE).getInt("theme", 0);
        theme = Themes.get(themeIndex);
    }
    // Reload prefs/theme. Returns bitmask: 1=structural (needs rebuild), 2=theme changed.
    private int loadSettings() {
        int oldTheme = themeIndex; boolean oldDark = dark, oldGlass = glassUI; int oldAppearance = appearance;
        int oldTransp = glassTransparency, oldOne = oneHanded, oldKeyH = keyHeightPct;
        boolean oldDict = dictationBtn, oldBangla = bangla;
        String oldLang = langCode;
        dark = (getContext().getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        loadTheme();
        android.content.SharedPreferences pr = getContext().getSharedPreferences("kb", Context.MODE_PRIVATE);
        appearance = pr.getInt("appearance", 2);
        charPreview = pr.getBoolean("charPreview", true);
        glassUI = pr.getBoolean("glassUI", true);
        glassTransparency = pr.getInt("glassTransparency", 40);
        capsLock = pr.getBoolean("capsLock", true);
        slideType = pr.getBoolean("slideType", false);
        dictationBtn = pr.getBoolean("dictation", true);
        predictive = pr.getBoolean("predictive", true);
        enabledLangs = Languages.enabled(pr);
        langCode = Languages.current(pr);
        langEn = enabledLangs.contains("en");
        langBn = enabledLangs.contains("bn-avro");
        oneHanded = pr.getInt("oneHanded", 0);
        keyHeightPct = pr.getInt("keyHeight", 100);
        bangla = langCode.equals("bn-avro");
        if (!capsLock && shift == 2) shift = 1;
        int flags = 0;
        if (themeIndex != oldTheme || appearance != oldAppearance) flags |= 3;
        if (dark != oldDark || glassUI != oldGlass || glassTransparency != oldTransp
                || oneHanded != oldOne || dictationBtn != oldDict || bangla != oldBangla
                || !langCode.equals(oldLang)) flags |= 1;
        if (keyHeightPct != oldKeyH) { flags |= 1; requestLayout(); }
        return flags;
    }
    /** Fresh open (keyboard was hidden): apply settings, animate only if theme actually changed. */
    public void refreshTheme() {
        int flags = loadSettings();
        if ((flags & 2) != 0) { themeAnimStart = System.currentTimeMillis(); kickTicker(); }
        if ((flags & 1) != 0) buildAllLayers(); else invalidate();
    }
    /** Editor restart while already visible (e.g. after sending): no animation,
        no rebuild unless a structural setting really changed. Layer/shift/language preserved. */
    public void refreshInPlace() {
        int flags = loadSettings();
        if ((flags & 1) != 0) buildAllLayers(); else invalidate();
    }
    private boolean effDark() { // Appearance: Light / Dark / System-wise
        return appearance == 1 || (appearance == 2 && dark);
    }
    @Override protected void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        boolean nd = (newConfig.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (nd != dark) { dark = nd; invalidate(); } // System mode follows live
    }
    private boolean themeDark() { // effective dark: iOS Auto follows Appearance
        if (themeIndex == 0) return effDark();
        int c = theme.bgTop;
        double lum = (0.299*Color.red(c) + 0.587*Color.green(c) + 0.114*Color.blue(c)) / 255.0;
        return lum < 0.45;
    }
    private int effBgTop() { return themeIndex==0 ? (effDark()?0xFF1C1C1E:0xFFD1D3D9) : theme.bgTop; }
    private int effBgBottom() { return themeIndex==0 ? (effDark()?0xFF2C2C2E:0xFFD8DAE0) : theme.bgBottom; }
    private int effKey() { return themeIndex==0 ? (effDark()?0xFF3A3A3C:0xFFFFFFFF) : theme.key; }
    private int effSpecial() { return themeIndex==0 ? (effDark()?0xFF1C1C1E:0xFFACB3BD) : theme.special; }
    private int effText() { return themeIndex==0 ? (effDark()?0xFFFFFFFF:0xFF000000) : theme.text; }
    private int effAccent() { return themeIndex==0 ? (effDark()?0xFF636366:0xFFACB3BD) : theme.accent; }
    private int adjust(int c, float f) {
        return Color.argb(Color.alpha(c),
            Math.min(255,(int)(Color.red(c)*f)), Math.min(255,(int)(Color.green(c)*f)),
            Math.min(255,(int)(Color.blue(c)*f)));
    }
    private int onColor(int c) {
        double lum = (0.299*Color.red(c) + 0.587*Color.green(c) + 0.114*Color.blue(c)) / 255.0;
        return lum > 0.6 ? 0xFF000000 : 0xFFFFFFFF;
    }
    public void setShiftOnce() { if (shift == 0) { shift = 1; applyShiftInPlace(); } }
    // Mutate existing key labels instead of rebuilding all rows, so auto-cap
    // after sending a message does not flash/re-layout the whole keyboard.
    private void applyShiftInPlace() {
        // Only letter layer has shift variants; mutate in place, no rebuild.
        if (layerRows[0] != null) for (List<Key> row : layerRows[0]) for (Key key : row) {
            if ("shift".equals(key.action)) key.label = shift == 2 ? "\u21EA" : "\u21E7";
            else if (key.type == T_LETTER && key.altLabel != null) {
                key.label = shift > 0 ? key.altLabel : key.altOutput;
                key.output = key.label;
            }
        }
        invalidate();
    }
    public boolean isBangla() { return bangla; }
    public String currentLangCode() { return langCode; }
    public Languages.Lang currentLang() { return Languages.byCode(langCode); }
    public boolean isLatinLang() { return currentLang().latin; }

    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    private Key k(String s) { return new Key(s, s, 1f, T_LETTER); }
    private List<Key> rowOf(String chars) {
        List<Key> r = new ArrayList<>();
        for (int i = 0; i < chars.length(); i++) r.add(k(String.valueOf(chars.charAt(i))));
        return r;
    }
    private List<Key> rowOfArr(String[] a) {
        List<Key> r = new ArrayList<>(); for (String s : a) r.add(k(s)); return r;
    }
    private Key sp(String label, String action, float w) { return new Key(label, null, action, w, T_SPECIAL); }

    // Bottom row: 123 / emoji / space / . / return (small full-stop key
    // between space and return, SAMi request). Globe + mic live in the
    // top toolbar with clipboard/settings, mic right corner.
    private List<Key> bottomRow() { return bottomRowFor(layer); }
    private List<Key> bottomRowFor(int forLayer) {
        List<Key> r = new ArrayList<>();
        r.add(sp(forLayer == 0 ? "123" : "ABC", "layer", 1.5f));
        r.add(sp(forLayer == 3 ? "ABC" : "\u263A", "emoji", 1.2f));
        r.add(new Key(currentLang().spaceLabel(), " ", "space", 3.9f, T_SPACE));
        r.add(new Key(".", ".", 0.7f, T_LETTER));
        r.add(new Key("return", null, "return", 2.2f, T_RETURN));
        return r;
    }
    private void toggleLanguage() { cycleLanguage(1); }
    /** Globe = next enabled language; space swipe right = next, left = previous.
        With only English+Bangla enabled this matches the old Redmi behaviour. */
    public void cycleLanguage(int dir) {
        android.content.SharedPreferences pr =
                getContext().getSharedPreferences("kb", Context.MODE_PRIVATE);
        enabledLangs = Languages.enabled(pr);
        if (enabledLangs.size() < 2) return;
        int idx = enabledLangs.indexOf(langCode);
        if (idx < 0) idx = 0;
        idx = (idx + dir + enabledLangs.size()) % enabledLangs.size();
        langCode = enabledLangs.get(idx);
        Languages.setCurrent(pr, langCode);
        bangla = langCode.equals("bn-avro");
        shift = 0; composingPreview = "";
        buildAllLayers(); // new script layout; layer fade still applies
        layer = 0; rows = layerRows[0];
        switchLayer(0);
        invalidate();
    }
    private void updateSpaceLabels() {
        for (List<List<Key>> lr : layerRows) if (lr != null)
            for (List<Key> row : lr) for (Key key : row)
                if ("space".equals(key.action))
                    key.label = currentLang().spaceLabel();
    }

    // Build ONE layer's rows. Called only at startup / structural settings
    // change (theme, glass, one-handed, key height) -- NEVER on layer switch.
    private List<List<Key>> buildLayer(int forLayer) {
        List<List<Key>> out = new ArrayList<>();
        if (forLayer == 3) {
            // Emoji panel is custom-drawn (classified, scrollable); rows only
            // hold its bottom ABC/space/delete row for layout purposes.
            List<Key> b = new ArrayList<>();
            b.add(sp("ABC", "emoji", 1.5f));
            b.add(new Key(currentLang().spaceLabel(), " ", "space", 5.8f, T_SPACE));
            b.add(sp("⌫", "delete", 2.2f));
            out.add(b);
        } else if (forLayer == 1) {
            out.add(rowOf("1234567890"));
            out.add(rowOf("-/:;()$&@\""));
            List<Key> r3 = new ArrayList<>();
            r3.add(sp("#+=", "symbols", 1.35f));
            for (String x : new String[]{".", ",", "'", "!", "?"}) r3.add(k(x)); // ? beside delete, ' where ? was
            r3.add(sp("⌫", "delete", 1.35f));
            out.add(r3);
            out.add(bottomRowFor(1));
        } else if (forLayer == 2) {
            out.add(rowOf("[]{}#%^*+="));
            out.add(rowOfArr(new String[]{"_","\\","|","~","<",">","€","£","¥","•"}));
            List<Key> r3 = new ArrayList<>();
            r3.add(sp("123", "numbers", 1.35f));
            for (String x : new String[]{".", ",", "'", "!", "?"}) r3.add(k(x)); // ? beside delete, ' where ? was
            r3.add(sp("⌫", "delete", 1.35f));
            out.add(r3);
            out.add(bottomRowFor(2));
        } else {
            // Letter layer from the selected language's real layout.
            Languages.Lang lang = currentLang();
            String[] rowStrs = lang.rows.split("\\|");
            String[] shiftStrs = lang.shiftRows == null ? null : lang.shiftRows.split("\\|");
            for (int ri = 0; ri < rowStrs.length; ri++) {
                String[] toks = rowStrs[ri].trim().split("\\s+");
                String[] altToks = (shiftStrs != null && ri < shiftStrs.length)
                        ? shiftStrs[ri].trim().split("\\s+") : null;
                List<Key> row = new ArrayList<>();
                boolean last = ri == rowStrs.length - 1;
                if (last) row.add(sp(shift == 2 ? "⇪" : "⇧", "shift", 1.35f));
                // RTL scripts: rows are stored in logical (typing) order;
                // display them right-to-left like a native keyboard.
                for (int ti = 0; ti < toks.length; ti++) {
                    int src = lang.rtl ? toks.length - 1 - ti : ti;
                    String tok = toks[src];
                    Key key = k(tok);
                    String alt = null;
                    if (altToks != null && src < altToks.length) alt = altToks[src];
                    else if (tok.length() == 1 && Character.isLetter(tok.charAt(0))
                            && Character.isLowerCase(tok.charAt(0)))
                        alt = tok.toUpperCase(java.util.Locale.ROOT);
                    if (alt != null && !alt.equals(tok)) {
                        key.altLabel = alt;      // shown while shift is on
                        key.altOutput = tok;     // base label/output
                        if (shift > 0) { key.label = alt; key.output = alt; }
                    }
                    row.add(key);
                }
                if (last) row.add(sp("⌫", "delete", 1.35f));
                out.add(row);
            }
            out.add(bottomRowFor(0));
        }
        return out;
    }

    private void buildAllLayers() {
        for (int i = 0; i < 4; i++) layerRows[i] = buildLayer(i);
        rows = layerRows[layer];
        if (getWidth() > 0 && getHeight() > 0) layoutAllLayers();
        invalidate();
    }
    private void layoutAllLayers() {
        for (int i = 0; i < 3; i++) layoutKeys(layerRows[i]); // emoji custom
    }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (w > 0 && h > 0 && layerRows[0] != null) layoutAllLayers();
    }

    private void switchLayer(int newLayer) {
        if (newLayer == layer && rows == layerRows[newLayer]) { invalidate(); return; }
        // Pre-built layer swap only: no rebuild(), no requestLayout(), no
        // snapshot/ghost of the old layer, no translate/scale, fixed height.
        // onDraw fades the new layer in from 82% alpha over 90ms, so key
        // backgrounds never flash to transparent -- that flash was the blink.
        layer = newLayer;
        rows = layerRows[newLayer];
        pressed = null;
        layerAnimStart = System.currentTimeMillis();
        kickTicker(); invalidate();
    }

    // ---------- Emoji: full classified set, system emoji font ----------
    private static final String[] EMOJI_CAT_NAMES =
        {"Smileys", "People", "Animals", "Food", "Activity", "Travel", "Objects", "Symbols", "Flags"};
    private static final String[] EMOJI_CAT_ICONS =
        {"😀", "🧑", "🐶", "🍔", "⚽", "✈️", "💡", "❤️", "🏳️"};
    private static List<List<String>> emojiCats = null;
    private static void addRange(List<String> l, int a, int b) {
        for (int cp = a; cp <= b; cp++) l.add(new String(Character.toChars(cp)));
    }
    private static void addCps(List<String> l, int... cps) {
        for (int cp : cps) l.add(new String(Character.toChars(cp)));
    }
    private static List<List<String>> emojiData() {
        if (emojiCats != null) return emojiCats;
        emojiCats = new ArrayList<>();
        List<String> sm = new ArrayList<>();
        addRange(sm, 0x1F600, 0x1F64F); addRange(sm, 0x1F910, 0x1F92F);
        addCps(sm, 0x1F970,0x1F973,0x1F974,0x1F975,0x1F976,0x1F978,0x1F97A,0x1F9D0,0x1F634,0x1F636,0x1F644,0x1F925,0x1F928,0x1F92E,0x1F92F,0x1F92D,0x1F92B,0x1F92A);
        addRange(sm, 0x1F493, 0x1F49F); addCps(sm, 0x2764,0x1F9E1,0x1F49B,0x1F49A,0x1F499,0x1F49C,0x1F90D,0x1F5A4,0x1F494,0x2763,0x1F495,0x1F49E,0x1F525,0x2728,0x1F4AF,0x1F4A2,0x1F4A5,0x1F4AB,0x1F4A6,0x1F4A8,0x1F573,0x1F4A3,0x1F4AC,0x1F441,0x1F5E8,0x1F5EF,0x1F4AD,0x1F4A4);
        emojiCats.add(sm);
        List<String> pe = new ArrayList<>();
        addRange(pe, 0x1F44B, 0x1F450); addCps(pe, 0x1F918,0x1F919,0x1F91A,0x1F91B,0x1F91C,0x1F91D,0x1F91E,0x1F91F,0x1F932,0x1F933,0x1F9D1,0x1F9D2,0x1F9D3,0x1F9D4,0x1F9D5,0x1F9D6,0x1F9D7,0x1F9D8,0x1F9D9,0x1F9DA,0x1F9DB,0x1F9DC,0x1F9DD,0x1F9DE,0x1F9DF);
        addRange(pe, 0x1F466, 0x1F487); addRange(pe, 0x1F9D1, 0x1F9DD);
        addCps(pe, 0x1F64B,0x1F64C,0x1F64D,0x1F64E,0x1F64F,0x1F926,0x1F937,0x1F938,0x1F939,0x1F93A,0x1F93C,0x1F93D,0x1F93E,0x1F3C3,0x1F3C4,0x1F3CA,0x1F6B6,0x1F483,0x1F57A,0x1F46F,0x1F46E,0x1F575,0x1F482,0x1F477,0x1F934,0x1F478,0x1F470,0x1F471,0x1F472,0x1F473,0x1F474,0x1F475,0x1F476,0x1F477,0x1F478,0x1F479,0x1F47A,0x1F47B,0x1F47C,0x1F47D,0x1F47E,0x1F47F,0x1F480,0x1F4AA,0x1F9B5,0x1F9B6,0x1F442,0x1F443,0x1F9E0,0x1F9B7,0x1F9B4,0x1F440,0x1F445,0x1F444);
        emojiCats.add(pe);
        List<String> an = new ArrayList<>();
        addRange(an, 0x1F400, 0x1F43E); addRange(an, 0x1F980, 0x1F997);
        addCps(an, 0x1F9A0,0x1F9A1,0x1F9A2,0x1F9A3,0x1F9A4,0x1F9A5,0x1F9A6,0x1F9A7,0x1F9A8,0x1F9A9,0x1F9AA,0x1F9AE,0x1F9AF,0x1F9B0,0x1F9B1,0x1F9B2,0x1F9B3,0x1F9B8,0x1F9B9,0x1F9BA,0x1F9BB,0x1F9BC,0x1F9BD,0x1F9BE,0x1F9BF,0x1F9C0);
        addRange(an, 0x1F331, 0x1F344); addCps(an, 0x1F30D,0x1F30E,0x1F30F,0x1F310,0x1F311,0x1F312,0x1F313,0x1F314,0x1F315,0x1F319,0x1F31A,0x1F31B,0x1F31C,0x1F31D,0x1F31E,0x1F31F,0x1F320,0x2600,0x2601,0x26C5,0x26C8,0x1F326,0x1F327,0x1F328,0x1F329,0x1F32A,0x1F32B,0x1F32C,0x1F308,0x2602,0x2614,0x26A1,0x2744,0x2603,0x2604,0x1F525,0x1F4A7,0x1F30A);
        emojiCats.add(an);
        List<String> fo = new ArrayList<>();
        addRange(fo, 0x1F32D, 0x1F37F); addRange(fo, 0x1F950, 0x1F96F);
        addCps(fo, 0x2615,0x1F375,0x1F376,0x1F377,0x1F378,0x1F379,0x1F37A,0x1F37B,0x1F37C,0x1F37D,0x1F37E,0x1F37F,0x1F9C0,0x1F9C1,0x1F9C2,0x1F9C3,0x1F9C4,0x1F9C5,0x1F9C6,0x1F9C7,0x1F9C8,0x1F9C9,0x1F9CA,0x1F9CB,0x1F9CC,0x1F9CD,0x1F9CE,0x1F9CF,0x1F9D0,0x1F9D1,0x1F9D2,0x1F9D3,0x1F9D4,0x1F9D5,0x1F9D6,0x1F9D7,0x1F9D8,0x1F9D9,0x1F9DA,0x1F9DB,0x1F9DC,0x1F9DD,0x1F9DE,0x1F9DF);
        // remove non-food tail accidentally in range above (people) -- keep food only
        fo.removeIf(e -> e.codePointAt(0) >= 0x1F9D0);
        emojiCats.add(fo);
        List<String> ac = new ArrayList<>();
        addCps(ac, 0x26BD,0x26BE,0x1F3C0,0x1F3C8,0x1F3C9,0x1F3BE,0x1F3BF,0x1F3C2,0x1F3C3,0x1F3C4,0x1F3C5,0x1F3C6,0x1F3C7,0x1F3C8,0x1F3C9,0x1F3CA,0x1F3CB,0x1F3CC,0x1F3CD,0x1F3CE,0x1F3CF,0x1F3D0,0x1F3D1,0x1F3D2,0x1F3D3,0x1F3D4,0x1F3D5,0x1F3D6,0x1F3D7,0x1F3D8,0x1F3D9,0x1F3DA,0x1F3DB,0x1F3DC,0x1F3DD,0x1F3DE,0x1F3DF,0x1F3E0,0x1F3E1,0x1F3E2,0x1F3E3,0x1F3E4,0x1F3E5,0x1F3E6,0x1F3E7,0x1F3E8,0x1F3E9,0x1F3EA,0x1F3EB,0x1F3EC,0x1F3ED,0x1F3EE,0x1F3EF,0x1F3F0,0x1F3F1,0x1F3F2,0x1F3F3,0x1F3F4,0x1F3F5,0x1F3F6,0x1F3F7,0x1F3F8,0x1F3F9,0x1F3FA,0x1F3FB,0x1F3FC,0x1F3FD,0x1F3FE,0x1F3FF,0x1F941,0x1F942,0x1F943,0x1F944,0x1F945,0x1F946,0x1F947,0x1F948,0x1F949,0x1F94A,0x1F94B,0x1F94C,0x1F94D,0x1F94E,0x1F94F,0x1F9D7,0x1F9D8,0x1F9D9,0x1F9DA,0x1F9DB,0x1F9DC,0x1F9DD,0x1F9DE,0x1F9DF);
        ac.removeIf(e -> e.codePointAt(0) >= 0x1F9D0);
        addCps(ac, 0x1F3A3,0x1F3A4,0x1F3A5,0x1F3A6,0x1F3A7,0x1F3A8,0x1F3A9,0x1F3AA,0x1F3AB,0x1F3AC,0x1F3AD,0x1F3AE,0x1F3AF,0x1F3B0,0x1F3B1,0x1F3B2,0x1F3B3,0x1F3B4,0x1F3B5,0x1F3B6,0x1F3B7,0x1F3B8,0x1F3B9,0x1F3BA,0x1F3BB,0x1F3BC,0x1F3BD);
        emojiCats.add(ac);
        List<String> tr = new ArrayList<>();
        addRange(tr, 0x1F680, 0x1F6FF);
        tr.removeIf(e -> { int cp=e.codePointAt(0); return cp>=0x1F6D3 && cp<=0x1F6D4; });
        addCps(tr, 0x2708,0x1F6EB,0x1F6EC,0x1F6F0,0x1F6F1,0x1F6F2,0x1F6F3,0x1F6F4,0x1F6F5,0x1F6F6,0x1F6F7,0x1F6F8,0x1F6F9,0x1F6FA,0x1F6FB,0x1F6FC,0x1F6FD,0x1F6FE,0x1F6FF,0x26F5,0x1F6A2,0x1F6A4,0x1F6A5,0x1F6A6,0x1F6A7,0x1F6A8,0x1F6A9,0x1F6AA,0x1F6AB,0x1F6AC,0x1F6AD,0x1F6AE,0x1F6AF,0x1F6B0,0x1F6B1,0x1F6B2,0x1F6B3,0x1F6B4,0x1F6B5,0x1F6B6,0x1F6B7,0x1F6B8,0x1F6B9,0x1F6BA,0x1F6BB,0x1F6BC,0x1F6BD,0x1F6BE,0x1F6BF,0x1F6C0,0x1F6C1,0x1F6C2,0x1F6C3,0x1F6C4,0x1F6C5,0x1F6C6,0x1F6C7,0x1F6C8,0x1F6C9,0x1F6CA,0x1F6CB,0x1F6CC,0x1F6CD,0x1F6CE,0x1F6CF,0x1F6D0,0x1F6D1,0x1F6D2);
        emojiCats.add(tr);
        List<String> ob = new ArrayList<>();
        addRange(ob, 0x1F4A0, 0x1F4FF); addRange(ob, 0x1F500, 0x1F53D);
        addCps(ob, 0x260E,0x2702,0x2705,0x2708,0x2709,0x270A,0x270B,0x270C,0x270D,0x270F,0x2712,0x2714,0x2716,0x271D,0x2721,0x2728,0x2733,0x2734,0x2744,0x2747,0x274C,0x274E,0x2753,0x2754,0x2755,0x2757,0x2763,0x2764,0x2795,0x2796,0x2797,0x27A1,0x27B0,0x1F9E6,0x1F9E7,0x1F9E8,0x1F9E9,0x1F9EA,0x1F9EB,0x1F9EC,0x1F9ED,0x1F9EE,0x1F9EF,0x1F9F0,0x1F9F1,0x1F9F2,0x1F9F3,0x1F9F4,0x1F9F5,0x1F9F6,0x1F9F7,0x1F9F8,0x1F9F9,0x1F9FA,0x1F9FB,0x1F9FC,0x1F9FD,0x1F9FE,0x1F9FF);
        emojiCats.add(ob);
        List<String> sy = new ArrayList<>();
        addCps(sy, 0x2764,0x1F9E1,0x1F49B,0x1F49A,0x1F499,0x1F49C,0x1F90D,0x1F5A4,0x1F494,0x2763,0x1F495,0x1F49E,0x1F493,0x1F497,0x1F496,0x1F49D,0x1F49F,0x262E,0x271D,0x262A,0x1F6D0,0x2638,0x2721,0x1F52F,0x1F54E,0x2626,0x2626,0x1F6D0,0x26CE,0x2648,0x2649,0x264A,0x264B,0x264C,0x264D,0x264E,0x264F,0x2650,0x2651,0x2652,0x2653,0x1F194,0x269B,0x2622,0x2623,0x1F4F4,0x1F4F3,0x1F236,0x1F250,0x1F251,0x1F200,0x1F201,0x1F202,0x1F21A,0x1F22F,0x1F232,0x1F233,0x1F234,0x1F235,0x1F236,0x1F237,0x1F238,0x1F239,0x1F23A,0x1F250,0x1F251,0x1F170,0x1F171,0x1F17E,0x1F17F,0x1F18E,0x1F191,0x1F192,0x1F193,0x1F194,0x1F195,0x1F196,0x1F197,0x1F198,0x1F199,0x1F19A,0x1F201,0x1F202,0x1F21A,0x1F22F,0x1F232,0x1F233,0x1F234,0x1F235,0x1F236,0x1F237,0x1F238,0x1F239,0x1F23A,0x1F250,0x1F251,0x203C,0x2049,0x2122,0x2139,0x2194,0x2195,0x2196,0x2197,0x2198,0x2199,0x21A9,0x21AA,0x231A,0x231B,0x2328,0x23CF,0x23E9,0x23EA,0x23EB,0x23EC,0x23ED,0x23EE,0x23F0,0x23F1,0x23F2,0x23F3,0x23F8,0x23F9,0x23FA,0x24C2,0x25AA,0x25AB,0x25B6,0x25C0,0x25FB,0x25FC,0x25FD,0x25FE,0x2600,0x2601,0x2602,0x2603,0x2604,0x260E,0x2610,0x2611,0x2614,0x2615,0x2618,0x261D,0x2620,0x2622,0x2623,0x2626,0x262A,0x262E,0x262F,0x2638,0x2639,0x263A,0x2640,0x2642,0x2648,0x2649,0x264A,0x264B,0x264C,0x264D,0x264E,0x264F,0x2650,0x2651,0x2652,0x2653,0x265F,0x2660,0x2663,0x2665,0x2666,0x2668,0x267B,0x267E,0x267F,0x2692,0x2694,0x2695,0x2696,0x2697,0x2699,0x269B,0x269C,0x26A0,0x26A1,0x26AA,0x26AB,0x26B0,0x26B1,0x26BD,0x26BE,0x26C4,0x26C5,0x26C8,0x26CE,0x26CF,0x26D0,0x26D1,0x26D3,0x26D4,0x26E9,0x26EA,0x26F0,0x26F1,0x26F2,0x26F3,0x26F4,0x26F5,0x26F7,0x26F8,0x26F9,0x26FA,0x26FD,0x2702,0x2705,0x2708,0x2709,0x270A,0x270B,0x270C,0x270D,0x270F,0x2712,0x2714,0x2716,0x271D,0x2721,0x2728,0x2733,0x2734,0x2744,0x2747,0x274C,0x274E,0x2753,0x2754,0x2755,0x2757,0x2763,0x2764,0x2795,0x2796,0x2797,0x27A1,0x27B0,0x27BF,0x2934,0x2935,0x2B05,0x2B06,0x2B07,0x2B1B,0x2B1C,0x2B50,0x2B55,0x3030,0x303D,0x3297,0x3299);
        addRange(sy, 0x1F004, 0x1F004); addCps(sy, 0x1F0CF,0x1F170,0x1F171,0x1F17E,0x1F17F,0x1F18E,0x1F191,0x1F192,0x1F193,0x1F194,0x1F195,0x1F196,0x1F197,0x1F198,0x1F199,0x1F19A);
        emojiCats.add(sy);
        List<String> fl = new ArrayList<>();
        String[] codes = ("BD IN PK US GB DE FR IT ES PT NL BE CH AT SE NO DK FI IE PL CZ SK HU RO BG GR TR RU UA "
          + "SA AE QA KW OM BH EG MA DZ TN NG KE ZA GH ET TZ UG AO MZ ZM ZW SN CI CM "
          + "CN JP KR TW HK SG MY TH VN PH ID MM KH LA NP LK BT MV AF IR IQ SY LB JO IL PS YE "
          + "CA MX BR AR CL CO PE VE EC BO PY UY CU DO JM HT TT BS BZ CR PA GT HN NI SV "
          + "AU NZ FJ PG SB VU WS TO KI FM MH PW NR TV").split(" ");
        for (String c : codes) {
            int a = 0x1F1E6 + (c.charAt(0) - 'A'), b = 0x1F1E6 + (c.charAt(1) - 'A');
            fl.add(new String(Character.toChars(a)) + new String(Character.toChars(b)));
        }
        addCps(fl, 0x1F3F3,0x1F3F4,0x1F3C1,0x1F6A9,0x1F3F3,0x1F308);
        fl.add("🏳️"); fl.add("🏴"); fl.add("🏁"); fl.add("🚩"); fl.add("🏳️‍🌈"); fl.add("🏴‍☠️");
        emojiCats.add(fl);
        // de-duplicate within each category, keep order
        for (int i = 0; i < emojiCats.size(); i++)
            emojiCats.set(i, new ArrayList<>(new LinkedHashSet<>(emojiCats.get(i))));
        return emojiCats;
    }
    private float emojiGridTop() { return dp(40); }
    private float emojiGridBottom() { return getHeight() - dp(84); } // cat bar + bottom row
    private float emojiMaxScroll() {
        int n = emojiData().get(emojiCat).size();
        float content = (float) Math.ceil(n / 8.0) * dp(42);
        return Math.max(0, content - (emojiGridBottom() - emojiGridTop()));
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int h = (int) (dp(260) * keyHeightPct / 100f); // fixed height all layers (ABC/123/#+=/emoji)
        setMeasuredDimension(w, h);
    }

    private void layoutKeys() { layoutKeys(rows); }
    private void layoutKeys(List<List<Key>> rowsList) {
        float pad = dp(3), gapX = dp(6), gapY = dp(11);
        float areaW = getWidth(), areaX = 0;
        if (oneHanded != 0) { areaW = getWidth() * 0.84f; areaX = oneHanded == 2 ? getWidth() * 0.16f : 0; }
        float stripH = dp(38);
        float availH = getHeight() - stripH - dp(6);
        float keyH = (availH - gapY * (rowsList.size() - 1)) / rowsList.size();
        float y = stripH;
        for (List<Key> row : rowsList) {
            float totalW = 0; for (Key key : row) totalW += key.weight;
            float unit = (areaW - pad * 2 - gapX * (row.size() - 1)) / totalW;
            // center narrow rows like iOS (asdf row inset)
            float rowW = unit * totalW + gapX * (row.size() - 1);
            float x = areaX + (areaW - rowW) / 2f;
            if (row.size() == 9) { /* asdf inset handled by centering */ }
            for (Key key : row) {
                float kw = unit * key.weight;
                key.rect.set(x, y, x + kw, y + keyH);
                x += kw + gapX;
            }
            y += keyH + gapY;
        }
    }

    // Clean SF-Symbols-style line icons, original paths drawn in code:
    // thin monochrome stroke, round caps/joins. kind: 0 clipboard, 1 gear,
    // 2 mic, 3 globe, 4 smiley. (cx,cy) center, r = half-size.
    private void drawLineIcon(Canvas cv, int kind, float cx, float cy, float r, int color, int alpha) {
        Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG);
        ip.setStyle(Paint.Style.STROKE);
        ip.setStrokeWidth(dp(1.65f));
        ip.setStrokeCap(Paint.Cap.ROUND);
        ip.setStrokeJoin(Paint.Join.ROUND);
        ip.setColor(color); ip.setAlpha(alpha);
        float u = r / 9f; // unit so paths below read like a 18x18 symbol grid
        if (kind == 0) { // clipboard: board + top clip + lines
            cv.drawRoundRect(cx - 6.2f*u, cy - 7.2f*u, cx + 6.2f*u, cy + 8.2f*u, 2.2f*u, 2.2f*u, ip);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(color); fill.setAlpha(alpha);
            // clip tab (filled pill) overlapping top edge
            cv.drawRoundRect(cx - 2.9f*u, cy - 9f*u, cx + 2.9f*u, cy - 5.2f*u, 1.6f*u, 1.6f*u, fill);
            cv.drawLine(cx - 3.4f*u, cy - 1.2f*u, cx + 3.4f*u, cy - 1.2f*u, ip);
            cv.drawLine(cx - 3.4f*u, cy + 2.4f*u, cx + 3.4f*u, cy + 2.4f*u, ip);
            cv.drawLine(cx - 3.4f*u, cy + 6f*u, cx + 1.2f*u, cy + 6f*u, ip);
        } else if (kind == 1) { // gear: solid cog silhouette (teeth joined to
            // the body, so it reads as a gear, not a sun) with a centre hole
            Path gear = new Path();
            gear.setFillType(Path.FillType.EVEN_ODD);
            int teeth = 8;
            double step = Math.PI * 2 / teeth;
            for (int i = 0; i < teeth; i++) {
                double a = i * step - Math.PI / 2;
                // valley -> tooth base -> tip -> tip -> base, per tooth
                double[][] pts = {
                    {a - step / 2, 6.3}, {a - 0.30, 6.3}, {a - 0.16, 8.6},
                    {a + 0.16, 8.6}, {a + 0.30, 6.3}
                };
                for (double[] p : pts) {
                    float px = cx + (float) Math.cos(p[0]) * (float) p[1] * u;
                    float py = cy + (float) Math.sin(p[0]) * (float) p[1] * u;
                    if (i == 0 && p == pts[0]) gear.moveTo(px, py); else gear.lineTo(px, py);
                }
            }
            gear.close();
            gear.addCircle(cx, cy, 2.7f*u, Path.Direction.CW); // centre hole
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(color); fill.setAlpha(alpha);
            cv.drawPath(gear, fill);
        } else if (kind == 2) { // mic: capsule + cradle arc + stem/base
            cv.drawRoundRect(cx - 2.9f*u, cy - 8.4f*u, cx + 2.9f*u, cy + 2.6f*u, 2.9f*u, 2.9f*u, ip);
            RectF arc = new RectF(cx - 5.8f*u, cy - 4.6f*u, cx + 5.8f*u, cy + 6.6f*u);
            cv.drawArc(arc, 15, 150, false, ip);
            cv.drawLine(cx, cy + 6.4f*u, cx, cy + 8.6f*u, ip);
            cv.drawLine(cx - 3.2f*u, cy + 8.6f*u, cx + 3.2f*u, cy + 8.6f*u, ip);
        } else if (kind == 3) { // globe: circle + meridian + parallels
            cv.drawCircle(cx, cy, 8f*u, ip);
            cv.drawOval(new RectF(cx - 3.6f*u, cy - 8f*u, cx + 3.6f*u, cy + 8f*u), ip);
            cv.drawLine(cx - 7.2f*u, cy - 3.4f*u, cx + 7.2f*u, cy - 3.4f*u, ip);
            cv.drawLine(cx - 7.2f*u, cy + 3.4f*u, cx + 7.2f*u, cy + 3.4f*u, ip);
        } else { // smiley
            cv.drawCircle(cx, cy, 8f*u, ip);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(color); dot.setAlpha(alpha);
            cv.drawCircle(cx - 2.9f*u, cy - 2.2f*u, 1.05f*u, dot);
            cv.drawCircle(cx + 2.9f*u, cy - 2.2f*u, 1.05f*u, dot);
            RectF smile = new RectF(cx - 4.4f*u, cy - 2.6f*u, cx + 4.4f*u, cy + 4.6f*u);
            cv.drawArc(smile, 25, 130, false, ip);
        }
    }

    private void drawKeys(Canvas cv, List<List<Key>> rowsList, int layerForIcon,
                          int alpha, boolean interactive, long nowMs) {
        boolean td = themeDark();
        int keyBg = effKey(), specialBg = effSpecial();
        int specialPressed = adjust(specialBg, td ? 1.35f : 0.88f);
        int textCol = effText(), accent = effAccent();
        for (List<Key> row : rowsList) {
            for (Key key : row) {
                boolean isPressed = interactive && key == pressed;
                // visible press bounce: shrink then spring back; release overshoots
                float kScale = 1f;
                if (isPressed) {
                    float pt = Math.min(1f, (nowMs - pressTime) / 200f);
                    kScale = 1f - 0.11f * (float) Math.sin(pt * Math.PI);
                } else if (interactive && key == releasedKey) {
                    float rt = Math.min(1f, (nowMs - releaseTime) / 240f);
                    kScale = 1f + 0.07f * (float) Math.sin(rt * Math.PI) * (1f - rt);
                }
                RectF origRect = key.rect;
                if (kScale != 1f) {
                    float cxk = origRect.centerX(), cyk = origRect.centerY();
                    float hw = origRect.width() / 2f * kScale, hh = origRect.height() / 2f * kScale;
                    key.rect = new RectF(cxk - hw, cyk - hh, cxk + hw, cyk + hh);
                }
                int fill;
                int labelCol = textCol;
                if (key.type == T_RETURN) { fill = isPressed ? adjust(accent, td?1.25f:0.85f) : accent; labelCol = onColor(accent); }
                else if (key.type == T_SPECIAL)
                    fill = isPressed ? specialPressed : specialBg;
                else fill = isPressed ? adjust(keyBg, td ? 1.4f : 0.9f) : keyBg;
                if ("shift".equals(key.action) && shift > 0) { fill = accent; labelCol = onColor(accent); }
                boolean glass = glassUI;
                float kr = dp(glass ? 9 : 5);
                // shadow (deeper + softer for Liquid Glass depth)
                if (glass) {
                    paint.setColor(0xFF000000); paint.setAlpha((int)(alpha*0.16f));
                    cv.drawRoundRect(key.rect.left, key.rect.top + dp(3.2f), key.rect.right, key.rect.bottom + dp(3.2f), kr, kr, paint);
                    paint.setAlpha((int)(alpha*0.22f));
                    cv.drawRoundRect(key.rect.left, key.rect.top + dp(1.6f), key.rect.right, key.rect.bottom + dp(1.6f), kr, kr, paint);
                } else {
                    paint.setColor(0xFF000000); paint.setAlpha((int)(alpha*0.28f));
                    cv.drawRoundRect(key.rect.left, key.rect.top + dp(1.2f), key.rect.right, key.rect.bottom + dp(1.2f), kr, kr, paint);
                }
                // translucent glass fill (pressed = brighter)
                int fillCol = fill;
                if (glass && Color.alpha(fillCol) > 200 && key.type != T_RETURN
                        && !("shift".equals(key.action) && shift > 0)) {
                    int letterA = Math.max(45, Math.min(235, 235 - glassTransparency * 2));
                    fillCol = Color.argb(key.type == T_SPECIAL ? Math.max(35, letterA - 45) : letterA,
                            Color.red(fill), Color.green(fill), Color.blue(fill));
                }
                if (glass && isPressed && key.type != T_RETURN && !("shift".equals(key.action) && shift > 0))
                    fillCol = Color.argb(Math.min(255, Color.alpha(fill) + 70),
                            Color.red(fill), Color.green(fill), Color.blue(fill));
                paint.setColor(fillCol); paint.setAlpha((int)(alpha * Color.alpha(fillCol) / 255f));
                cv.drawRoundRect(key.rect, kr, kr, paint);
                if (glass) {
                    // specular sheen: bright top fading down
                    int sheenTop = td ? 0x59FFFFFF : 0x8CFFFFFF;
                    paint.setShader(new LinearGradient(0, key.rect.top, 0, key.rect.bottom,
                            sheenTop, 0x00FFFFFF, Shader.TileMode.CLAMP));
                    paint.setAlpha(alpha);
                    cv.drawRoundRect(key.rect, kr, kr, paint);
                    paint.setShader(null);
                    // bright top-edge highlight
                    paint.setColor(0xFFFFFFFF); paint.setAlpha((int)(alpha * (td ? 0.45f : 0.75f)));
                    cv.drawRoundRect(key.rect.left + dp(4), key.rect.top + dp(1),
                            key.rect.right - dp(4), key.rect.top + dp(2.2f), dp(1), dp(1), paint);
                    // glass rim border
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(0.9f));
                    paint.setColor(0xFFFFFFFF); paint.setAlpha((int)(alpha * (td ? 0.35f : 0.55f)));
                    cv.drawRoundRect(key.rect.left + dp(0.5f), key.rect.top + dp(0.5f),
                            key.rect.right - dp(0.5f), key.rect.bottom - dp(0.5f), kr, kr, paint);
                    paint.setStyle(Paint.Style.FILL);
                }
                // label
                textPaint.setColor(labelCol); textPaint.setAlpha(alpha);
                boolean small = key.type == T_SPECIAL || key.type == T_RETURN || key.type == T_SPACE;
                textPaint.setTextSize(dp(small ? 15
                        : (key.label != null && key.label.length() > 1 ? 15
                        : (layerForIcon == 0 && !currentLang().latin ? 19 : 22))));
                if ("space".equals(key.action)) textPaint.setTextSize(dp(14));
                textPaint.setTypeface(inter);
                float ty = key.rect.centerY() - (textPaint.descent() + textPaint.ascent()) / 2f;
                if (kScale != 1f) textPaint.setTextSize(textPaint.getTextSize() * kScale);
                int iconKind = "dictation".equals(key.action) ? 2
                        : "globe".equals(key.action) ? 3
                        : ("emoji".equals(key.action) && layerForIcon != 3) ? 4 : -1;
                if (iconKind >= 0)
                    drawLineIcon(cv, iconKind, key.rect.centerX(), key.rect.centerY(),
                            dp(10.5f) * kScale, labelCol, alpha);
                else
                    cv.drawText(key.label, key.rect.centerX(), ty, textPaint);
                key.rect = origRect;
            }
        }
    }

    // One clipboard row: text, pin toggle (filled blue = pinned), delete X.
    private void drawClipRow(Canvas cv, String clip, boolean pinned, float y0, int textCol, int alpha) {
        float itemH = dp(38);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(effKey()); paint.setAlpha((int)(alpha * (glassUI ? 0.75f : 1f)));
        cv.drawRoundRect(dp(10), y0 + dp(3), getWidth() - dp(10), y0 + itemH - dp(3), dp(9), dp(9), paint);
        if (glassUI) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(0.8f));
            paint.setColor(0xFFFFFFFF); paint.setAlpha((int)(alpha*0.5f));
            cv.drawRoundRect(dp(10), y0 + dp(3), getWidth() - dp(10), y0 + itemH - dp(3), dp(9), dp(9), paint);
            paint.setStyle(Paint.Style.FILL);
        }
        String t = clip.replace("\n", " ");
        textPaint.setTypeface(inter); textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(textCol); textPaint.setAlpha(alpha); textPaint.setTextSize(dp(14));
        float maxW = getWidth() - dp(122);
        while (t.length() > 3 && textPaint.measureText(t) > maxW) t = t.substring(0, t.length() - 4) + "\u2026";
        cv.drawText(t, dp(20), y0 + itemH/2 + dp(5), textPaint);
        // Pushpin icon (original line drawing): head + collar + needle.
        float px = getWidth() - dp(75), py = y0 + itemH/2;
        Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG);
        ip.setColor(pinned ? 0xFF007AFF : textCol);
        ip.setAlpha(pinned ? alpha : (int)(alpha * 0.45f));
        ip.setStrokeWidth(dp(1.6f)); ip.setStrokeCap(Paint.Cap.ROUND);
        if (pinned) { // filled head
            ip.setStyle(Paint.Style.FILL);
            Path head = new Path();
            head.moveTo(px - dp(5), py - dp(8)); head.lineTo(px + dp(5), py - dp(8));
            head.lineTo(px + dp(2.5f), py - dp(1)); head.lineTo(px - dp(2.5f), py - dp(1));
            head.close(); cv.drawPath(head, ip);
        } else {
            ip.setStyle(Paint.Style.STROKE);
            Path head = new Path();
            head.moveTo(px - dp(5), py - dp(8)); head.lineTo(px + dp(5), py - dp(8));
            head.lineTo(px + dp(2.5f), py - dp(1)); head.lineTo(px - dp(2.5f), py - dp(1));
            head.close(); cv.drawPath(head, ip);
        }
        ip.setStyle(Paint.Style.STROKE);
        cv.drawLine(px - dp(6), py + dp(1.5f), px + dp(6), py + dp(1.5f), ip); // collar
        cv.drawLine(px, py + dp(1.5f), px, py + dp(9), ip);                     // needle
        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(dp(16));
        textPaint.setColor(0xFFFF3B30); textPaint.setAlpha(alpha);
        cv.drawText("\u2715", getWidth() - dp(30), y0 + itemH/2 + dp(6), textPaint);
        textPaint.setTextAlign(Paint.Align.LEFT);
    }
    private float drawClipSection(Canvas cv, String title, List<String> list, boolean pinned,
                                  float cy, float topY, int textCol, int alpha, boolean showHeader) {
        if (showHeader) {
            if (cy + dp(26) > topY && cy < getHeight()) {
                textPaint.setTypeface(inter); textPaint.setTextAlign(Paint.Align.LEFT);
                textPaint.setColor(textCol); textPaint.setAlpha((int)(alpha * 0.55f));
                textPaint.setTextSize(dp(11));
                cv.drawText(title.toUpperCase(), dp(16), cy + dp(18), textPaint);
            }
            cy += dp(26);
        }
        for (String clip : list) {
            if (cy + dp(38) > topY && cy < getHeight()) drawClipRow(cv, clip, pinned, cy, textCol, alpha);
            cy += dp(38);
        }
        return cy;
    }

    @Override protected void onDraw(Canvas cv) {
        // No layout in onDraw: all layers pre-laid-out in onSizeChanged.
        long nowMs = System.currentTimeMillis();
        float openT = easeOutCubic((nowMs - openAnimStart) / 420f);
        float themeT = easeOutBack((nowMs - themeAnimStart) / 420f);
        cv.save();
        cv.translate(0, (1f - openT) * dp(70));
        float wholeScale = (0.94f + 0.06f * openT) * (0.96f + 0.04f * themeT);
        cv.scale(wholeScale, wholeScale, getWidth() / 2f, getHeight());
        boolean td = themeDark();
        int keyBg = effKey();
        int specialBg = effSpecial();
        int specialPressed = adjust(specialBg, td ? 1.35f : 0.88f);
        int textCol = effText();
        int accent = effAccent();
        // Premium rounded top corners (bottom square, flush with screen edge).
        float cornerR = dp(18);
        Path clipPath = new Path();
        clipPath.addRoundRect(new RectF(0, 0, getWidth(), getHeight()),
                new float[]{cornerR, cornerR, cornerR, cornerR, 0, 0, 0, 0}, Path.Direction.CW);
        cv.clipPath(clipPath);
        paint.setShader(new LinearGradient(0, 0, 0, getHeight(), effBgTop(), effBgBottom(), Shader.TileMode.CLAMP));
        paint.setAlpha(255);
        cv.drawRect(0, 0, getWidth(), getHeight(), paint);
        paint.setShader(null);
        // Subtle top edge highlight along the rounded rim.
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(0.8f));
        paint.setColor(0xFFFFFFFF); paint.setAlpha(td ? 36 : 90);
        Path rim = new Path();
        rim.moveTo(0, cornerR);
        rim.arcTo(new RectF(0, 0, cornerR * 2, cornerR * 2), 180, 90);
        rim.lineTo(getWidth() - cornerR, 0);
        rim.arcTo(new RectF(getWidth() - cornerR * 2, 0, getWidth(), cornerR * 2), 270, 90);
        cv.drawPath(rim, paint);
        paint.setStyle(Paint.Style.FILL); paint.setAlpha(255);

        float lt = easeInOutCubic((nowMs - layerAnimStart) / 90f);
        layerAnim = lt;
        // Toolbar/suggestions/background stay fully stable during layer
        // crossfade; only the key rows fade prev -> new.
        int alpha = (int) (255 * openT);
        if (nowMs - themeAnimStart < 420) alpha = (int) (alpha * (0.35f + 0.65f * easeOutCubic((nowMs - themeAnimStart) / 420f)));
        cv.save();

        // suggestion strip (iOS predictive bar look)
        textPaint.setTypeface(inter); textPaint.setColor(textCol);
        textPaint.setTextSize(dp(13)); textPaint.setTextAlign(Paint.Align.CENTER);
        // Service always supplies the 3 strip words (learned completions /
        // next-word prediction / spelling / Avro preview). Fallbacks below
        // are only for the settings-app preview, where no service runs.
        String[] sugg;
        if (suggestions != null && suggestions.length == 3) sugg = suggestions;
        else if (bangla) sugg = new String[]{"\u09ad\u09be\u09b2\u09cb", composingPreview.isEmpty() ? "\u0986\u09ae\u09bf" : composingPreview, "\u09a7\u09a8\u09cd\u09af\u09ac\u09be\u09a6"};
        else if (!langCode.equals("en")) sugg = new String[]{"", "", ""};
        else sugg = predictive ? new String[]{"I", "the", "thanks"} : new String[]{"", "", ""};
        if (clipboardOpen) {
            // Clipboard panel replaces keys
            textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setColor(textCol); textPaint.setAlpha(alpha);
            textPaint.setTextSize(dp(16)); textPaint.setTypeface(inter);
            cv.drawText("\u2039  Clipboard", dp(14), dp(30), textPaint);
            textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(dp(12)); textPaint.setAlpha((int)(alpha*0.6f));
            cv.drawText((clips.size() + pinnedClips.size()) + " clips", getWidth() - dp(14), dp(30), textPaint);
            textPaint.setTextAlign(Paint.Align.LEFT);
            if (clips.isEmpty() && pinnedClips.isEmpty()) {
                textPaint.setTextSize(dp(14)); textPaint.setAlpha((int)(alpha*0.6f));
                cv.drawText("Copy something, it will appear here", dp(14), dp(76), textPaint);
            }
            float topY = dp(44);
            cv.save(); cv.clipRect(0, topY, getWidth(), getHeight() - dp(4));
            float cy = topY - clipScroll;
            if (!pinnedClips.isEmpty())
                cy = drawClipSection(cv, "Pinned", pinnedClips, true, cy, topY, textCol, alpha, true);
            if (!clips.isEmpty())
                cy = drawClipSection(cv, "Recent", clips, false, cy, topY, textCol, alpha, !pinnedClips.isEmpty());
            cv.restore();
            cv.restore(); cv.restore();
            return;
        }
        // Toolbar: clipboard + settings + globe left, mic right corner, suggestions middle.
        // iOS style: plain monochrome line icons, NO circle/button background.
        float barL = dp(138), barR = getWidth() - (dictationBtn ? dp(56) : dp(14)), barW = barR - barL;
        textPaint.setTextAlign(Paint.Align.CENTER);
        int iconCol = td ? 0xFFE5E5EA : 0xFF3A3A3C; // iOS dark gray (light on dark themes)
        int[] toolKinds = {0, 1, 3}; // clipboard, gear, globe
        for (int i = 0; i < 3; i++) {
            float cxb = dp(24 + i * 45);
            drawLineIcon(cv, toolKinds[i], cxb, dp(19), dp(11f), iconCol, alpha);
        }
        if (dictationBtn) {
            float cxb = getWidth() - dp(24);
            drawLineIcon(cv, 2, cxb, dp(19), dp(11f), listening ? 0xFFFF3B30 : iconCol, alpha);
        }
        // 3 equal partitions. Each word is fitted INSIDE its own partition
        // (8dp padding each side): font shrinks a little for long words,
        // then ellipsizes, and the cell is clipped as a final guard, so a
        // long quoted word / "keyboard" can never cross a divider.
        float cellW = barW / 3f;
        for (int i = 0; i < 3; i++) {
            float cellL = barL + cellW * i, cellR = cellL + cellW;
            float cx = cellL + cellW / 2f;
            String word = sugg[i] == null ? "" : sugg[i];
            textPaint.setColor(textCol);
            // All English spelling suggestions BOLD (user request).
            textPaint.setTypeface(Typeface.create(inter, Typeface.BOLD));
            textPaint.setFakeBoldText(true);
            textPaint.setAlpha((int)(alpha * (i == 1 ? 1f : 0.85f)));
            float avail = Math.max(dp(10), cellW - dp(16)); // 8dp padding/side
            float size = dp(14);
            textPaint.setTextSize(size);
            float w = textPaint.measureText(word);
            if (w > avail && w > 0) {
                size = Math.max(dp(11), size * avail / w); // shrink, floor 11dp
                textPaint.setTextSize(size);
            }
            CharSequence shown = android.text.TextUtils.ellipsize(
                    word, textPaint, avail, android.text.TextUtils.TruncateAt.END);
            cv.save();
            cv.clipRect(cellL + dp(2), 0, cellR - dp(2), dp(38));
            cv.drawText(shown.toString(), cx, dp(24), textPaint);
            cv.restore();
            textPaint.setFakeBoldText(false);
            textPaint.setTypeface(inter); textPaint.setTextSize(dp(14));
        }
        // Dividers on top, exactly on the partition boundaries.
        for (int i = 1; i < 3; i++) {
            paint.setColor(textCol); paint.setAlpha(alpha / 3);
            float dx = barL + cellW * i;
            cv.drawRect(dx, dp(9), dx + dp(0.7f), dp(29), paint);
        }

        int keyAlpha = (int) (alpha * (0.82f + 0.18f * lt)); // fade only, never to 0
        if (layer == 3) drawEmojiPanel(cv, textCol, keyAlpha);
        else drawKeys(cv, rows, layer, keyAlpha, true, nowMs);
        cv.restore();

        // iOS key popup preview
        if (charPreview && pressed != null && pressed.type == T_LETTER && layer != 3) {
            float t = Math.min(1f, (System.currentTimeMillis() - pressTime) / 240f);
            float scale = 0.45f + 0.55f * easeOutBack(t); // spring overshoot past 1.0
            float pw = pressed.rect.width() * 1.55f * scale;
            float ph = pressed.rect.height() * 1.45f * scale;
            float cx = Math.max(pw / 2 + dp(2), Math.min(getWidth() - pw / 2 - dp(2), pressed.rect.centerX()));
            float top = pressed.rect.top - ph + dp(14) + (1f - easeOutCubic(t)) * dp(16); // rises up
            if (top < dp(2)) top = dp(2);
            if (glassUI) { paint.setColor(themeDark() ? 0xFF2E2E42 : 0xFFFFFFFF); paint.setAlpha(themeDark() ? 225 : 235); }
            else { paint.setColor(effKey() | 0xFF000000); paint.setAlpha(255); }
            // stem
            Path stem = new Path();
            stem.moveTo(pressed.rect.left + dp(2), pressed.rect.top + dp(6));
            stem.lineTo(cx - pw * 0.28f, top + ph - dp(8));
            stem.lineTo(cx + pw * 0.28f, top + ph - dp(8));
            stem.lineTo(pressed.rect.right - dp(2), pressed.rect.top + dp(6));
            stem.close();
            cv.drawPath(stem, paint);
            paint.setShadowLayer(dp(6), 0, dp(2), 0x44000000);
            cv.drawRoundRect(cx - pw / 2, top, cx + pw / 2, top + ph, dp(10), dp(10), paint);
            paint.clearShadowLayer();
            if (glassUI) { // glass sheen + rim on popup
                paint.setShader(new LinearGradient(0, top, 0, top + ph,
                        themeDark() ? 0x40FFFFFF : 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                paint.setAlpha(255);
                cv.drawRoundRect(cx - pw / 2, top, cx + pw / 2, top + ph, dp(10), dp(10), paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(dp(0.9f));
                paint.setColor(0xFFFFFFFF); paint.setAlpha(themeDark() ? 90 : 140);
                cv.drawRoundRect(cx - pw / 2 + dp(0.5f), top + dp(0.5f), cx + pw / 2 - dp(0.5f), top + ph - dp(0.5f), dp(10), dp(10), paint);
                paint.setStyle(Paint.Style.FILL);
            }
            textPaint.setColor(textCol); textPaint.setAlpha(255);
            textPaint.setTextSize(dp(34) * scale); textPaint.setTypeface(inter);
            float ty = top + ph / 2 - (textPaint.descent() + textPaint.ascent()) / 2f;
            cv.drawText(pressed.label, cx, ty, textPaint);
            if (t < 1f) postInvalidateDelayed(16);
        }
        cv.restore();
    }


    private void drawEmojiPanel(Canvas cv, int textCol, int alpha) {
        List<String> list = emojiData().get(emojiCat);
        float top = emojiGridTop(), bottom = emojiGridBottom();
        float cellW = getWidth() / 8f, cellH = dp(42);
        emojiScroll = Math.max(0, Math.min(emojiMaxScroll(), emojiScroll));
        // category name small at top-left of grid
        textPaint.setTypeface(inter); textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setColor(textCol); textPaint.setAlpha((int)(alpha*0.5f)); textPaint.setTextSize(dp(11));
        cv.drawText(EMOJI_CAT_NAMES[emojiCat].toUpperCase(), dp(12), top + dp(2), textPaint);
        cv.save(); cv.clipRect(0, top + dp(6), getWidth(), bottom);
        textPaint.setTypeface(Typeface.DEFAULT); // system emoji font
        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(dp(25));
        textPaint.setAlpha(alpha);
        for (int i = 0; i < list.size(); i++) {
            int col = i % 8, row = i / 8;
            float cx = cellW * (col + 0.5f);
            float cy = top + dp(6) + row * cellH - emojiScroll + cellH / 2f;
            if (cy < top - cellH || cy > bottom + cellH) continue;
            float ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f;
            cv.drawText(list.get(i), cx, ty, textPaint);
        }
        cv.restore();
        // Category bar (Apple-style): icons row, selected pill + label dot
        float catTop = bottom, catH = dp(38);
        paint.setColor(effSpecial()); paint.setAlpha((int)(alpha*0.45f));
        cv.drawRect(0, catTop, getWidth(), catTop + catH, paint);
        float catW = getWidth() / (float) EMOJI_CAT_ICONS.length;
        textPaint.setTypeface(Typeface.DEFAULT); textPaint.setTextSize(dp(19));
        for (int i = 0; i < EMOJI_CAT_ICONS.length; i++) {
            float cx = catW * (i + 0.5f), cy = catTop + catH / 2f;
            if (i == emojiCat) {
                paint.setColor(effKey()); paint.setAlpha(alpha);
                cv.drawRoundRect(cx - catW/2 + dp(3), catTop + dp(4), cx + catW/2 - dp(3), catTop + catH - dp(4), dp(10), dp(10), paint);
            }
            textPaint.setAlpha(i == emojiCat ? alpha : (int)(alpha*0.55f));
            float ty = cy - (textPaint.descent() + textPaint.ascent()) / 2f;
            cv.drawText(EMOJI_CAT_ICONS[i], cx, ty, textPaint);
        }
        // Bottom row ABC / space / delete
        float by = catTop + catH + dp(4), bh = getHeight() - by - dp(5);
        float[] ws = {1.5f, 5.8f, 2.2f};
        String[] labels = {"ABC", currentLang().spaceLabel(), "⌫"};
        float total = 9.5f, x = dp(3);
        textPaint.setTypeface(inter); textPaint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < 3; i++) {
            float w = (getWidth() - dp(6) - dp(12)) * ws[i] / total;
            paint.setColor(i == 1 ? effKey() : effSpecial()); paint.setAlpha(alpha);
            cv.drawRoundRect(x, by, x + w, by + bh, dp(6), dp(6), paint);
            textPaint.setColor(textCol); textPaint.setAlpha(alpha);
            textPaint.setTextSize(dp(i == 1 ? 14 : 15));
            float ty = by + bh/2 - (textPaint.descent() + textPaint.ascent()) / 2f;
            cv.drawText(labels[i], x + w/2, ty, textPaint);
            x += w + dp(6);
        }
        textPaint.setTextAlign(Paint.Align.LEFT);
    }

    private int feedbackKind(Key key) {
        if (key == null || key.action == null) return FB_LETTER;
        switch (key.action) {
            case "space": return FB_SPACE;
            case "delete": return FB_DELETE;
            case "return": return FB_RETURN;
            default: return FB_MODIFIER; // shift / 123 / #+= / emoji / globe
        }
    }

    private Key keyAt(float x, float y) {
        for (List<Key> row : rows)
            for (Key key : row)
                if (x >= key.rect.left - dp(3) && x <= key.rect.right + dp(3)
                        && y >= key.rect.top - dp(5) && y <= key.rect.bottom + dp(5)) return key;
        return null;
    }

    private void handleKey(Key key) {
        listener.onKeyFeedback(feedbackKind(key));
        if (key.action == null) {
            listener.onText(key.output);
            if (shift == 1 && layer == 0) { shift = 0; applyShiftInPlace(); }
            return;
        }
        switch (key.action) {
            case "shift": {
                long now = System.currentTimeMillis();
                if (capsLock && now - lastShiftTap < 350) shift = 2;
                else shift = shift == 0 ? 1 : 0;
                lastShiftTap = now; applyShiftInPlace(); break;
            }
            case "delete": listener.onDelete(); break;
            case "return": listener.onReturn(); break;
            case "space": listener.onText(" "); break;
            case "globe": toggleLanguage(); break;
            case "dictation": listener.onDictation(); break;
            case "layer": switchLayer(layer == 0 ? 1 : 0); break;
            case "symbols": switchLayer(2); break;
            case "numbers": switchLayer(1); break;
            case "emoji": switchLayer(layer == 3 ? 0 : 3); break;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = x; downY = y; spaceSwiped = false;
                clipGestureStartedOpen = clipboardOpen;
                if (clipboardOpen) {
                    clipDownY = y; clipScrollStart = clipScroll; clipMoved = false;
                    return true;
                }
                if (y < dp(40)) {
                    // Bigger touch targets (48dp wide each) for toolbar icons.
                    if (x < dp(48)) { listener.onKeyFeedback(FB_MODIFIER); listener.onClipboard(); return true; }
                    if (x < dp(92)) { listener.onKeyFeedback(FB_MODIFIER); listener.onOpenSettings(); return true; }
                    if (x < dp(136)) { listener.onKeyFeedback(FB_MODIFIER); toggleLanguage(); return true; }
                    if (dictationBtn && x > getWidth() - dp(50)) { listener.onKeyFeedback(FB_MODIFIER); listener.onDictation(); return true; }
                    // Service decides strip content (Predictive/Spelling
                    // toggles, English/Banglish/Bangla); view just makes
                    // shown words tappable in both languages. The Avro
                    // composing preview ("ami -> ...") is display-only.
                    if (suggestions != null) {
                        float barL = dp(138), barR = getWidth() - (dictationBtn ? dp(56) : dp(14));
                        float barW = barR - barL;
                        int idx = (x < barL || x >= barR) ? -1
                                : Math.min(2, Math.max(0, (int) ((x - barL) / (barW / 3f))));
                        if (idx >= 0 && idx < suggestions.length && suggestions[idx] != null
                                && !suggestions[idx].isEmpty() && !suggestions[idx].contains("\u2192")) {
                            listener.onKeyFeedback(FB_LETTER); listener.onSuggestion(suggestions[idx]); return true;
                        }
                    }
                    return true;
                }
                if (layer == 3) {
                    emojiDownY = y; emojiScrollStart = emojiScroll; emojiMoved = false;
                    return true;
                }
                downKey = keyAt(x, y); pressed = downKey; pressTime = System.currentTimeMillis(); kickTicker();
                if (downKey != null) {
                    if ("delete".equals(downKey.action)) {
                        handleKey(downKey); deleting = true;
                        handler.postDelayed(deleteRepeat, 450);
                    } else if (slideType && layer == 0 && downKey.action == null) {
                        slideWord.setLength(0); slideWord.append(downKey.output); lastSlideKey = downKey;
                        listener.onKeyFeedback(FB_LETTER);
                    } else if (!"space".equals(downKey.action)) {
                        handleKey(downKey);
                    } else {
                        listener.onKeyFeedback(FB_SPACE);
                    }
                }
                invalidate(); return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (layer == 3 && !clipboardOpen) {
                    float dy = emojiDownY - y;
                    if (Math.abs(dy) > dp(8)) emojiMoved = true;
                    if (emojiDownY >= emojiGridTop() && emojiDownY < emojiGridBottom())
                        emojiScroll = Math.max(0, Math.min(emojiMaxScroll(), emojiScrollStart + dy));
                    invalidate(); return true;
                }
                if (clipboardOpen) {
                    float dy = clipDownY - y;
                    if (Math.abs(dy) > dp(8)) clipMoved = true;
                    float maxScroll = Math.max(0, clipContentHeight() - (getHeight() - dp(48)));
                    clipScroll = Math.max(0, Math.min(maxScroll, clipScrollStart + dy));
                    invalidate(); return true;
                }
                if (slideType && layer == 0 && downKey != null && downKey.action == null) {
                    Key k2 = keyAt(x, y);
                    if (k2 != null && k2.action == null && k2 != lastSlideKey) {
                        slideWord.append(k2.output); lastSlideKey = k2; pressed = k2; invalidate();
                    }
                    return true;
                }
                // spacebar swipe: right = English, left = Bangla (Redmi style)
                if (downKey != null && "space".equals(downKey.action) && !spaceSwiped) {
                    float dx = x - downX;
                    if (dx > dp(45)) { spaceSwiped = true; listener.onKeyFeedback(FB_MODIFIER); cycleLanguage(1); }
                    else if (dx < -dp(45)) { spaceSwiped = true; listener.onKeyFeedback(FB_MODIFIER); cycleLanguage(-1); }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (layer == 3 && !clipboardOpen) {
                    if (e.getActionMasked() == MotionEvent.ACTION_UP && !emojiMoved) {
                        float catTop = emojiGridBottom(), catH = dp(38);
                        if (y >= catTop && y < catTop + catH) {
                            int idx = Math.min(EMOJI_CAT_ICONS.length - 1,
                                    Math.max(0, (int) (x / (getWidth() / (float) EMOJI_CAT_ICONS.length))));
                            if (idx != emojiCat) { emojiCat = idx; emojiScroll = 0; }
                            listener.onKeyFeedback(FB_MODIFIER);
                        } else if (y >= catTop + catH) {
                            float wUnit = (getWidth() - dp(18)) / 9.5f;
                            if (x < dp(3) + wUnit * 1.5f) { listener.onKeyFeedback(FB_MODIFIER); switchLayer(0); }
                            else if (x > getWidth() - dp(3) - wUnit * 2.2f) { listener.onKeyFeedback(FB_DELETE); listener.onDelete(); }
                            else { listener.onKeyFeedback(FB_SPACE); listener.onText(" "); }
                        } else if (y >= emojiGridTop() + dp(6) && y < emojiGridBottom()) {
                            int col = Math.min(7, Math.max(0, (int) (x / (getWidth() / 8f))));
                            int row = (int) ((y - emojiGridTop() - dp(6) + emojiScroll) / dp(42));
                            int idx = row * 8 + col;
                            List<String> list = emojiData().get(emojiCat);
                            if (idx >= 0 && idx < list.size()) {
                                listener.onKeyFeedback(FB_LETTER);
                                listener.onText(list.get(idx));
                            }
                        }
                    }
                    invalidate(); return true;
                }
                if (clipboardOpen) {
                    // Only a gesture that started while the panel was already
                    // open may close/paste/delete. The opening tap's UP (and
                    // long-press release) is consumed here and panel stays.
                    if (clipGestureStartedOpen
                            && e.getActionMasked() == MotionEvent.ACTION_UP && !clipMoved) {
                        listener.onKeyFeedback(FB_MODIFIER);
                        if (y < dp(48) && x < dp(170)) { showClipboard(false); }
                        else if (y >= dp(44)) {
                            ClipHit hit = clipHitAt(y);
                            if (hit != null) {
                                if (x > getWidth() - dp(52)) listener.onDeleteClip(hit.text, hit.pinned);
                                else if (x > getWidth() - dp(98)) listener.onTogglePin(hit.text, hit.pinned);
                                else listener.onPasteClip(hit.text);
                            }
                        }
                    }
                    clipGestureStartedOpen = false;
                    invalidate(); return true;
                }
                deleting = false; handler.removeCallbacks(deleteRepeat);
                if (downKey != null && "space".equals(downKey.action) && !spaceSwiped
                        && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    listener.onText(" ");
                }
                if (slideType && slideWord.length() > 0 && e.getActionMasked() == MotionEvent.ACTION_UP) {
                    listener.onText(slideWord.toString());
                    if (shift == 1 && layer == 0) { shift = 0; applyShiftInPlace(); }
                    slideWord.setLength(0); lastSlideKey = null;
                }
                releasedKey = pressed; releaseTime = System.currentTimeMillis();
                pressed = null; downKey = null; kickTicker(); invalidate(); return true;
            }
        }
        return super.onTouchEvent(e);
    }

    @Override protected void onDetachedFromWindow() {
        deleting = false; tickerOn = false; handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }
}
