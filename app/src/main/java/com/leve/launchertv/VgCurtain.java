package com.leve.launchertv;

import android.accessibilityservice.AccessibilityService;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

/**
 * Faixa pequena embaixo da tela dizendo o que o ajudante está fazendo. Não cobre o YouCine, não pega
 * foco, toque nem tecla (a antiga tela preta inteira deixava o ajudante cego e podia prender a TV).
 */
final class VgCurtain {

    private static TextView view;
    private static AccessibilityService owner;

    private VgCurtain() {
    }

    static void set(AccessibilityService s, String text) {
        if (text == null || Build.VERSION.SDK_INT < 22) {
            hide();
            return;
        }
        if (view != null) {
            if (!text.contentEquals(view.getText())) view.setText(text);
            return;
        }
        TextView t = new TextView(s);
        t.setText(text);
        t.setTextColor(0xFFFFFFFF);
        t.setBackgroundColor(0xDD000000);
        t.setTextSize(18);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(5);
        t.setPadding(32, 14, 32, 14);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.BOTTOM;
        try {
            ((WindowManager) s.getSystemService(AccessibilityService.WINDOW_SERVICE)).addView(t, p);
            view = t;
            owner = s;
        } catch (Throwable e) {
            LeveApp.log("VgCurtain.show", e);
        }
    }

    static void hide() {
        if (view == null) return;
        try {
            ((WindowManager) owner.getSystemService(AccessibilityService.WINDOW_SERVICE)).removeViewImmediate(view);
        } catch (Throwable ignored) {
        }
        view = null;
        owner = null;
    }
}
