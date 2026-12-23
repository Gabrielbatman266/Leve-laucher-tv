package com.leve.launchertv;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Ajudante do modo VG. Mora no serviço de acessibilidade (Leve Mouse): a cada 1,5 s olha a tela,
 * pergunta ao VgBrain o que fazer (abrir o YouCine, fechar propaganda, clicar em Canais…) e faz.
 * Com o modo VG desligado não faz nada (só confere a cada 10 s se foi ligado).
 */
final class VgBot {

    private static final long TICK_ON = 1500, TICK_OFF = 10000;
    private static final int MAX_NODES = 600;

    private static final Handler h = new Handler(Looper.getMainLooper());
    private static AccessibilityService svc;
    private static VgBrain brain;
    private static boolean running;

    // ensinar o caminho: grava os cliques da pessoa no YouCine
    private static boolean teaching;
    private static long teachUntil;
    private static final List<VgBrain.Step> taught = new ArrayList<>();

    private VgBot() {
    }

    static String status() {
        VgBrain b = brain;
        return b == null ? "" : b.status;
    }

    private static final java.util.ArrayDeque<String> LOG = new java.util.ArrayDeque<>();

    private static VgCurtainPolicy curtain = new VgCurtainPolicy();
    private static String actPkg = "", actCls = "";
    private static String lastWhy = "", lastScreen = "";

    /** Guarda os nomes que apareceram na última tela do YouCine (para achar o botão certo). */
    private static synchronized void remember(VgBrain.Screen s) {
        StringBuilder b = new StringBuilder(s.pkg).append(" [").append(s.nodes.size()).append(" itens] ");
        int k = 0;
        for (VgBrain.Node n : s.nodes) {
            String l = n.label();
            if (!n.visible || l.isEmpty()) continue;
            if (k++ > 0) b.append(" | ");
            b.append(l.length() > 28 ? l.substring(0, 28) : l);
            if (k >= 25) break;
        }
        if (k == 0) b.append("(nenhum texto)");
        // itens só de imagem: nome interno e lugar na tela (em %)
        k = 0;
        for (VgBrain.Node n : s.nodes) {
            if (!n.visible || !n.label().isEmpty() || !(n.clickable || n.focusable) || s.width <= 0 || s.height <= 0) continue;
            if (n.r - n.l > s.width * 0.95) continue;
            b.append(k == 0 ? "\nSó imagem: " : " | ").append(shortId(n.id)).append(' ')
                    .append(n.cx() * 100 / s.width).append(',').append(n.cy() * 100 / s.height);
            if (++k >= 20) break;
        }
        lastScreen = b.toString();
    }

