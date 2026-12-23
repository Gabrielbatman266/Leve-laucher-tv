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
    static volatile boolean visible;
    private static long lastAuto;
    static final VgAutoGuard GUARD = new VgAutoGuard();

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
        big.setOnClickListener(v -> {
            GUARD.manual();
            VgMode.clearAutoCalm();
            open();
        });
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
        visible = true;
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
        long nowT = SystemClock.uptimeMillis();
        GUARD.returned(nowT);
        if (!GUARD.autoAllowed(nowT)) {
            VgMode.autoCalm();   // na dúvida, o ajudante para de clicar
            info.setText("O YouCine está fechando sozinho. Aperte OK para abrir,\nou espere 2 minutos que ele tenta de novo.");
            ui.removeCallbacks(countdown);
            left = COUNT;
            ui.postDelayed(countdown, VgAutoGuard.PAUSE);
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
        visible = false;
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
                GUARD.launched(lastAuto);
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
            info.setText("Abrindo o YouCine… pode demorar um pouco.");
            // continua nesta tela depois de 1 min (não abriu): tenta de novo
            left = 0;
            ui.postDelayed(countdown, 60000);
        }
    }

    // ---------------- Opções (sair, ensinar, ajudante)

    private void options() {
        ui.removeCallbacks(countdown);
        final List<String> o = new ArrayList<>();
        o.add("Continuar no modo VG");
        o.add("Ensinar onde fica o Melhores Momentos");
        o.add("Escolher qual app abre");
        o.add(VgMode.calm(this) ? "Modo calmo: LIGADO (só abre o app)" : "Modo calmo: desligado");
        o.add(VgMode.curtain(this) ? "Faixa do ajudante: LIGADA" : "Faixa do ajudante: desligada");
        o.add("O que o ajudante fez");
        final boolean hasSteps = !VgMode.steps(this).isEmpty();
        if (hasSteps) o.add("Esquecer o caminho ensinado");
        if (!VgBot.serviceOn()) o.add("Ligar o ajudante (acessibilidade)");
        o.add("Atualizar o Leve Launcher (tem 1.0." + Updater.installedVersion(this) + ")");
        o.add("Sair do modo VG");
        dialogOpen = true;
        AlertDialog d = new AlertDialog.Builder(this, R.style.LeveDialog)
                .setTitle("Modo VG")
                .setItems(o.toArray(new String[0]), (dd, which) -> {
                    String c = o.get(which);
                    if (c.startsWith("Ensinar")) teach();
                    else if (c.startsWith("Escolher")) chooseApp();
                    else if (c.startsWith("Faixa")) {
                        VgMode.setCurtain(this, !VgMode.curtain(this));
                        Toast.makeText(this, VgMode.curtain(this) ? "Faixa ligada." : "Faixa desligada.", Toast.LENGTH_SHORT).show();
                    } else if (c.startsWith("Atualizar")) new Updater(this).check();
                    else if (c.startsWith("Modo calmo")) {
                        boolean on = !VgMode.calm(this);
                        VgMode.setCalm(this, on);
                        Toast.makeText(this, on ? "Modo calmo ligado: ele só abre o app." : "Modo calmo desligado: ele leva até os canais.", Toast.LENGTH_LONG).show();
                    } else if (c.startsWith("O que")) {
                        dialogOpen = true;
                        new AlertDialog.Builder(this, R.style.LeveDialog)
                                .setTitle("O que o ajudante fez")
                                .setMessage(VgBot.history())
                                .setPositiveButton("OK", null)
                                .setOnDismissListener(x -> dialogOpen = false)
                                .show();
                    }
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

    /** Lista todos os apps: serve quando há mais de um YouCine ou o nome é diferente. */
    private void chooseApp() {
        android.content.pm.PackageManager pm = getPackageManager();
        final java.util.TreeMap<String, String> apps = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String cat : new String[]{android.content.Intent.CATEGORY_LAUNCHER, android.content.Intent.CATEGORY_LEANBACK_LAUNCHER}) {
            try {
                for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(
                        new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(cat), 0)) {
                    String pk = ri.activityInfo.packageName;
                    if (pk.equals(getPackageName()) || apps.containsValue(pk)) continue;
                    String l = String.valueOf(ri.loadLabel(pm));
                    apps.put(apps.containsKey(l) ? l + " (" + pk + ")" : l, pk);
                }
            } catch (Exception ignored) {
            }
        }
        final List<String> names = new ArrayList<>(apps.keySet());
        names.add(0, "Achar sozinho");
        dialogOpen = true;
        new AlertDialog.Builder(this, R.style.LeveDialog)
                .setTitle("Qual app o VG abre?")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    VgMode.choose(this, w == 0 ? "" : apps.get(names.get(w)));
                    GUARD.manual();
                    info.setText("Vai abrir: " + names.get(w));
                })
                .setOnDismissListener(x -> dialogOpen = false)
                .show();
    }

    private void teach() {
        if (!VgBot.serviceOn()) {
            Toast.makeText(this, "Ligue o ajudante primeiro (Opções → Ligar o ajudante).", Toast.LENGTH_LONG).show();
            return;
        }
        VgBot.startTeaching();
        teachStartedAt = SystemClock.uptimeMillis();
        Toast.makeText(this, "Vou abrir o YouCine. Vá até o Melhores Momentos e aperte OK em cima dele.",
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
