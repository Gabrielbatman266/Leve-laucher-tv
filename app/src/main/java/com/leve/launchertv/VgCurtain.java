package com.leve.launchertv;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Tela por cima do YouCine enquanto o ajudante vai até os canais. Não pega foco nem toque
 * (o ajudante continua enxergando e clicando no YouCine embaixo); as teclas são seguradas pelo serviço.
 */
final class VgCurtain {

    private static LinearLayout view;
    private static AccessibilityService owner;

    private VgCurtain() {
    }

    static boolean up() {
        return view != null;
    }

    static void set(AccessibilityService s, boolean show) {
        if (!show || Build.VERSION.SDK_INT < 22) {
            hide();
            return;
        }
        if (view != null) return;
        LinearLayout l = new LinearLayout(s);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setBackgroundColor(Color.BLACK);
        TextView t = new TextView(s);
        t.setText("Abrindo os canais…");
        t.setTextColor(Color.WHITE);
        t.setTextSize(40);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        TextView d = new TextView(s);
        d.setText("Aguarde, não precisa apertar nada.");
        d.setTextColor(0xFFBDBDBD);
        d.setTextSize(22);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, 24, 0, 0);
        l.addView(d);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.OPAQUE);
        try {
            ((WindowManager) s.getSystemService(AccessibilityService.WINDOW_SERVICE)).addView(l, p);
            view = l;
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

    /** Com a cortina, só passam volume, liga/desliga e Home. */
    static boolean holds(KeyEvent e) {
        if (view == null || e.getAction() != KeyEvent.ACTION_DOWN) return false;
        int k = e.getKeyCode();
        return k != KeyEvent.KEYCODE_VOLUME_UP && k != KeyEvent.KEYCODE_VOLUME_DOWN && k != KeyEvent.KEYCODE_VOLUME_MUTE
                && k != KeyEvent.KEYCODE_POWER && k != KeyEvent.KEYCODE_HOME && k != KeyEvent.KEYCODE_SLEEP && k != KeyEvent.KEYCODE_WAKEUP;
    }
}
