package com.sami.keyboard;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.*;
import android.view.View;
import java.util.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

public class MainActivity extends Activity {
    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    private GradientDrawable rounded(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r)); return g;
    }

    // ---- 3D Liquid Glass UI (toggleable) ----
    private boolean glassUI = true;
    private int glassTransparency = 40; // 0 = opaque cards, 100 = most transparent
    private final java.util.List<GradientDrawable> glassDrawables = new ArrayList<>();
    private GradientDrawable navBubbleBg;
    private KeyboardView previewRef;
    private TextView soundsSubRef;
    private TextView langSubRef;
    private Switch langEnSwitch, langBnSwitch;
    private boolean suppressLangSync = false;
    private Runnable langRefresh;
    private int page = 0;
    private View[] pages; private TextView[] navLabels; private View navBubble; private ScrollView scrollRef;

    private int[] glassColors() {
        if (!glassUI) return new int[]{0xFFFFFFFF, 0xFFFFFFFF};
        int topA = Math.max(45, 255 - glassTransparency * 2);
        int botA = Math.max(30, (int) (topA * 0.62f));
        return new int[]{Color.argb(topA, 255, 255, 255), Color.argb(botA, 232, 238, 246)};
    }
    private int[] bubbleColors() {
        if (!glassUI) return new int[]{0xFFFFFFFF, 0xFFFFFFFF};
        int topA = Math.max(90, 255 - glassTransparency);
        int botA = Math.max(60, (int) (topA * 0.72f));
        return new int[]{Color.argb(topA, 255, 255, 255), Color.argb(botA, 214, 235, 255)};
    }
    private void updateGlassTransparency() {
        for (GradientDrawable g : glassDrawables) g.setColors(glassColors());
        if (navBubbleBg != null) navBubbleBg.setColors(bubbleColors());
    }
    private GradientDrawable glassCard(float r) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, glassColors());
        g.setCornerRadius(dp(r));
        if (glassUI) g.setStroke((int) Math.max(1, dp(1)), 0xFFD9E0EA);
        glassDrawables.add(g);
        return g;
    }

    // Animated segmented control: glass bubble slides to the tapped segment (like bottom nav)
    private interface SegListener { void onSelect(int idx); }
    private FrameLayout segmented(Typeface inter, String[] labels, int initial, SegListener listener) {
        final int n = labels.length;
        FrameLayout seg = new FrameLayout(this);
        seg.setBackground(glassUI ? glassCard(12) : rounded(0xFFE9E9EA, 12));
        seg.setPadding((int) dp(3), (int) dp(3), (int) dp(3), (int) dp(3));
        final View bubble = new View(this);
        GradientDrawable bub = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, bubbleColors());
        bub.setCornerRadius(dp(10));
        if (glassUI) bub.setStroke((int) Math.max(1, dp(1)), 0xFFD9E0EA);
        bubble.setBackground(bub);
        bubble.setElevation(0); // stay BEHIND labels
        FrameLayout.LayoutParams bubLp = new FrameLayout.LayoutParams(0, -1);
        seg.addView(bubble, bubLp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setElevation(dp(4)); // labels always above bubble, visible ON and OFF
        seg.addView(row, new FrameLayout.LayoutParams(-1, (int) dp(34)));
        final TextView[] labs = new TextView[n];
        final int[] cur = {initial};
        for (int i = 0; i < n; i++) {
            final int idx = i;
            TextView lab = new TextView(this);
            lab.setText(labels[i]); lab.setTextSize(14); lab.setTypeface(inter, Typeface.BOLD);
            lab.setGravity(Gravity.CENTER);
            lab.setTextColor(idx == initial ? 0xFF007AFF : 0xFF6B6B70);
            lab.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
            lab.setOnClickListener(v -> {
                if (cur[0] == idx) return;
                cur[0] = idx;
                float target = idx * bubble.getWidth();
                bubble.animate().translationX(target).setDuration(380)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
                for (int j = 0; j < n; j++) labs[j].setTextColor(j == idx ? 0xFF007AFF : 0xFF6B6B70);
                lab.setScaleX(1.1f); lab.setScaleY(1.1f);
                lab.animate().scaleX(1f).scaleY(1f).setDuration(300)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
                listener.onSelect(idx);
            });
            labs[i] = lab; row.addView(lab);
        }
        seg.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            int bw = (seg.getWidth() - (int) dp(6)) / n;
            if (bw > 0 && bubble.getLayoutParams().width != bw) {
                bubble.getLayoutParams().width = bw;
                bubble.requestLayout();
                bubble.setTranslationX(cur[0] * bw);
            }
        });
        return seg;
    }
    private void elevate(View v, float e) { if (glassUI) v.setElevation(dp(e)); }
    private void pressAnim(View v) {
        v.setOnTouchListener((view, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN)
                view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
            else if (ev.getAction() == android.view.MotionEvent.ACTION_UP
                    || ev.getAction() == android.view.MotionEvent.ACTION_CANCEL)
                view.animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2.2f)).start();
            return false;
        });
    }
    private void animateIn(View pageView) {
        if (!(pageView instanceof LinearLayout)) return;
        LinearLayout ll = (LinearLayout) pageView;
        for (int i = 0; i < ll.getChildCount(); i++) {
            View c = ll.getChildAt(i);
            c.setAlpha(0f); c.setTranslationY(dp(28)); c.setScaleX(0.97f); c.setScaleY(0.97f);
            c.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f)
                    .setStartDelay(Math.min(i, 10) * 45L).setDuration(420)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        }
    }
    private void showPage(int idx, boolean animate) {
        page = idx;
        int navIdx = idx >= 3 ? 1 : idx; // Sounds page keeps Settings highlighted
        getSharedPreferences("kb", MODE_PRIVATE).edit().putInt("page", navIdx).apply();
        for (int i = 0; i < pages.length; i++) pages[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
        for (int i = 0; i < navLabels.length; i++) {
            navLabels[i].setTextColor(i == navIdx ? 0xFF007AFF : 0xFF6B6B70);
            navLabels[i].setTypeface(navLabels[i].getTypeface(), i == navIdx ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (navBubble != null && navBubble.getWidth() > 0) {
            float target = navIdx * navBubble.getWidth();
            if (animate) navBubble.animate().translationX(target).setDuration(380)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.1f)).start();
            else navBubble.setTranslationX(target);
        }
        if (scrollRef != null) scrollRef.scrollTo(0, 0);
        if (idx == 1) updateLangUi();
        if (animate) animateIn(pages[idx]);
    }

    @Override public void onBackPressed() {
        if (page == 3 || page == 4) { showPage(1, true); return; }
        super.onBackPressed();
    }

    // Solid white background (glass cards stay transparent on top of it)
    private class GlassBg extends View {
        GlassBg() { super(MainActivity.this); }
        @Override protected void onDraw(Canvas cv) {
            cv.drawColor(glassUI ? 0xFFFFFFFF : 0xFFF2F2F7);
        }
    }

    // App-open splash matching SAMi's reference: full-screen deep
    // blue/purple/cyan soft gradient (dark corners, bright cyan diagonal
    // glow) with centered white handwritten cursive "Samiboard" that is
    // revealed stroke by stroke as if hand-written, then fades into app.
    // Font: Pacifico (SIL OFL 1.1, license in assets). No Apple assets.
    private class SplashView extends View {
        private final Runnable onDone;
        private Typeface script;
        private long startTime = 0;
        private boolean finished = false;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private static final String WORD = "Samiboard";
        private static final long TOTAL_MS = 1800;
        private static final long WRITE_START = 250, WRITE_MS = 1050;

        SplashView(Typeface inter, Runnable onDone) {
            super(MainActivity.this);
            this.onDone = onDone;
            try { script = Typeface.createFromAsset(getAssets(), "Pacifico-Regular.ttf"); }
            catch (Exception e) { script = Typeface.create("cursive", Typeface.BOLD); }
            setContentDescription(WORD);
            setClickable(true);
            setOnClickListener(v -> finish());
        }
        private final Runnable finishRunnable = this::finish;
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            startTime = System.currentTimeMillis();
            postDelayed(finishRunnable, TOTAL_MS);
            invalidate();
        }
        @Override protected void onDetachedFromWindow() {
            removeCallbacks(finishRunnable);
            super.onDetachedFromWindow();
        }
        private void finish() {
            if (finished) return;
            finished = true;
            onDone.run();
            animate().alpha(0f).setDuration(420)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f))
                    .withEndAction(() -> {
                        if (getParent() instanceof android.view.ViewGroup)
                            ((android.view.ViewGroup) getParent()).removeView(this);
                    }).start();
        }
        private static float clamp01(float t) { return Math.max(0f, Math.min(1f, t)); }

        private void drawBackground(Canvas cv, long elapsed) {
            float w = getWidth(), h = getHeight();
            float breathe = 0.5f + 0.5f * (float) Math.sin(elapsed / 900.0);
            // Base: dark navy top -> deep blue -> purple bottom.
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(new LinearGradient(0, 0, w * 0.35f, h,
                    new int[]{0xFF0B1030, 0xFF1B2A8F, 0xFF1450C8, 0xFF2A1A8F, 0xFF0A0A2E},
                    new float[]{0f, 0.28f, 0.52f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, paint);
            // Bright cyan diagonal glow band (upper-right to center-left).
            paint.setShader(new LinearGradient(w, h * 0.18f, 0, h * 0.62f,
                    new int[]{Color.argb(0, 0, 200, 255),
                              Color.argb(150 + (int) (50 * breathe), 40, 200, 255),
                              Color.argb(190, 170, 235, 255),
                              Color.argb(120, 30, 140, 255),
                              Color.argb(0, 30, 80, 255)},
                    new float[]{0f, 0.32f, 0.52f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, paint);
            // Soft cyan core glow right of center.
            float gx = w * 0.72f, gy = h * 0.40f, gr = Math.max(w, h) * 0.55f;
            paint.setShader(new RadialGradient(gx, gy, gr,
                    Color.argb(120, 80, 220, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            cv.drawCircle(gx, gy, gr, paint);
            // Pale glow left-center like the reference.
            gx = w * 0.10f; gy = h * 0.48f; gr = Math.max(w, h) * 0.42f;
            paint.setShader(new RadialGradient(gx, gy, gr,
                    Color.argb(90, 200, 230, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            cv.drawCircle(gx, gy, gr, paint);
            // Dark vignette corners.
            paint.setShader(new RadialGradient(w / 2f, h / 2f, Math.max(w, h) * 0.72f,
                    Color.TRANSPARENT, Color.argb(190, 4, 4, 24), Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }

        @Override protected void onDraw(Canvas cv) {
            long elapsed = startTime == 0 ? 0 : System.currentTimeMillis() - startTime;
            drawBackground(cv, elapsed);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;

            // Fit cursive word to ~72% of width.
            textPaint.setTypeface(script);
            textPaint.setTextSize(dp(64));
            float textW = textPaint.measureText(WORD);
            float targetW = getWidth() * 0.72f;
            float size = dp(64) * targetW / Math.max(1f, textW);
            textPaint.setTextSize(size);
            textW = textPaint.measureText(WORD);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = cy - (fm.ascent + fm.descent) / 2f;
            float left = cx - textW / 2f;

            // Writing progress with ease-in-out, like a hand moving.
            float raw = clamp01((elapsed - WRITE_START) / (float) WRITE_MS);
            float write = raw * raw * (3f - 2f * raw);
            float revealX = left - dp(6) + write * (textW + dp(12));

            // Soft shadow under the script.
            textPaint.setColor(0xFF0A1A5E);
            textPaint.setAlpha(110);
            cv.save();
            cv.clipRect(0, 0, revealX, getHeight());
            cv.drawText(WORD, left, baseline + dp(3), textPaint);
            cv.restore();

            // White script revealed left-to-right (stroke by stroke feel)
            // with a soft leading edge via a gradient mask layer.
            int layer = cv.saveLayer(0, 0, getWidth(), getHeight(), null);
            textPaint.setColor(0xFFFFFFFF);
            textPaint.setAlpha(255);
            cv.drawText(WORD, left, baseline, textPaint);
            if (write < 1f) {
                Paint mask = new Paint();
                mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
                float edge = dp(26);
                mask.setShader(new LinearGradient(revealX - edge, 0, revealX + dp(2), 0,
                        new int[]{0xFFFFFFFF, 0xFFFFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                cv.drawRect(0, 0, getWidth(), getHeight(), mask);
            }
            cv.restoreToCount(layer);

            // Glowing pen tip at the writing edge.
            if (raw > 0f && raw < 1f) {
                float tipY = baseline - size * 0.28f
                        + (float) Math.sin(write * Math.PI * 7) * size * 0.16f;
                paint.setShader(new RadialGradient(revealX, tipY, dp(16),
                        Color.argb(200, 255, 255, 255), Color.TRANSPARENT,
                        Shader.TileMode.CLAMP));
                cv.drawCircle(revealX, tipY, dp(16), paint);
                paint.setShader(null);
                paint.setColor(0xFFFFFFFF);
                cv.drawCircle(revealX, tipY, dp(2.4f), paint);
            }
            // Gentle glow pulse once writing completes.
            if (raw >= 1f) {
                float pulse = clamp01((elapsed - WRITE_START - WRITE_MS) / 400f);
                textPaint.setColor(0xFFFFFFFF);
                textPaint.setAlpha((int) (70 * (1f - pulse) + 18));
                textPaint.setShadowLayer(dp(18), 0, 0, 0xFF9FE8FF);
                cv.drawText(WORD, left, baseline, textPaint);
                textPaint.clearShadowLayer();
                textPaint.setAlpha(255);
            }
            // Smaller "keyboard" under the script, fades in after writing.
            float subP = clamp01((elapsed - 1150) / 450f);
            if (subP > 0f) {
                Paint sub = new Paint(Paint.ANTI_ALIAS_FLAG);
                try { sub.setTypeface(Typeface.createFromAsset(getAssets(), "Inter-Variable.ttf")); }
                catch (Exception e) { sub.setTypeface(Typeface.DEFAULT); }
                sub.setTextSize(dp(17));
                sub.setLetterSpacing(0.42f);
                sub.setTextAlign(Paint.Align.CENTER);
                sub.setColor(0xFFFFFFFF);
                sub.setAlpha((int) (215 * subP));
                float subY = baseline + size * 0.62f + (1f - subP) * dp(8);
                // letter-spacing adds trailing space; nudge left to center.
                cv.drawText("keyboard", cx + dp(17) * 0.21f, subY, sub);
            }
            if (!finished && elapsed < TOTAL_MS) postInvalidateDelayed(16);
        }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Typeface inter = null;
        try { inter = Typeface.createFromAsset(getAssets(), "Inter-Variable.ttf"); } catch (Exception e) {}
        SharedPreferences prefs = getSharedPreferences("kb", MODE_PRIVATE);
        glassUI = prefs.getBoolean("glassUI", true);
        glassTransparency = prefs.getInt("glassTransparency", 40);
        page = getIntent() != null && getIntent().hasExtra("openPage") ? getIntent().getIntExtra("openPage", 1) : prefs.getInt("page", 0);

        FrameLayout frame = new FrameLayout(this);
        frame.addView(new GlassBg(), new FrameLayout.LayoutParams(-1, -1));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        frame.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // ---- Header: title, subtitle, then 3D Glass Animation toggle ----
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding((int) dp(22), (int) dp(44), (int) dp(22), (int) dp(6));
        col.addView(header);

        TextView title = new TextView(this);
        title.setText("Samiboard"); title.setTextSize(32);
        title.setTextColor(Color.BLACK); title.setTypeface(inter, Typeface.BOLD);
        header.addView(title);

        TextView sub = new TextView(this);
        sub.setText("iOS keyboard \u00b7 100 themes \u00b7 English + \u09ac\u09be\u0982\u09b2\u09be Avro phonetic");
        sub.setTextSize(15); sub.setTextColor(0xFF55555C); sub.setTypeface(inter);
        sub.setPadding(0, (int) dp(4), 0, (int) dp(14));
        header.addView(sub);

        // 3D Glass Animation on/off button (tap toggles)
        final LinearLayout glassToggle = new LinearLayout(this);
        glassToggle.setOrientation(LinearLayout.HORIZONTAL);
        glassToggle.setGravity(Gravity.CENTER_VERTICAL);
        glassToggle.setPadding((int) dp(16), (int) dp(12), (int) dp(14), (int) dp(12));
        glassToggle.setBackground(glassCard(20)); elevate(glassToggle, 8);
        LinearLayout gtTexts = new LinearLayout(this); gtTexts.setOrientation(LinearLayout.VERTICAL);
        gtTexts.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        TextView gtTitle = new TextView(this);
        gtTitle.setText("3D Glass Animation"); gtTitle.setTextSize(17);
        gtTitle.setTextColor(Color.BLACK); gtTitle.setTypeface(inter, Typeface.BOLD);
        gtTexts.addView(gtTitle);
        TextView gtSub = new TextView(this);
        gtSub.setText(glassUI ? "ON \u00b7 Liquid glass UI" : "OFF \u00b7 Normal UI");
        gtSub.setTextSize(13); gtSub.setTextColor(0xFF6B6B70); gtSub.setTypeface(inter);
        gtTexts.addView(gtSub);
        glassToggle.addView(gtTexts);
        Switch gtSwitch = iosSwitch(glassUI);
        glassToggle.addView(gtSwitch);
        Runnable flipGlass = () -> {
            boolean now = !prefs.getBoolean("glassUI", true);
            prefs.edit().putBoolean("glassUI", now).apply();
            gtSwitch.setChecked(now);
            glassToggle.animate().scaleX(0.96f).scaleY(0.96f).setDuration(110)
                    .withEndAction(() -> {
                        recreate();
                        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                    }).start();
        };
        gtSwitch.setOnClickListener(v -> flipGlass.run());
        glassToggle.setOnClickListener(v -> flipGlass.run());
        header.addView(glassToggle);

        // Glass transparency control (only while 3D Glass is ON)
        if (glassUI) {
            LinearLayout trCard = new LinearLayout(this);
            trCard.setOrientation(LinearLayout.HORIZONTAL);
            trCard.setGravity(Gravity.CENTER_VERTICAL);
            trCard.setPadding((int) dp(16), (int) dp(8), (int) dp(14), (int) dp(8));
            trCard.setBackground(glassCard(20)); elevate(trCard, 8);
            LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(-1, -2);
            trLp.topMargin = (int) dp(10); trCard.setLayoutParams(trLp);
            LinearLayout trTexts = new LinearLayout(this); trTexts.setOrientation(LinearLayout.VERTICAL);
            TextView trTitle = new TextView(this);
            trTitle.setText("Glass Transparency"); trTitle.setTextSize(16);
            trTitle.setTextColor(Color.BLACK); trTitle.setTypeface(inter, Typeface.BOLD);
            trTexts.addView(trTitle);
            final TextView trVal = new TextView(this);
            trVal.setText(glassTransparency + "%"); trVal.setTextSize(13);
            trVal.setTextColor(0xFF6B6B70); trVal.setTypeface(inter);
            trTexts.addView(trVal);
            trCard.addView(trTexts);
            SeekBar trBar = new SeekBar(this);
            trBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF007AFF));
            trBar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFF007AFF));
            trBar.setMax(100); trBar.setProgress(glassTransparency);
            LinearLayout.LayoutParams trBarLp = new LinearLayout.LayoutParams(0, -2, 1f);
            trBarLp.leftMargin = (int) dp(12);
            trBar.setLayoutParams(trBarLp);
            trBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar b, int prog, boolean user) {
                    glassTransparency = prog;
                    trVal.setText(prog + "%");
                    prefs.edit().putInt("glassTransparency", prog).apply();
                    updateGlassTransparency(); // cards/nav update live
                }
                public void onStartTrackingTouch(SeekBar b) {}
                public void onStopTrackingTouch(SeekBar b) {
                    if (previewRef != null) previewRef.refreshTheme(); // keyboard keys follow too
                }
            });
            trCard.addView(trBar);
            header.addView(trCard);
        }

        // ---- Pages ----
        ScrollView scroll = new ScrollView(this);
        scrollRef = scroll;
        scroll.setBackgroundColor(Color.TRANSPARENT);
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) dp(22), (int) dp(10), (int) dp(22), (int) dp(118));
        scroll.addView(root);

        LinearLayout setupPage = new LinearLayout(this); setupPage.setOrientation(LinearLayout.VERTICAL);
        LinearLayout settingsPage = new LinearLayout(this); settingsPage.setOrientation(LinearLayout.VERTICAL);
        LinearLayout themesPage = new LinearLayout(this); themesPage.setOrientation(LinearLayout.VERTICAL);
        LinearLayout soundsPage = new LinearLayout(this); soundsPage.setOrientation(LinearLayout.VERTICAL);
        LinearLayout languagesPage = new LinearLayout(this); languagesPage.setOrientation(LinearLayout.VERTICAL);
        root.addView(setupPage); root.addView(settingsPage); root.addView(themesPage); root.addView(soundsPage); root.addView(languagesPage);
        pages = new View[]{setupPage, settingsPage, themesPage, soundsPage, languagesPage};

        // ---- Setup page ----
        setupPage.addView(stepCard(inter, "1", "Enable the keyboard",
                "Settings \u2192 General management / System \u2192 Keyboard list and default \u2192 turn ON \"Samiboard\"."));
        Button b1 = button(inter, "Open keyboard settings", 0xFF007AFF, Color.WHITE);
        b1.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        setupPage.addView(b1);

        setupPage.addView(stepCard(inter, "2", "Select it as your keyboard",
                "Tap below and choose \"Samiboard\" from the list."));
        Button b2 = button(inter, "Choose keyboard", 0xFFFFFFFF, Color.BLACK);
        b2.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
        setupPage.addView(b2);

        setupPage.addView(stepCard(inter, "3", "Try it here",
                "Spacebar swipe right = English, swipe left = \u09ac\u09be\u0982\u09b2\u09be. In Bangla mode type English letters: ami \u2192 \u0986\u09ae\u09bf, kemon acho \u2192 \u0995\u09c7\u09ae\u09a8 \u0986\u099b\u09cb."));
        EditText test = new EditText(this);
        test.setHint("Type here\u2026"); test.setTextSize(18); test.setTypeface(inter);
        test.setBackground(glassCard(18)); elevate(test, 6);
        test.setPadding((int) dp(16), (int) dp(16), (int) dp(16), (int) dp(16));
        test.setMinLines(2);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = (int) dp(10); test.setLayoutParams(tp);
        setupPage.addView(test);

        buildSettings(settingsPage, inter, prefs);
        buildSounds(soundsPage, inter, prefs);
        buildLanguages(languagesPage, inter, prefs);

        // ---- Themes page (100 premium, classified) ----
        TextView th = new TextView(this);
        th.setText("Themes"); th.setTextSize(24); th.setTextColor(Color.BLACK);
        th.setTypeface(inter, Typeface.BOLD);
        th.setPadding(0, (int) dp(6), 0, (int) dp(2));
        themesPage.addView(th);
        TextView thSub = new TextView(this);
        thSub.setText("100 premium themes \u00b7 8 categories \u00b7 tap a category folder");
        thSub.setTextSize(14); thSub.setTextColor(0xFF55555C); thSub.setTypeface(inter);
        thSub.setPadding(0, 0, 0, (int) dp(12));
        themesPage.addView(thSub);

        final KeyboardView preview = new KeyboardView(this, new KeyboardView.Listener() {
            public void onText(String t) {}
            public void onDelete() {}
            public void onReturn() {}
            public void onKeyFeedback(int kind) {}
            public void onSuggestion(String w) {}
            public void onDictation() {}
            public void onClipboard() {}
            public void onOpenSettings() { showPage(1, true); }
            public void onPasteClip(String t) {}
            public void onDeleteClip(String t, boolean p) {}
            public void onTogglePin(String t, boolean p) {}
        });
        if (prefs.getBoolean("autoCap", true)) preview.setShiftOnce();
        preview.setClipToOutline(true);
        preview.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(20));
            }
        });
        elevate(preview, 10);
        LinearLayout.LayoutParams pvLp = new LinearLayout.LayoutParams(-1, -2);
        pvLp.bottomMargin = (int) dp(14);
        preview.setLayoutParams(pvLp);
        previewRef = preview;
        themesPage.addView(preview);

        final int[] selected = { prefs.getInt("theme", 0) };
        final Typeface interF = inter;
        final LinearLayout themeHolder = new LinearLayout(this);
        themeHolder.setOrientation(LinearLayout.VERTICAL);
        themesPage.addView(themeHolder);
        final Runnable[] buildFolders = new Runnable[1];
        final java.util.function.Consumer<String>[] buildCategory = new java.util.function.Consumer[1];

        // Category detail: only this category's themes
        buildCategory[0] = (cat) -> {
            themeHolder.removeAllViews();
            TextView back = new TextView(this);
            back.setText("\u2039  All Categories"); back.setTextSize(16);
            back.setTextColor(0xFF007AFF); back.setTypeface(interF, Typeface.BOLD);
            back.setPadding(0, (int) dp(2), 0, (int) dp(10));
            back.setOnClickListener(v -> buildFolders[0].run());
            pressAnim(back);
            themeHolder.addView(back);
            int catCount = 0;
            for (Themes.Theme t : Themes.ALL) if (t.cat.equals(cat)) catCount++;
            TextView catTitle = new TextView(this);
            catTitle.setText(cat + "  \u00b7  " + catCount + " themes");
            catTitle.setTextSize(20); catTitle.setTextColor(Color.BLACK);
            catTitle.setTypeface(interF, Typeface.BOLD);
            catTitle.setPadding(0, 0, 0, (int) dp(10));
            themeHolder.addView(catTitle);
            final List<LinearLayout> cells = new ArrayList<>();
            final List<Integer> cellIdx = new ArrayList<>();
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(2);
            int pos = 0;
            for (int i = 0; i < Themes.ALL.length; i++) {
                final int idx = i;
                final Themes.Theme t = Themes.ALL[i];
                if (!t.cat.equals(cat)) continue;
                LinearLayout cell = new LinearLayout(this);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setPadding((int) dp(6), (int) dp(6), (int) dp(6), (int) dp(8));
                ThemePreview mini = new ThemePreview(t);
                mini.setLayoutParams(new LinearLayout.LayoutParams(-1, (int) dp(86)));
                cell.addView(mini);
                TextView name = new TextView(this);
                name.setText(t.name); name.setTextSize(13); name.setTextColor(Color.BLACK);
                name.setTypeface(interF, Typeface.BOLD); name.setGravity(Gravity.CENTER);
                name.setPadding(0, (int) dp(6), 0, 0);
                cell.addView(name);
                TextView catLab = new TextView(this);
                catLab.setText(t.cat); catLab.setTextSize(11); catLab.setTextColor(0xFF6B6B70);
                catLab.setTypeface(interF); catLab.setGravity(Gravity.CENTER);
                cell.addView(catLab);
                GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                glp.width = 0; glp.height = -2;
                glp.columnSpec = GridLayout.spec(pos % 2, 1f);
                glp.setMargins((int) dp(4), (int) dp(4), (int) dp(4), (int) dp(4));
                cell.setLayoutParams(glp);
                pos++;
                cell.setOnClickListener(v -> {
                    selected[0] = idx;
                    prefs.edit().putInt("theme", idx).apply();
                    preview.refreshTheme();
                    preview.animate().scaleX(1.03f).scaleY(1.03f).setDuration(140)
                            .withEndAction(() -> preview.animate().scaleX(1f).scaleY(1f).setDuration(300)
                                    .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start())
                            .start();
                    cell.animate().scaleX(0.92f).scaleY(0.92f).setDuration(100)
                            .withEndAction(() -> cell.animate().scaleX(1f).scaleY(1f).setDuration(320)
                                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start())
                            .start();
                    for (int j = 0; j < cells.size(); j++) styleCell(cells.get(j), cellIdx.get(j) == idx, Themes.ALL[cellIdx.get(j)]);
                });
                pressAnim(cell);
                styleCell(cell, idx == selected[0], t);
                cells.add(cell); cellIdx.add(idx);
                grid.addView(cell);
            }
            themeHolder.addView(grid);
            themeHolder.setAlpha(0f); themeHolder.setTranslationX(dp(44));
            themeHolder.animate().alpha(1f).translationX(0).setDuration(360)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
            if (scrollRef != null) scrollRef.scrollTo(0, 0);
        };

        // Category folders list (first screen: 8 folders, not all 100 themes)
        buildFolders[0] = () -> {
            themeHolder.removeAllViews();
            for (String cat : Themes.CATEGORIES) {
                final String cname = cat;
                int count = 0; Themes.Theme first = null;
                for (Themes.Theme t : Themes.ALL) if (t.cat.equals(cat)) { count++; if (first == null) first = t; }
                LinearLayout folder = new LinearLayout(this);
                folder.setOrientation(LinearLayout.HORIZONTAL);
                folder.setGravity(Gravity.CENTER_VERTICAL);
                folder.setPadding((int) dp(12), (int) dp(12), (int) dp(14), (int) dp(12));
                folder.setBackground(glassCard(20)); elevate(folder, 7);
                LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, -2);
                flp.bottomMargin = (int) dp(10); folder.setLayoutParams(flp);
                if (first != null) {
                    ThemePreview thumb = new ThemePreview(first);
                    thumb.setLayoutParams(new LinearLayout.LayoutParams((int) dp(76), (int) dp(52)));
                    folder.addView(thumb);
                }
                LinearLayout fTexts = new LinearLayout(this); fTexts.setOrientation(LinearLayout.VERTICAL);
                LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(0, -2, 1f);
                ftLp.leftMargin = (int) dp(14); fTexts.setLayoutParams(ftLp);
                TextView fName = new TextView(this);
                fName.setText(cat); fName.setTextSize(17); fName.setTextColor(Color.BLACK);
                fName.setTypeface(interF, Typeface.BOLD);
                fTexts.addView(fName);
                TextView fSub = new TextView(this);
                String selName = Themes.ALL[selected[0]].cat.equals(cat)
                        ? "  \u00b7  Selected: " + Themes.ALL[selected[0]].name : "";
                fSub.setText(count + " themes" + selName); fSub.setTextSize(13);
                fSub.setTextColor(0xFF6B6B70); fSub.setTypeface(interF);
                fTexts.addView(fSub);
                folder.addView(fTexts);
                TextView chev = new TextView(this);
                chev.setText("\u203a"); chev.setTextSize(24); chev.setTextColor(0xFFC7C7CC);
                folder.addView(chev);
                folder.setOnClickListener(v -> buildCategory[0].accept(cname));
                pressAnim(folder);
                themeHolder.addView(folder);
            }
            themeHolder.setAlpha(0f); themeHolder.setTranslationX(dp(-44));
            themeHolder.animate().alpha(1f).translationX(0).setDuration(360)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        };
        buildFolders[0].run();

        TextView note = new TextView(this);
        note.setText("iOS Auto theme follows Settings > Appearance (Light / Dark / System). Slide to Type is a basic swipe trace; voice typing shows live at your cursor as you speak.");
        note.setTextSize(13); note.setTextColor(0xFF6B6B70); note.setTypeface(inter);
        note.setPadding(0, (int) dp(18), 0, 0);
        themesPage.addView(note);

        // ---- Floating liquid-glass bottom nav ----
        FrameLayout nav = new FrameLayout(this);
        GradientDrawable navBg = glassCard(34);
        nav.setBackground(navBg); nav.setElevation(dp(16));
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(-1, (int) dp(66));
        navLp.gravity = Gravity.BOTTOM;
        navLp.setMargins((int) dp(18), 0, (int) dp(18), (int) dp(16));
        frame.addView(nav, navLp);

        navBubble = new View(this);
        GradientDrawable bub = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                glassUI ? bubbleColors() : new int[]{0xFFE9F2FF, 0xFFE9F2FF});
        bub.setCornerRadius(dp(28));
        if (glassUI) bub.setStroke((int) Math.max(1, dp(1)), 0xFFD9E0EA);
        navBubbleBg = bub;
        navBubble.setBackground(bub);
        navBubble.setElevation(0); // bubble must stay BEHIND labels (was covering text when glass OFF)
        FrameLayout.LayoutParams bubLp = new FrameLayout.LayoutParams(0, -1);
        bubLp.setMargins((int) dp(5), (int) dp(5), 0, (int) dp(5));
        nav.addView(navBubble, bubLp);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setElevation(dp(4)); // labels always above bubble, visible ON and OFF
        nav.addView(navRow, new FrameLayout.LayoutParams(-1, -1));
        String[] navNames = {"Setup", "Settings", "Themes"};
        navLabels = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView lab = new TextView(this);
            lab.setText(navNames[i]); lab.setTextSize(15); lab.setTypeface(inter, Typeface.BOLD);
            lab.setGravity(Gravity.CENTER);
            lab.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
            lab.setOnClickListener(v -> { if (page != idx) showPage(idx, true); });
            navLabels[i] = lab; navRow.addView(lab);
        }
        nav.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            int bw = (nav.getWidth() - (int) dp(10)) / 3;
            if (bw > 0 && navBubble.getLayoutParams().width != bw) {
                navBubble.getLayoutParams().width = bw;
                navBubble.requestLayout();
                navBubble.setTranslationX(page * bw);
            }
        });

        setContentView(frame);
        showPage(Math.min(page, 2), false);
        // entrance: header + page cards slide/fade in, nav rises
        Runnable entrance = () -> {
            header.setAlpha(0f); header.setTranslationY(dp(-18));
            header.animate().alpha(1f).translationY(0).setDuration(450)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.5f)).start();
            nav.setTranslationY(dp(90)); nav.setAlpha(0f);
            nav.animate().translationY(0).alpha(1f).setStartDelay(150).setDuration(500)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
            animateIn(pages[page]);
        };
        // Splash on a fresh app open only: not on recreate (glass toggle)
        // and not when the keyboard's settings button opens us directly.
        boolean showSplash = b == null
                && !(getIntent() != null && getIntent().hasExtra("openPage"));
        if (showSplash) {
            final Typeface interSplash = inter;
            SplashView splash = new SplashView(interSplash, entrance);
            splash.setElevation(dp(40));
            frame.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        } else {
            entrance.run();
        }
    }

    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        if (intent != null && intent.hasExtra("openPage") && pages != null)
            showPage(Math.max(0, Math.min(2, intent.getIntExtra("openPage", 1))), true);
    }

    // ---------- iOS-style Keyboard Settings ----------
    private TextView sectionHead(Typeface inter, String text) {
        TextView t = new TextView(this);
        t.setText(text.toUpperCase()); t.setTextSize(13); t.setTextColor(0xFF6B6B70);
        t.setTypeface(inter, Typeface.BOLD);
        t.setPadding((int) dp(4), (int) dp(24), 0, (int) dp(7));
        return t;
    }
    private LinearLayout groupCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(glassCard(20)); elevate(card, 7);
        return card;
    }
    private void addSep(LinearLayout card) {
        View v = new View(this); v.setBackgroundColor(0xFFE5E5EA);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) Math.max(1, dp(0.6f)));
        lp.leftMargin = (int) dp(16); v.setLayoutParams(lp); card.addView(v);
    }
    private Switch iosSwitch(boolean checked) {
        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        sw.setTrackTintList(new android.content.res.ColorStateList(
            new int[][]{{android.R.attr.state_checked}, {}},
            new int[]{0xFF007AFF, 0xFFE9E9EA}));
        return sw;
    }
    private LinearLayout settingRow(Typeface inter, String label, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) dp(16), (int) dp(10), (int) dp(12), (int) dp(10));
        LinearLayout texts = new LinearLayout(this); texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        TextView t = new TextView(this); t.setText(label); t.setTextSize(16);
        t.setTextColor(Color.BLACK); t.setTypeface(inter); texts.addView(t);
        if (sub != null) {
            TextView st = new TextView(this); st.setText(sub); st.setTextSize(12.5f);
            st.setTextColor(0xFF8E8E93); st.setTypeface(inter); texts.addView(st);
        }
        row.addView(texts);
        return row;
    }
    private Switch addToggle(LinearLayout card, Typeface inter, SharedPreferences prefs,
                           String label, String sub, String key, boolean def, boolean sep) {
        if (sep) addSep(card);
        LinearLayout row = settingRow(inter, label, sub);
        Switch sw = iosSwitch(prefs.getBoolean(key, def));
        sw.setOnCheckedChangeListener((v, c) -> {
            v.setScaleX(1.18f); v.setScaleY(1.18f);
            v.animate().scaleX(1f).scaleY(1f).setDuration(320)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(2.4f)).start();
            // keep at least one language on
            if ((key.equals("langEnglish") || key.equals("langBangla")) && !c) {
                String other = key.equals("langEnglish") ? "langBangla" : "langEnglish";
                if (!prefs.getBoolean(other, true)) {
                    v.setChecked(true);
                    Toast.makeText(this, "At least one keyboard must stay on", Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            prefs.edit().putBoolean(key, c).apply();
            if (!suppressLangSync && (key.equals("langEnglish") || key.equals("langBangla"))) {
                java.util.List<String> en = Languages.enabled(prefs);
                String code = key.equals("langEnglish") ? "en" : "bn-avro";
                if (c && !en.contains(code)) en.add(code.equals("en") ? 0 : en.size(), code);
                if (!c) en.remove(code);
                if (en.isEmpty()) en.add("en");
                Languages.saveEnabled(prefs, en);
                if (!en.contains(Languages.current(prefs)))
                    Languages.setCurrent(prefs, en.get(0));
                updateLangUi();
            }
        });
        row.addView(sw); card.addView(row);
        return sw;
    }
    private void updateLangUi() {
        SharedPreferences prefs = getSharedPreferences("kb", MODE_PRIVATE);
        java.util.List<String> en = Languages.enabled(prefs);
        if (langSubRef != null)
            langSubRef.setText(Languages.byCode(Languages.current(prefs)).name
                    + " \u00b7 " + en.size() + " enabled \u00b7 English is default");
        suppressLangSync = true;
        if (langEnSwitch != null) langEnSwitch.setChecked(en.contains("en"));
        if (langBnSwitch != null) langBnSwitch.setChecked(en.contains("bn-avro"));
        suppressLangSync = false;
    }
    private void addSlider(LinearLayout card, Typeface inter, SharedPreferences prefs,
                           String label, String key, int def, int min, int max, String unit) {
        addSep(card);
        LinearLayout row = settingRow(inter, label, null);
        TextView val = new TextView(this);
        val.setText(prefs.getInt(key, def) + unit); val.setTextSize(14);
        val.setTextColor(0xFF8E8E93); val.setTypeface(inter);
        val.setPadding(0, 0, (int) dp(8), 0);
        SeekBar bar = new SeekBar(this);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF007AFF));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFF007AFF));
        bar.setMax(max - min); bar.setProgress(prefs.getInt(key, def) - min);
        bar.setLayoutParams(new LinearLayout.LayoutParams((int) dp(130), -2));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int prog, boolean user) {
                int v = prog + min; val.setText(v + unit);
                prefs.edit().putInt(key, v).apply();
            }
            public void onStartTrackingTouch(SeekBar b) {}
            public void onStopTrackingTouch(SeekBar b) {}
        });
        row.addView(val); row.addView(bar); card.addView(row);
    }

    // ---------- Sounds page (20 stock sounds, same UI design) ----------
    private void buildSounds(LinearLayout root, Typeface inter, SharedPreferences prefs) {
        TextView back = new TextView(this);
        back.setText("\u2039 Settings"); back.setTextSize(16); back.setTextColor(0xFF007AFF);
        back.setTypeface(inter); back.setPadding(0, (int) dp(10), 0, (int) dp(6));
        back.setOnClickListener(v -> showPage(1, true));
        root.addView(back);
        TextView head = new TextView(this);
        head.setText("Sounds"); head.setTextSize(24); head.setTextColor(Color.BLACK);
        head.setTypeface(inter, Typeface.BOLD);
        root.addView(head);
        TextView hs = new TextView(this);
        hs.setText("20 stock sounds \u00b7 tap to select & preview");
        hs.setTextSize(14); hs.setTextColor(0xFF6B6B70); hs.setTypeface(inter);
        hs.setPadding(0, (int) dp(2), 0, (int) dp(4));
        root.addView(hs);
        root.addView(sectionHead(inter, "Keyboard Sound \u00b7 20 Stock Sounds"));
        LinearLayout gSound = groupCard();
        final TextView[] checks = new TextView[20];
        for (int i = 0; i < 20; i++) {
            if (i > 0) addSep(gSound);
            final int pack = i + 1;
            String sub = pack >= 16 && pack <= 19 ? "Mouse click recording"
                    : (pack >= 12 ? "Big-key thock variant" : "Real mechanical recording");
            LinearLayout row = settingRow(inter, Sounds.NAMES[i], sub);
            TextView check = new TextView(this);
            check.setText("\u2713"); check.setTextSize(18); check.setTextColor(0xFF007AFF);
            check.setTypeface(inter, Typeface.BOLD);
            check.setVisibility(prefs.getInt("soundPack", 4) == pack ? View.VISIBLE : View.INVISIBLE);
            checks[i] = check; row.addView(check);
            row.setOnClickListener(v -> {
                prefs.edit().putInt("soundPack", pack).apply();
                for (int j = 0; j < 20; j++) checks[j].setVisibility(j + 1 == pack ? View.VISIBLE : View.INVISIBLE);
                if (soundsSubRef != null) soundsSubRef.setText(Sounds.NAMES[pack - 1]);
                int res = getResources().getIdentifier(String.format("snd%02d_letter", pack), "raw", getPackageName());
                if (res != 0) {
                    android.media.MediaPlayer mp = android.media.MediaPlayer.create(this, res);
                    if (mp != null) { mp.setOnCompletionListener(m -> m.release()); mp.start(); }
                }
            });
            gSound.addView(row);
        }
        root.addView(gSound);
        TextView credit = new TextView(this);
        credit.setText("Keyboard sounds from Mechvibes (https://mechvibes.com)");
        credit.setTextSize(12.5f); credit.setTextColor(0xFF8E8E93); credit.setTypeface(inter);
        credit.setPadding((int) dp(4), (int) dp(8), 0, 0);
        root.addView(credit);
    }

    // ---------- Choose Language page (world languages, same UI design) ----------
    private void buildLanguages(LinearLayout root, Typeface inter, SharedPreferences prefs) {
        TextView back = new TextView(this);
        back.setText("\u2039 Settings"); back.setTextSize(16); back.setTextColor(0xFF007AFF);
        back.setTypeface(inter); back.setPadding(0, (int) dp(10), 0, (int) dp(6));
        back.setOnClickListener(v -> showPage(1, true));
        root.addView(back);
        TextView head = new TextView(this);
        head.setText("Choose Language"); head.setTextSize(24); head.setTextColor(Color.BLACK);
        head.setTypeface(inter, Typeface.BOLD);
        root.addView(head);
        TextView hs = new TextView(this);
        hs.setText("English is the default. Tap a language to use it now; switch adds it to the globe / spacebar-swipe cycle.");
        hs.setTextSize(14); hs.setTextColor(0xFF6B6B70); hs.setTypeface(inter);
        hs.setPadding(0, (int) dp(2), 0, (int) dp(10));
        root.addView(hs);
        EditText search = new EditText(this);
        search.setHint("Search languages\u2026"); search.setTextSize(16); search.setTypeface(inter);
        search.setSingleLine(true);
        search.setBackground(glassCard(16)); elevate(search, 6);
        search.setPadding((int) dp(16), (int) dp(12), (int) dp(16), (int) dp(12));
        root.addView(search);
        final LinearLayout listHolder = new LinearLayout(this);
        listHolder.setOrientation(LinearLayout.VERTICAL);
        root.addView(listHolder);
        final String[] query = {""};
        langRefresh = () -> {
            int scrollY = scrollRef == null ? 0 : scrollRef.getScrollY();
            listHolder.removeAllViews();
            java.util.List<String> enabled = Languages.enabled(prefs);
            String current = Languages.current(prefs);
            listHolder.addView(sectionHead(inter, "Languages \u00b7 " + Languages.ALL.length));
            LinearLayout card = groupCard();
            boolean first = true;
            for (Languages.Lang lang : Languages.ALL) {
                String q = query[0].toLowerCase(java.util.Locale.ROOT);
                if (!q.isEmpty() && !lang.name.toLowerCase(java.util.Locale.ROOT).contains(q)
                        && !lang.nativeName.toLowerCase(java.util.Locale.ROOT).contains(q)
                        && !lang.code.contains(q)) continue;
                if (!first) addSep(card);
                first = false;
                boolean isCurrent = lang.code.equals(current);
                String sub = lang.nativeName + " \u00b7 " + lang.note
                        + (lang.code.equals("en") ? " \u00b7 Default" : "")
                        + (isCurrent ? " \u00b7 In use" : "");
                LinearLayout row = settingRow(inter, lang.name, sub);
                // Dictionary pack download option where a pack exists.
                if (lang.dictUrl != null) {
                    TextView dl = new TextView(this);
                    boolean have = Languages.dictDownloaded(this, lang.code);
                    dl.setText(have ? "\u2713 Pack" : "Download");
                    dl.setTextSize(12.5f); dl.setTypeface(inter, Typeface.BOLD);
                    dl.setTextColor(have ? 0xFF34C759 : 0xFF007AFF);
                    dl.setPadding((int) dp(8), (int) dp(6), (int) dp(8), (int) dp(6));
                    if (!have) dl.setOnClickListener(v -> {
                        dl.setText("Downloading\u2026"); dl.setEnabled(false);
                        new Thread(() -> {
                            boolean ok = Languages.downloadDict(this, lang);
                            runOnUiThread(() -> {
                                if (ok) Languages.clearDictCache();
                                Toast.makeText(this, ok
                                        ? lang.name + " dictionary downloaded"
                                        : "Download failed \u2014 check internet",
                                        Toast.LENGTH_SHORT).show();
                                if (langRefresh != null) langRefresh.run();
                            });
                        }).start();
                    });
                    row.addView(dl);
                }
                Switch sw = iosSwitch(enabled.contains(lang.code));
                sw.setOnCheckedChangeListener((v, c) -> {
                    java.util.List<String> en = Languages.enabled(prefs);
                    if (c) { if (!en.contains(lang.code)) en.add(lang.code); }
                    else {
                        if (en.size() <= 1) {
                            v.setChecked(true);
                            Toast.makeText(this, "At least one language must stay on",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }
                        en.remove(lang.code);
                    }
                    Languages.saveEnabled(prefs, en);
                    if (!en.contains(Languages.current(prefs)))
                        Languages.setCurrent(prefs, en.contains("en") ? "en" : en.get(0));
                    updateLangUi();
                    if (langRefresh != null) langRefresh.run();
                });
                row.addView(sw);
                row.setOnClickListener(v -> {
                    java.util.List<String> en = Languages.enabled(prefs);
                    if (!en.contains(lang.code)) { en.add(lang.code); Languages.saveEnabled(prefs, en); }
                    Languages.setCurrent(prefs, lang.code);
                    updateLangUi();
                    Toast.makeText(this, lang.name + " selected \u2014 globe key cycles languages",
                            Toast.LENGTH_SHORT).show();
                    if (langRefresh != null) langRefresh.run();
                });
                card.addView(row);
            }
            if (first) {
                LinearLayout row = settingRow(inter, "No language found", "Try another search");
                card.addView(row);
            }
            listHolder.addView(card);
            TextView credit = new TextView(this);
            credit.setText("Dictionary packs: FrequencyWords wordlists (free, MIT) \u2014 downloaded only when you tap Download.");
            credit.setTextSize(12.5f); credit.setTextColor(0xFF8E8E93); credit.setTypeface(inter);
            credit.setPadding((int) dp(4), (int) dp(8), 0, 0);
            listHolder.addView(credit);
            if (scrollRef != null) scrollRef.post(() -> scrollRef.scrollTo(0, scrollY));
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                query[0] = s.toString().trim();
                if (langRefresh != null) langRefresh.run();
            }
            public void afterTextChanged(android.text.Editable s) {}
        });
        langRefresh.run();
    }

    private void buildSettings(LinearLayout root, Typeface inter, SharedPreferences prefs) {
        TextView head = new TextView(this);
        head.setText("Keyboard Settings"); head.setTextSize(24); head.setTextColor(Color.BLACK);
        head.setTypeface(inter, Typeface.BOLD);
        head.setPadding(0, (int) dp(28), 0, (int) dp(2));
        root.addView(head);
        TextView hs = new TextView(this);
        hs.setText("Settings \u203a General \u203a Keyboard");
        hs.setTextSize(14); hs.setTextColor(0xFF6B6B70); hs.setTypeface(inter);
        root.addView(hs);

        root.addView(sectionHead(inter, "Keyboards"));
        LinearLayout g1 = groupCard();
        LinearLayout langBtn = settingRow(inter, "Choose Language", "");
        langSubRef = (TextView) ((LinearLayout) langBtn.getChildAt(0)).getChildAt(1);
        TextView langChev = new TextView(this);
        langChev.setText("\u203a"); langChev.setTextSize(22); langChev.setTextColor(0xFFC7C7CC);
        langChev.setTypeface(inter, Typeface.BOLD);
        langChev.setPadding((int) dp(6), 0, (int) dp(4), 0);
        langBtn.addView(langChev);
        langBtn.setOnClickListener(v -> showPage(4, true));
        g1.addView(langBtn);
        langEnSwitch = addToggle(g1, inter, prefs, "English", "Default language", "langEnglish", true, true);
        langBnSwitch = addToggle(g1, inter, prefs, "\u09ac\u09be\u0982\u09b2\u09be (Avro)", "Type English letters, get Bangla", "langBangla", true, true);
        root.addView(g1);
        updateLangUi();

        root.addView(sectionHead(inter, "Appearance"));
        LinearLayout gApp = groupCard();
        LinearLayout appWrap = new LinearLayout(this);
        appWrap.setOrientation(LinearLayout.VERTICAL);
        appWrap.setPadding((int) dp(16), (int) dp(12), (int) dp(16), (int) dp(14));
        TextView appLabel = new TextView(this);
        appLabel.setText("Keyboard Appearance"); appLabel.setTextSize(16);
        appLabel.setTextColor(Color.BLACK); appLabel.setTypeface(inter);
        appLabel.setPadding(0, 0, 0, (int) dp(3));
        appWrap.addView(appLabel);
        TextView appSub = new TextView(this);
        appSub.setText("Light, Dark, or follow your phone (System). Applies to the iOS Auto theme \u2014 picking one switches to it; custom themes keep their own colours.");
        appSub.setTextSize(12.5f); appSub.setTextColor(0xFF8E8E93); appSub.setTypeface(inter);
        appSub.setPadding(0, 0, 0, (int) dp(9));
        appWrap.addView(appSub);
        appWrap.addView(segmented(inter, new String[]{"Light", "Dark", "System"},
                prefs.getInt("appearance", 2),
                idx -> prefs.edit().putInt("appearance", idx).putInt("theme", 0).apply()));
        gApp.addView(appWrap);
        root.addView(gApp);

        root.addView(sectionHead(inter, "All Keyboards"));
        LinearLayout g2 = groupCard();
        addToggle(g2, inter, prefs, "Auto-Capitalization", null, "autoCap", true, false);
        addToggle(g2, inter, prefs, "Spelling Suggestions", "Correct spelling shown above, tap to use \u2014 never auto-changed", "autoCorrect", true, true);
        addToggle(g2, inter, prefs, "Predictive", "Learn your words and suggest the next word", "predictive", true, true);
        addToggle(g2, inter, prefs, "Smart Punctuation", "\u201cquotes\u201d, dashes, ellipsis", "smartPunct", true, true);
        addToggle(g2, inter, prefs, "Character Preview", "Big letter popup on key press", "charPreview", true, true);
        addToggle(g2, inter, prefs, "Enable Caps Lock", "Double-tap shift for CAPS LOCK", "capsLock", true, true);
        addToggle(g2, inter, prefs, "\u201c.\u201d Shortcut", "Double-tap space for a period", "dotShortcut", true, true);
        addToggle(g2, inter, prefs, "Slide to Type", "Basic swipe trace across letters", "slideType", false, true);
        addToggle(g2, inter, prefs, "Enable Dictation", "Mic button \u00b7 live voice typing at cursor", "dictation", true, true);
        // One-handed segmented: glass bubble slides Off/Left/Right (like bottom nav)
        LinearLayout ohWrap = new LinearLayout(this);
        ohWrap.setOrientation(LinearLayout.VERTICAL);
        ohWrap.setPadding((int) dp(16), (int) dp(12), (int) dp(16), (int) dp(14));
        TextView ohLabel = new TextView(this);
        ohLabel.setText("One-Handed Keyboard"); ohLabel.setTextSize(16);
        ohLabel.setTextColor(Color.BLACK); ohLabel.setTypeface(inter);
        ohLabel.setPadding(0, 0, 0, (int) dp(9));
        ohWrap.addView(ohLabel);
        ohWrap.addView(segmented(inter, new String[]{"Off", "Left", "Right"},
                prefs.getInt("oneHanded", 0),
                idx -> prefs.edit().putInt("oneHanded", idx).apply()));
        g2.addView(ohWrap);
        addSlider(g2, inter, prefs, "Key Height", "keyHeight", 100, 80, 125, "%");
        root.addView(g2);

        root.addView(sectionHead(inter, "Sound & Haptics"));
        LinearLayout g3 = groupCard();
        addToggle(g3, inter, prefs, "Keyboard Clicks", "tak tak sound", "sound", true, false);
        addSlider(g3, inter, prefs, "Click Volume", "soundVol", 85, 0, 100, "%");
        // Sounds button: opens the separate Sounds page (same UI design)
        addSep(g3);
        int curPack = Math.max(1, Math.min(20, prefs.getInt("soundPack", 4)));
        LinearLayout soundsBtn = settingRow(inter, "Sounds", Sounds.NAMES[curPack - 1]);
        soundsSubRef = (TextView) ((LinearLayout) soundsBtn.getChildAt(0)).getChildAt(1);
        TextView soundsChev = new TextView(this);
        soundsChev.setText("\u203a"); soundsChev.setTextSize(22); soundsChev.setTextColor(0xFFC7C7CC);
        soundsChev.setTypeface(inter, Typeface.BOLD);
        soundsChev.setPadding((int) dp(6), 0, (int) dp(4), 0);
        soundsBtn.addView(soundsChev);
        soundsBtn.setOnClickListener(v -> showPage(3, true));
        g3.addView(soundsBtn);
        addToggle(g3, inter, prefs, "Haptic", "Light vibration on key press", "haptic", true, true);
        addSlider(g3, inter, prefs, "Haptic Intensity", "hapticIntensity", 40, 0, 100, "%");
        root.addView(g3);

        root.addView(sectionHead(inter, "Text Replacement"));
        LinearLayout g4 = groupCard();
        final LinearLayout replList = new LinearLayout(this);
        replList.setOrientation(LinearLayout.VERTICAL);
        g4.addView(replList);
        Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            replList.removeAllViews();
            String raw = prefs.getString("replacements", "");
            boolean any = false;
            for (String line : raw.split("\n")) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                any = true;
                final String shortcut = line.substring(0, t);
                LinearLayout row = settingRow(inter, shortcut, line.substring(t + 1));
                Button del = new Button(this);
                del.setText("\u2715"); del.setTextSize(14); del.setTextColor(0xFFFF3B30);
                del.setBackground(null); del.setMinWidth(0); del.setMinimumWidth(0);
                del.setOnClickListener(v -> {
                    StringBuilder sb = new StringBuilder();
                    for (String l2 : prefs.getString("replacements", "").split("\n")) {
                        int t2 = l2.indexOf('\t');
                        if (t2 > 0 && !l2.substring(0, t2).equals(shortcut)) sb.append(l2).append("\n");
                    }
                    prefs.edit().putString("replacements", sb.toString()).apply();
                    refresh[0].run();
                });
                row.addView(del); replList.addView(row); addSep(replList);
            }
            if (!any) {
                LinearLayout row = settingRow(inter, "No shortcuts yet", "e.g. omw \u2192 On my way!");
                replList.addView(row); addSep(replList);
            }
        };
        refresh[0].run();
        LinearLayout addRow = new LinearLayout(this);
        addRow.setOrientation(LinearLayout.HORIZONTAL); addRow.setGravity(Gravity.CENTER_VERTICAL);
        addRow.setPadding((int) dp(12), (int) dp(8), (int) dp(12), (int) dp(8));
        EditText scIn = new EditText(this); scIn.setHint("Shortcut"); scIn.setTextSize(15); scIn.setTypeface(inter);
        scIn.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        EditText phIn = new EditText(this); phIn.setHint("Phrase"); phIn.setTextSize(15); phIn.setTypeface(inter);
        phIn.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.6f));
        Button add = new Button(this); add.setText("Add"); add.setAllCaps(false);
        add.setTextColor(Color.WHITE); add.setTypeface(inter, Typeface.BOLD);
        add.setBackground(rounded(0xFF007AFF, 9));
        add.setOnClickListener(v -> {
            String sc = scIn.getText().toString().trim(), ph = phIn.getText().toString().trim();
            if (sc.isEmpty() || ph.isEmpty() || sc.contains(" ") || sc.contains("\t")) {
                Toast.makeText(this, "Shortcut = one word, phrase required", Toast.LENGTH_SHORT).show(); return;
            }
            String raw = prefs.getString("replacements", "");
            StringBuilder sb = new StringBuilder();
            for (String l2 : raw.split("\n")) {
                int t2 = l2.indexOf('\t');
                if (t2 > 0 && !l2.substring(0, t2).equals(sc)) sb.append(l2).append("\n");
            }
            sb.append(sc).append("\t").append(ph).append("\n");
            prefs.edit().putString("replacements", sb.toString()).apply();
            scIn.setText(""); phIn.setText(""); refresh[0].run();
            Toast.makeText(this, "Saved: " + sc + " \u2192 " + ph, Toast.LENGTH_SHORT).show();
        });
        addRow.addView(scIn); addRow.addView(phIn); addRow.addView(add);
        g4.addView(addRow);
        root.addView(g4);

        root.addView(sectionHead(inter, "Reset"));
        LinearLayout g5 = groupCard();
        LinearLayout resetRow = settingRow(inter, "Reset Keyboard Dictionary", "Clears learned words and next-word predictions");
        TextView chev = new TextView(this); chev.setText("\u203a"); chev.setTextSize(20);
        chev.setTextColor(0xFFC7C7CC); resetRow.addView(chev);
        resetRow.setOnClickListener(v -> new android.app.AlertDialog.Builder(this)
            .setTitle("Reset Keyboard Dictionary?")
            .setMessage("Learned words and next-word predictions (English, Banglish and Bangla) will be cleared.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset", (d, w) -> {
                // Clear every learned store; version bump makes the
                // keyboard service drop its in-memory cache too.
                prefs.edit().remove("learned").remove("learnedBn")
                        .remove("bigrams").remove("bigramsBn")
                        .putInt("learnedVersion", prefs.getInt("learnedVersion", 0) + 1)
                        .apply();
                Toast.makeText(this, "Dictionary reset", Toast.LENGTH_SHORT).show();
            }).show());
        g5.addView(resetRow);
        root.addView(g5);
    }

    private LinearLayout stepCard(Typeface inter, String num, String head, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(glassCard(20)); elevate(card, 7);
        card.setPadding((int) dp(16), (int) dp(14), (int) dp(16), (int) dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) dp(16); card.setLayoutParams(lp);
        TextView h = new TextView(this);
        h.setText(num + ".  " + head); h.setTextSize(17);
        h.setTextColor(Color.BLACK); h.setTypeface(inter, Typeface.BOLD);
        card.addView(h);
        TextView t = new TextView(this);
        t.setText(body); t.setTextSize(14); t.setTextColor(0xFF3A3A3C); t.setTypeface(inter);
        t.setPadding(0, (int) dp(4), 0, 0);
        card.addView(t);
        return card;
    }

    private Button button(Typeface inter, String text, int bg, int fg) {
        Button btn = new Button(this);
        btn.setText(text); btn.setTextSize(16); btn.setTextColor(fg);
        btn.setTypeface(inter, Typeface.BOLD); btn.setAllCaps(false);
        if (glassUI && bg == 0xFF007AFF) {
            GradientDrawable gg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0xE63DA2FF, 0xCC007AFF});
            gg.setCornerRadius(dp(18)); gg.setStroke((int) Math.max(1, dp(1)), 0x99FFFFFF);
            btn.setBackground(gg);
        } else if (glassUI) btn.setBackground(glassCard(18));
        else btn.setBackground(rounded(bg, 14));
        elevate(btn, 8); pressAnim(btn);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, (int) dp(52));
        lp.topMargin = (int) dp(10); btn.setLayoutParams(lp);
        return btn;
    }

    private LinearLayout toggleRow(Typeface inter, String label, SharedPreferences prefs, String key) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(glassCard(18)); elevate(row, 6);
        row.setPadding((int) dp(16), (int) dp(8), (int) dp(10), (int) dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = (int) dp(12); row.setLayoutParams(lp);
        TextView t = new TextView(this);
        t.setText(label); t.setTextSize(16); t.setTextColor(Color.BLACK); t.setTypeface(inter);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(t);
        Switch sw = iosSwitch(prefs.getBoolean(key, true));
        sw.setOnCheckedChangeListener((v, checked) -> prefs.edit().putBoolean(key, checked).apply());
        row.addView(sw);
        return row;
    }

    private void styleCell(LinearLayout cell, boolean sel, Themes.Theme t) {
        GradientDrawable g = glassCard(18);
        g.setStroke((int) dp(sel ? 3 : 1), sel ? (t.accent | 0xFF000000) : (glassUI ? 0xB3FFFFFF : 0xFFE5E5EA));
        cell.setBackground(g); elevate(cell, sel ? 10 : 5);
    }

    // Mini keyboard preview drawn in the theme's own colours
    private class ThemePreview extends View {
        private final Themes.Theme t;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        ThemePreview(Themes.Theme t) { super(MainActivity.this); this.t = t; }
        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = dp(12);
            Path clip = new Path();
            clip.addRoundRect(new RectF(0, 0, w, h), r, r, Path.Direction.CW);
            cv.save(); cv.clipPath(clip);
            p.setShader(new LinearGradient(0, 0, 0, h, t.bgTop, t.bgBottom, Shader.TileMode.CLAMP));
            cv.drawRect(0, 0, w, h, p); p.setShader(null);
            float pad = dp(7), gap = dp(4);
            float stripH = dp(12);
            float rowH = (h - stripH - pad - gap * 3) / 4f;
            int[] counts = {10, 9, 9, 5};
            for (int row = 0; row < 4; row++) {
                float y = stripH + row * (rowH + gap);
                int n = counts[row];
                float kw = (w - pad * 2 - gap * (n - 1)) / n;
                float x = pad + (row == 1 ? kw / 2 : 0);
                for (int i = 0; i < n; i++) {
                    boolean special = (row == 2 && (i == 0 || i == n - 1)) || (row == 3 && i != 2);
                    boolean accentKey = (row == 3 && i == n - 1);
                    p.setColor(accentKey ? t.accent : special ? t.special : t.key);
                    float thisW = (row == 3 && i == 2) ? kw * 2.2f : kw;
                    cv.drawRoundRect(x, y, x + thisW, y + rowH, dp(t.glass ? 5 : 3), dp(t.glass ? 5 : 3), p);
                    if (t.glass) { // specular sheen + rim
                        p.setShader(new LinearGradient(0, y, 0, y + rowH, 0x8CFFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
                        cv.drawRoundRect(x, y, x + thisW, y + rowH, dp(5), dp(5), p); p.setShader(null);
                        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(0.8f));
                        p.setColor(0xFFFFFFFF); p.setAlpha(160);
                        cv.drawRoundRect(x, y, x + thisW, y + rowH, dp(5), dp(5), p);
                        p.setStyle(Paint.Style.FILL); p.setAlpha(255);
                    }
                    // tiny letter dot
                    p.setColor(t.text); p.setAlpha(150);
                    cv.drawCircle(x + thisW / 2, y + rowH / 2, dp(1.6f), p);
                    p.setAlpha(255);
                    x += thisW + gap;
                    if (x > w - pad) break;
                }
            }
            cv.restore();
        }
    }
}