    static synchronized void log(String what) {
        String t = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date());
        LOG.addFirst(t + "  " + what);
        while (LOG.size() > 20) LOG.removeLast();
    }

    /** As últimas coisas que o ajudante fez (para conferir se algo deu errado). */
    static synchronized String history() {
        if (LOG.isEmpty()) return "O ajudante ainda não fez nada.";
        StringBuilder sb = new StringBuilder();
        if (!lastScreen.isEmpty()) sb.append("Última tela do YouCine: ").append(lastScreen).append("\n\n");
        for (String l : LOG) sb.append(l).append('\n');
        return sb.toString();
    }

    static boolean teaching() {
        return teaching;
    }

    static void start(AccessibilityService s) {
        svc = s;
        if (running) return;
        running = true;
        h.postDelayed(tick, 3000);
    }

    static void stop(AccessibilityService s) {
        if (svc != s) return;
        VgCurtain.hide();
        svc = null;
        running = false;
        h.removeCallbacks(tick);
    }

    /** Recomeça do zero (ligou/desligou o VG, ensinou um caminho novo). */
    static void reset() {
        h.post(() -> {
            brain = null;
            curtain = new VgCurtainPolicy();
            VgCurtain.hide();
            if (running) {
                h.removeCallbacks(tick);
                h.postDelayed(tick, 500);
            }
        });
    }

    static boolean serviceOn() {
        return svc != null;
    }

    /** Liga a gravação: a pessoa abre o YouCine e clica no caminho até os canais. */
    static void startTeaching() {
        taught.clear();
        teaching = true;
        h.removeCallbacks(tick);
        h.postDelayed(tick, 500);
        teachUntil = SystemClock.uptimeMillis() + 180000;
    }

    /** Termina a gravação e devolve o que foi gravado (no máximo 3 cliques). */
    static List<VgBrain.Step> stopTeaching() {
        teaching = false;
        return new ArrayList<>(taught);
    }

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            h.removeCallbacks(this);
            if (!running || svc == null) return;
            long next = TICK_OFF;
            try {
                if (VgMode.isOn(svc) && !teaching) {
                    next = TICK_ON;
                    step();
                } else {
                    brain = null;
                    if (teaching && SystemClock.uptimeMillis() > teachUntil) teaching = false;
                    if (teaching) {
                        next = TICK_ON;
                        VgCurtain.set(svc, VgActivity.visible ? null
                                : "APRENDENDO: vá até o Melhores Momentos e aperte OK em cima dele, uma vez.");
                    } else {
                        VgCurtain.hide();
                    }
                }
            } catch (Throwable t) {
                VgCurtain.hide();
                LeveApp.log("VgBot.tick", t);
            }
            h.postDelayed(this, next);
        }
    };

    private static void step() {
        AccessibilityService s = svc;
        if (brain == null) {
            brain = new VgBrain(VgMode.youCinePkg(s));
            brain.calm = VgMode.calm(s);
            brain.channelsApp = VgMode.isChannelsApp(s);
            brain.setTaught(VgMode.steps(s));
        }
        List<AccessibilityNodeInfo> refs = new ArrayList<>();
        VgBrain.Screen screen = snapshot(s, refs);
        try {
            long now = SystemClock.uptimeMillis();
            VgBrain.Action a = brain.decide(screen, now);
            if (!a.why.equals(lastWhy) && !a.why.startsWith("calma")) {
                lastWhy = a.why;
                log((a.type == VgBrain.NONE ? "· " : "► ") + a.why);
            }
            if (brain.isYouCine(screen)) remember(screen);
            boolean strip = curtain.update(a, brain.isYouCine(screen), now) && VgMode.curtain(s);
            VgCurtain.set(s, !strip ? null : lastWhy.startsWith("não achei") || lastWhy.startsWith("cliquei")
                    ? "Ajudante: " + lastWhy + "\nMe ensine uma vez: Home → Opções → Ensinar onde fica o Melhores Momentos."
                    : "Ajudante: " + lastWhy);
            switch (a.type) {
                case VgBrain.LAUNCH:
                    VgMode.launchYouCine(s);
                    break;
                case VgBrain.BACK:
                    s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
                    break;
                case VgBrain.CLICK:
                    if (a.node >= 0 && a.node < refs.size()) {
                        click(s, refs.get(a.node), screen.nodes.get(a.node), brain.sameClickRepeats > 0);
                    }
                    break;
                case VgBrain.SCROLL:
                case VgBrain.SCROLL_BACK:
                    scroll(refs, screen, a.type == VgBrain.SCROLL);
                    break;
                default:
            }
        } finally {
            for (AccessibilityNodeInfo n : refs) {
                try {
                    n.recycle();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static AccessibilityNodeInfo appRoot(AccessibilityService s) {
        try {
            for (android.view.accessibility.AccessibilityWindowInfo w : s.getWindows()) {   // de cima para baixo
                if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) continue;
                AccessibilityNodeInfo r = w.getRoot();
                if (r != null && !s.getPackageName().contentEquals(String.valueOf(r.getPackageName()))) return r;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Foto da tela ativa (no máximo 400 itens, em largura). */
    private static VgBrain.Screen snapshot(AccessibilityService s, List<AccessibilityNodeInfo> refs) {
        VgBrain.Screen sc = new VgBrain.Screen();
        DisplayMetrics dm = s.getResources().getDisplayMetrics();
        sc.width = dm.widthPixels;
        sc.height = dm.heightPixels;
        AccessibilityNodeInfo root;
        try {
            root = s.getRootInActiveWindow();
        } catch (Throwable t) {
            root = null;
        }
        // a "tela ativa" veio vazia ou é a faixa do próprio Leve: pega a janela do app que está embaixo
        if (root == null || (s.getPackageName().contentEquals(String.valueOf(root.getPackageName())) && !VgActivity.visible)) {
            AccessibilityNodeInfo app = appRoot(s);
            if (app != null) root = app;
        }
        if (root == null) return sc;
        sc.pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
        sc.cls = root.getClassName() == null ? "" : root.getClassName().toString();
        if (sc.pkg.equals(actPkg)) sc.cls = actCls;   // nome da tela (Activity), melhor que o da view raiz
        try {
            android.media.AudioManager am = (android.media.AudioManager) s.getSystemService(android.content.Context.AUDIO_SERVICE);
            sc.audio = am != null && am.isMusicActive();
        } catch (Throwable ignored) {
        }
        sc.isHome = VgMode.isOtherHome(s, sc.pkg);
        List<Integer> parents = new ArrayList<>();
        refs.add(root);
        parents.add(-1);
        Rect r = new Rect();
        for (int i = 0; i < refs.size(); i++) {
            AccessibilityNodeInfo n = refs.get(i);
            VgBrain.Node v = new VgBrain.Node();
            CharSequence tx = n.getText(), d = n.getContentDescription(), c = n.getClassName();
            v.text = tx == null ? "" : tx.toString();
            v.desc = d == null ? "" : d.toString();
            String id = null;
            try {
                id = n.getViewIdResourceName();
            } catch (Throwable ignored) {
            }
            v.id = id == null ? "" : id;
            v.cls = c == null ? "" : c.toString();
            v.clickable = n.isClickable();
            v.focusable = n.isFocusable();
            v.selected = n.isSelected();
            v.focused = n.isFocused() || n.isAccessibilityFocused();
            v.checked = n.isChecked();
            v.visible = n.isVisibleToUser();
            n.getBoundsInScreen(r);
            v.l = r.left;
            v.t = r.top;
            v.r = r.right;
            v.b = r.bottom;
            v.parent = parents.get(i);
            sc.add(v);
            int cc = n.getChildCount();
            for (int k = 0; k < cc && refs.size() < MAX_NODES; k++) {
                AccessibilityNodeInfo ch = n.getChild(k);
                if (ch == null) continue;
                refs.add(ch);
                parents.add(i);
            }
        }
        // texto que está dentro de um pai clicável: o clique vale pelo pai
        for (int i = 0; i < sc.nodes.size(); i++) {
            VgBrain.Node v = sc.nodes.get(i);
            if (v.clickable || v.label().isEmpty()) continue;
            for (int p = v.parent, hops = 0; p >= 0 && hops < 3; p = sc.nodes.get(p).parent, hops++) {
                VgBrain.Node pn = sc.nodes.get(p);
                if (pn.clickable && pn.label().isEmpty()) {
                    v.clickable = true;
                    v.selected |= pn.selected;
                    v.checked |= pn.checked;
                    v.focused |= pn.focused;
                    break;
                }
            }
        }
        return sc;
    }

    /** Rola a maior lista vertical da tela. */
    private static void scroll(List<AccessibilityNodeInfo> refs, VgBrain.Screen sc, boolean down) {
        int best = -1;
        long area = 0;
        for (int i = 0; i < refs.size() && i < sc.nodes.size(); i++) {
            VgBrain.Node v = sc.nodes.get(i);
            if (!refs.get(i).isScrollable() || !v.visible || v.cls.contains("ViewPager") || v.cls.contains("Horizontal")) continue;
            long ar = (long) (v.r - v.l) * (v.b - v.t);
            if (ar >= area) { area = ar; best = i; }   // empate: a de dentro
        }
        if (best >= 0) refs.get(best).performAction(down
                ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
    }

    private static void click(AccessibilityService s, AccessibilityNodeInfo n, VgBrain.Node v, boolean tap) {
        boolean done = false;
        if (!tap) {
            AccessibilityNodeInfo target = n;
            for (int hops = 0; target != null && !target.isClickable() && hops < 4; hops++) {
                target = target.getParent();
            }
            if (target != null) {
                try {
                    target.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                    done = target.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                } catch (Throwable ignored) {
                }
            }
        }
        if (!done && Build.VERSION.SDK_INT >= 24) {
            // o clique de acessibilidade não pegou: toca na tela, no meio do botão
            Path p = new Path();
            p.moveTo(v.cx(), v.cy());
            GestureDescription g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0, 60)).build();
            try {
                s.dispatchGesture(g, null, null);
            } catch (Throwable ignored) {
            }
        }
    }

    // ---------------- o que a pessoa faz

    static void onEvent(AccessibilityService s, AccessibilityEvent e) {
        if (svc == null) svc = s;
        int t = e.getEventType();
        if (t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getPackageName() != null && e.getClassName() != null) {
            String c = e.getClassName().toString();
            if (c.contains("Activity") || !c.startsWith("android.")) {
                actPkg = e.getPackageName().toString();
                actCls = c.substring(c.lastIndexOf('.') + 1);
            }
        }
        if (t != AccessibilityEvent.TYPE_VIEW_CLICKED && t != AccessibilityEvent.TYPE_VIEW_SELECTED) return;
        if (!VgMode.isOn(s) && !teaching) return;
        CharSequence pkg = e.getPackageName();
        String yc = VgMode.youCinePkg(s);
        if (pkg == null || yc.isEmpty() || !pkg.toString().equals(yc)) return;
        String label = labelOf(e);
        if (teaching) {
            if (t == AccessibilityEvent.TYPE_VIEW_CLICKED) learn(s, e.getSource(), label);
            return;
        }
        VgBrain b = brain;
        if (b != null && t == AccessibilityEvent.TYPE_VIEW_CLICKED) b.onUserClick(label, SystemClock.uptimeMillis());
    }

    static void onKey(KeyEvent e) {
        int k = e.getKeyCode();
        if (teaching && svc != null && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0
                && (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            // OK do controle: aprende o item que está com o foco (nem todo app de TV avisa o clique)
            AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            if (root != null && VgMode.youCinePkg(svc).contentEquals(String.valueOf(root.getPackageName()))) {
                learn(svc, root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT), "");
            }
        }
        VgBrain b = brain;
        if (b != null && e.getAction() == KeyEvent.ACTION_DOWN) b.onUserKey(SystemClock.uptimeMillis());
    }

    private static String labelOf(AccessibilityEvent e) {
        if (e.getText() != null && !e.getText().isEmpty() && e.getText().get(0) != null) {
            return e.getText().get(0).toString();
        }
        if (e.getContentDescription() != null) return e.getContentDescription().toString();
        AccessibilityNodeInfo src = e.getSource();
        if (src == null) return "";
        try {
            CharSequence d = src.getContentDescription();
            return d == null ? "" : d.toString();
        } finally {
            src.recycle();
        }
    }

    /** Aprende com UM clique/OK da pessoa no cartão (abas do menu, busca e avisos não contam). */
    private static void learn(AccessibilityService s, AccessibilityNodeInfo src, String label) {
        if (src == null || !teaching) return;
        try {
            String vid = src.getViewIdResourceName();
            CharSequence d = src.getContentDescription(), tx = src.getText();
            String text = tx != null && tx.length() > 0 ? tx.toString() : label.isEmpty() ? childText(src, 0) : label;
            String desc = d == null ? "" : d.toString();
            String n = VgBrain.norm(text.isEmpty() ? desc : text);
            if (VgBrain.isOtherTab(n) || VgBrain.isControl(n)) return;
            Rect r = new Rect();
            src.getBoundsInScreen(r);
            DisplayMetrics dm = s.getResources().getDisplayMetrics();
            float rx = r.centerX() / (float) Math.max(1, dm.widthPixels), ry = r.centerY() / (float) Math.max(1, dm.heightPixels);
            if (rx <= 0 || ry <= 0 || r.width() > dm.widthPixels * 0.95f) return;
            List<VgBrain.Step> one = new ArrayList<>();
            one.add(new VgBrain.Step(text, vid == null ? "" : vid, desc, rx, ry));
            teaching = false;
            VgMode.saveSteps(s, one);
            log("► aprendi o cartão: " + (n.isEmpty() ? "imagem sem nome" : n) + " em " + Math.round(rx * 100) + "%," + Math.round(ry * 100) + "% " + shortId(vid));
            h.post(() -> android.widget.Toast.makeText(s, "Aprendi! Agora entro sempre aqui sozinho.", android.widget.Toast.LENGTH_LONG).show());
        } catch (Throwable t) {
            LeveApp.log("VgBot.learn", t);
        }
    }

    private static String childText(AccessibilityNodeInfo n, int depth) {
        if (depth > 3) return "";
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            if (c.getText() != null && c.getText().length() > 0) return c.getText().toString();
            if (c.getContentDescription() != null && c.getContentDescription().length() > 0) return c.getContentDescription().toString();
            String t = childText(c, depth + 1);
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    private static String shortId(String id) {
        return id == null ? "" : id.substring(id.lastIndexOf('/') + 1);
    }
}
