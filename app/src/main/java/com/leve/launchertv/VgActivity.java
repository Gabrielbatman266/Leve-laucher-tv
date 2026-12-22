package com.leve.launchertv;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * Tela do modo VG: um botão só (YouCine), que abre sozinho em 3 segundos.
 * Não tem lista, não tem mover/ocultar app: o controle com defeito não consegue bagunçar nada.
 * Sair do VG só pelo botão "Opções" + confirmação (que começa no "Não").
 */
public class VgActivity extends Activity {

    private static final int COUNT = 3;
    private static final long NET_WAIT = 45000;
    private static long lastAuto;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private Button big;
    private TextView info, helper;
    private int left;
    private long waitingNetSince;
    private boolean dialogOpen;
    private long teachStartedAt;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);

        big = new Button(this);
        big.setText("▶   YouCine");
        big.setAllCaps(false);
        big.setTextColor(Color.WHITE);
        big.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44);
        big.setBackground(buttonBg(0xFFE53935, 0xFF8E1B18, 28));
        big.setPadding(dp(60), dp(28), dp(60), dp(28));
        big.setOnClickListener(v -> open());
        big.setOnLongClickListener(v -> true);   // segurar OK não faz nada
        col.addView(big, new LinearLayout.LayoutParams(dp(520), LinearLayout.LayoutParams.WRAP_CONTENT));

        info = new TextView(this);
        info.setTextColor(0xFFE0E0E0);
        info.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        info.setGravity(Gravity.CENTER);
        info.setPadding(0, dp(26), 0, 0);
        col.addView(info);

        helper = new TextView(this);
        helper.setTextColor(0xFF9E9E9E);
        helper.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        helper.setGravity(Gravity.CENTER);
        helper.setPadding(0, dp(12), 0, 0);
        col.addView(helper);

        root.addView(col, new FrameLayout.LayoutParams(-1, -1));

        Button opts = new Button(this);
        opts.setText("Opções");
        opts.setAllCaps(false);
        opts.setTextColor(0xFFBDBDBD);
        opts.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        opts.setBackground(buttonBg(0x22FFFFFF, 0x00000000, 12));
        opts.setOnClickListener(v -> options());
        opts.setOnLongClickListener(v -> true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        lp.setMargins(0, 0, dp(28), dp(22));
        root.addView(opts, lp);

        setContentView(root);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private static StateListDrawable buttonBg(int focus, int normal, int radius) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable f = new GradientDrawable();
        f.setColor(focus);
        f.setCornerRadius(radius * 3);
        f.setStroke(6, Color.WHITE);
        GradientDrawable n = new GradientDrawable();
        n.setColor(normal);
        n.setCornerRadius(radius * 3);
        s.addState(new int[]{android.R.attr.state_focused}, f);
        s.addState(new int[]{android.R.attr.state_pressed}, f);
        s.addState(new int[]{}, n);
        return s;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!VgMode.isOn(this)) {
            finish();
            return;
        }
        big.requestFocus();
        if (VgBot.teaching() && SystemClock.uptimeMillis() - teachStartedAt > 3000) finishTeaching();
        helper.setText(VgBot.serviceOn()
                ? "Ajudante ligado: ele entra sempre no YouCine Melhores Momentos (canais)."
                : "Ajudante desligado — Opções → Ligar o ajudante.");
        if (VgMode.youCinePkg(this).isEmpty()) {
            info.setText("O YouCine não está instalado nesta TV Box.");
            return;
        }
        if (VgBot.teaching()) {
            info.setText("Gravando o caminho…");
            return;
        }
        waitingNetSince = SystemClock.uptimeMillis();
        long since = SystemClock.uptimeMillis() - lastAuto;
        left = since < 8000 ? COUNT + (int) ((8000 - since) / 1000) : COUNT;
        ui.removeCallbacks(countdown);
        ui.post(countdown);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(countdown);
    }

    private final Runnable countdown = new Runnable() {
        @Override
        public void run() {
            if (dialogOpen) { ui.postDelayed(this, 1000); return; }
            boolean net = VgMode.online(VgActivity.this);
            if (!net && SystemClock.uptimeMillis() - waitingNetSince < NET_WAIT) {
                info.setText("Esperando a internet…");
                ui.postDelayed(this, 2000);
                return;
            }
            if (left <= 0) {
                lastAuto = SystemClock.uptimeMillis();
                open();
                return;
            }
            info.setText("Abrindo o YouCine em " + left + "…");
            left--;
            ui.postDelayed(this, 1000);
        }
    };

    private void open() {
        ui.removeCallbacks(countdown);
        if (!VgMode.launchYouCine(this)) {
            info.setText("O YouCine não está instalado nesta TV Box.");
        } else {
            info.setText("Abrindo o YouCine…");
        }
    }

    // ---------------- Opções (sair, ensinar, ajudante)

    private void options() {
        ui.removeCallbacks(countdown);
        final List<String> o = new ArrayList<>();
        o.add("Continuar no modo VG");
        o.add("Ensinar o caminho até os canais");
        final boolean hasSteps = !VgMode.steps(this).isEmpty();
        if (hasSteps) o.add("Esquecer o caminho ensinado");
        if (!VgBot.serviceOn()) o.add("Ligar o ajudante (acessibilidade)");
        o.add("Sair do modo VG");
        dialogOpen = true;
        AlertDialog d = new AlertDialog.Builder(this, R.style.LeveDialog)
                .setTitle("Modo VG")
                .setItems(o.toArray(new String[0]), (dd, which) -> {
                    String c = o.get(which);
                    if (c.startsWith("Ensinar")) teach();
                    else if (c.startsWith("Esquecer")) {
                        VgMode.saveSteps(this, new ArrayList<>());
                        Toast.makeText(this, "Caminho apagado.", Toast.LENGTH_SHORT).show();
                    } else if (c.startsWith("Ligar")) {
                        Shortcuts.open(this, Shortcuts.ACCESSIBILITY);
                    } else if (c.startsWith("Sair")) confirmExit();
                })
                .setOnDismissListener(x -> {
                    dialogOpen = false;
                    big.requestFocus();
                })
                .create();
        d.show();
    }

    private void confirmExit() {
        dialogOpen = true;
        AlertDialog d = new AlertDialog.Builder(this, R.style.LeveDialog)
                .setTitle("Sair do modo VG?")
                .setMessage("A TV volta a mostrar todos os apps.")
                .setNegativeButton("Não", null)
                .setPositiveButton("Sim, sair", (x, w) -> {
                    VgMode.setOn(this, false);
                    finish();
                })
                .setOnDismissListener(x -> dialogOpen = false)
                .create();
        d.setOnShowListener(x -> {
            View no = d.getButton(AlertDialog.BUTTON_NEGATIVE);
            if (no != null) no.requestFocus();   // começa no "Não"
        });
        d.show();
    }

    private void teach() {
        if (!VgBot.serviceOn()) {
            Toast.makeText(this, "Ligue o ajudante primeiro (Opções → Ligar o ajudante).", Toast.LENGTH_LONG).show();
            return;
        }
        VgBot.startTeaching();
        teachStartedAt = SystemClock.uptimeMillis();
        Toast.makeText(this, "Agora abra o YouCine e clique na aba de canais. Depois aperte Home.",
                Toast.LENGTH_LONG).show();
        open();
    }

    private void finishTeaching() {
        List<VgBrain.Step> s = VgBot.stopTeaching();
        if (s.isEmpty()) {
            Toast.makeText(this, "Nenhum clique gravado. Tente de novo em Opções.", Toast.LENGTH_LONG).show();
            return;
        }
        VgMode.saveSteps(this, s);
        StringBuilder sb = new StringBuilder();
        for (VgBrain.Step st : s) sb.append(sb.length() > 0 ? " → " : "").append(st.text.isEmpty() ? st.desc : st.text);
        Toast.makeText(this, "Caminho gravado: " + sb, Toast.LENGTH_LONG).show();
    }

    // ---------------- controle

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_MENU) return true;   // não sai daqui
        return super.onKeyDown(keyCode, e);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent e) {
        if (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_MENU) return true;
        return super.onKeyUp(keyCode, e);
    }

    @Override
    public void onBackPressed() {
        // de propósito: no modo VG o Voltar não sai desta tela
    }
}
