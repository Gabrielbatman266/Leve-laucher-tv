package com.leve.launchertv;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;

import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Treino e testes de estresse do Bot VG, do fácil (N1) ao impossível (N10).
 * Cada nível roda centenas de "TVs" diferentes (variações do YouCine e da pessoa).
 * Placar: app/build/stress/vg.tsv
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class VgBotStressTest {

    // ---------------------------------------------------------------- placar

    static final File OUT = new File(System.getProperty("user.dir"), "build/stress/vg.tsv");

    static synchronized void check(int level, String name, boolean ok, String detail) {
        OUT.getParentFile().mkdirs();
        try (FileWriter w = new FileWriter(OUT, true)) {
            w.write(level + "\t" + name + "\t" + (ok ? "PASS" : "FAIL") + "\t" + detail.replace('\t', ' ') + "\n");
        } catch (Exception ignored) {
        }
        System.out.println((ok ? "  ✔ " : "  ✘ ") + "N" + level + " " + name + " — " + detail);
    }

    static String longText(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append('a');
        return sb.toString();
    }

    static String pct(double v) {
        return String.format(Locale.ROOT, "%.1f%%", v * 100);
    }

    // ---------------------------------------------------------------- simulação

    interface User {
        void act(FakeYouCine y, VgBrain b, long t);
    }

    static final class Result {
        boolean reached;
        long reachedAt = -1;
        int interruptions;       // o bot mexeu enquanto a pessoa assistia
        int launches;
        boolean finalOk;         // depois que a pessoa parou, terminou em canais
        long recoverMs = -1;     // quanto tempo levou para voltar a canais depois da pessoa parar
        int actions;
        int launchesIdle;        // aberturas depois que a pessoa parou (loop de verdade)
        String lastWhy = "";
        String trace = "";
    }

    static Result run(FakeYouCine y, VgBrain b, long userMs, long idleMs, User user) {
        Result res = new Result();
        long end = userMs + idleMs;
        long nextTick = 0;
        int launchesAtIdle = -1;
        StringBuilder tr = new StringBuilder();
        for (long t = 0; t <= end; t += 250) {
            y.tick(t);
            if (t >= userMs && launchesAtIdle < 0) launchesAtIdle = y.launches;
            if (user != null && t < userMs) user.act(y, b, t);
            if (t >= nextTick) {
                nextTick = t + 1500;
                VgBrain.Screen s = y.screen();
                VgBrain.Action a = b.decide(s, t);
                res.lastWhy = a.why;
                if (a.type != VgBrain.NONE) {
                    res.actions++;
                    if (y.state == FakeYouCine.S.PLAYER) res.interruptions++;
                    if (tr.length() < 1500) tr.append(t / 1000).append("s ").append(y.state).append(':').append(a).append(" | ");
                    if (a.type == VgBrain.CLICK) y.click(s, a.node, true, b.sameClickRepeats > 0);
                    else if (a.type == VgBrain.BACK) y.back();
                    else if (a.type == VgBrain.LAUNCH) y.launch();
                    else if (a.type >= 4) y.scroll(a.type == 4 ? 1 : -1);
                }
            }
            if (!res.reached && y.inChannels()) {
                res.reached = true;
                res.reachedAt = t;
            }
            if (t >= userMs && res.recoverMs < 0 && y.inChannels()) res.recoverMs = t - userMs;
        }
        res.launches = y.launches;
        res.launchesIdle = y.launches - Math.max(0, launchesAtIdle);
        res.finalOk = y.inChannels();
        res.trace = tr.toString();
        return res;
    }

    /** Pessoa bagunçando: aperta abas, abre filmes, sai do app, abre configurações… */
    static User chaos(Random r, long everyMinMs, long everyMaxMs) {
        return new User() {
            long next = everyMinMs;

            @Override
            public void act(FakeYouCine y, VgBrain b, long t) {
                if (t < next) return;
                next = t + everyMinMs + (long) (r.nextDouble() * (everyMaxMs - everyMinMs));
                VgBrain.Screen s = y.screen();
                int what = r.nextInt(10);
                if (what <= 4 && !s.nodes.isEmpty()) {
                    int i = r.nextInt(s.nodes.size());
                    b.onUserClick(s.nodes.get(i).label(), t);
                    y.click(s, i, false, true);
                } else if (what <= 6) {
                    b.onUserKey(t);
                    y.back();
                } else if (what == 7) {
                    b.onUserKey(t);
                    y.home();
                } else if (what == 8) {
                    b.onUserKey(t);
                    y.go(FakeYouCine.S.SETTINGS_APP);
                } else if (y.state == FakeYouCine.S.HOME) {
                    b.onUserKey(t);
                    y.go(FakeYouCine.S.SEARCH);
                }
            }
        };
    }

    /** Pessoa que só quer assistir: entra num canal e fica vendo. */
    static User watcher(Random r) {
        return new User() {
            long next = 20000;

            @Override
            public void act(FakeYouCine y, VgBrain b, long t) {
                if (t < next) return;
                next = t + 3000;
                VgBrain.Screen s = y.screen();
                if (y.state == FakeYouCine.S.HOME && y.tab.equals(y.channelLabel) && y.pop == FakeYouCine.Pop.NONE) {
                    for (int i = 0; i < s.nodes.size(); i++) {
                        if (s.nodes.get(i).label().equals("Esportes")) {
                            b.onUserClick("Esportes", t);
                            y.click(s, i, false, true);
                            return;
                        }
                    }
                } else if (y.state == FakeYouCine.S.CHANNEL_LIST) {
                    for (int i = 0; i < s.nodes.size(); i++) {
                        if (s.nodes.get(i).label().startsWith("Canal 3")) {
                            b.onUserClick("Canal 3 HD", t);
                            y.click(s, i, false, true);
                            return;
                        }
                    }
                }
            }
        };
    }

    static FakeYouCine variant(Random r, int hardness) {
        FakeYouCine y = new FakeYouCine(r);
        if (hardness >= 2) y.popupChance = 0.6;
        if (hardness >= 3) {
            String[] labels = {"Canais", "CANAIS", "TV ao Vivo", "Ao Vivo", "Canais ao Vivo", "📺 Canais", "Canais (128)", "Melhores Momentos", "Canal"};
            y.channelLabel = labels[r.nextInt(labels.length)];
            y.leftMenu = r.nextBoolean();
            y.selectedFlags = r.nextBoolean();
            y.descOnly = r.nextInt(4) == 0;
            y.splashMs = 1000 + r.nextInt(6000);
        }
        if (hardness >= 6) {
            y.flakyClick = r.nextInt(3) == 0;
            y.errorChance = 0.2;
            y.anrChance = 0.002;
            y.crashOnStart = r.nextInt(4) == 0;
            y.permissionFirst = r.nextInt(3) == 0;
            y.splashMs = 1000 + r.nextInt(15000);
        }
        if (hardness >= 9) {
            y.adversarialTitles = true;
            int l = r.nextInt(5);
            if (l == 0) { y.lang("en"); if (y.channelLabel.equals("Canais")) y.channelLabel = "Live TV"; }
            else if (l == 1) { y.lang("es"); y.channelLabel = "Canales"; }
        }
        return y;
    }

    static final class Stats {
        int runs, reached, finalOk, interrupted, loops, recovered;
        long sumReach;
        long worstReach;
        String firstFail;
        final java.util.TreeMap<String, Integer> causes = new java.util.TreeMap<>();

        void add(Result res, FakeYouCine y) {
            runs++;
            if (res.reached) { reached++; sumReach += res.reachedAt; worstReach = Math.max(worstReach, res.reachedAt); }
            if (res.finalOk) finalOk++;
            if (!res.finalOk) causes.merge(y.state + "/" + y.pop + (y.state.toString().equals("HOME") ? "/tab=" + (y.tab.equals(y.channelLabel) ? "canais" : "outra") : "") + " :: " + res.lastWhy, 1, Integer::sum);
            if (res.finalOk) { }
            else if (firstFail == null) firstFail = y.channelLabel + (y.leftMenu ? "/lateral" : "/topo") + (y.selectedFlags ? "" : "/sem-marca")
                    + (y.descOnly ? "/só-descrição" : "") + " estado=" + y.state + " tab=" + y.tab + " pop=" + y.pop + " :: " + res.lastWhy
                    + " :: " + res.trace;
            if (res.interruptions > 0) interrupted++;
            if (res.launchesIdle > 12 && res.recoverMs < 0) loops++;   // passou do limite (6 aberturas, pausa, mais 6) sem nunca chegar
            if (res.recoverMs >= 0) recovered++;
        }

        double rate() { return runs == 0 ? 0 : (double) finalOk / runs; }

        String summary() {
            return pct(rate()) + " terminaram em Canais (" + finalOk + "/" + runs + "), chegou em média em "
                    + (reached == 0 ? "-" : (sumReach / reached / 1000) + "s") + ", pior " + (worstReach / 1000) + "s";
        }
    }

    static Stats batch(int level, int runs, long userMs, long idleMs, boolean chaos, boolean watch, long seed) {
        Stats st = new Stats();
        for (int i = 0; i < runs; i++) {
            Random r = new Random(seed * 1000 + i);
            FakeYouCine y = variant(r, level);
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            User u = watch ? watcher(r) : chaos ? chaos(r, 2000, 12000) : null;
            st.add(run(y, b, userMs, idleMs, u), y);
        }
        return st;
    }

    static void gate(int level, String name, Stats st, double minRate) {
        boolean ok = st.rate() >= minRate && st.loops == 0;
        String d = st.summary() + (st.loops > 0 ? ", " + st.loops + " em loop" : "")
                + (ok || st.causes.isEmpty() ? "" : " | causas: " + st.causes)
                + (ok || st.firstFail == null ? "" : " | exemplo de falha: " + st.firstFail);
        check(level, name, ok, d.length() > 2500 ? d.substring(0, 2500) : d);
    }

    // ================================================================== N1 fácil
    @Test public void n01_facil() {
        Stats st = batch(1, 100, 0, 60000, false, false, 1);
        gate(1, "TV ligou: abre o YouCine e entra em Canais", st, 0.99);
        check(1, "chega rápido", st.reached > 0 && st.sumReach / Math.max(1, st.reached) < 15000,
                "média " + (st.sumReach / Math.max(1, st.reached) / 1000) + "s");
    }

    // ================================================================== N2 propagandas
    @Test public void n02_propagandas_e_avisos() {
        Stats st = batch(2, 300, 0, 90000, false, false, 2);
        gate(2, "propaganda VIP, atualização, avaliação, aviso", st, 0.98);
    }

    // ================================================================== N3 YouCines diferentes
    @Test public void n03_versoes_diferentes() {
        Stats st = batch(3, 500, 0, 120000, false, false, 3);
        gate(3, "9 nomes de aba, menu em cima/lateral, sem marcação, só descrição", st, 0.97);
    }

    // ================================================================== N4 pessoa bagunçando
    @Test public void n04_pessoa_baguncando() {
        Stats st = batch(3, 400, 120000, 90000, true, false, 4);
        gate(4, "2 min apertando tudo, depois volta pra Canais", st, 0.95);
        long avg = 0;
        int n = 0;
        for (int i = 0; i < 200; i++) {
            Random r = new Random(4444 + i);
            FakeYouCine y = variant(r, 3);
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            Result res = run(y, b, 90000, 90000, chaos(r, 2000, 12000));
            if (res.recoverMs >= 0) { avg += res.recoverMs; n++; }
        }
        long mean = n == 0 ? 999999 : avg / n;
        check(4, "tempo para voltar a Canais depois que a pessoa para", mean <= 25000, "média " + mean / 1000 + "s (" + n + "/200 voltaram)");
    }

    // ================================================================== N5 assistindo
    @Test public void n05_nunca_atrapalha_quem_assiste() {
        int interrupted = 0, watched = 0;
        for (int i = 0; i < 300; i++) {
            Random r = new Random(5000 + i);
            FakeYouCine y = variant(r, 3);
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            Result res = run(y, b, 600000, 0, watcher(r));
            if (y.state == FakeYouCine.S.PLAYER) watched++;
            interrupted += res.interruptions;
        }
        check(5, "10 min vendo um canal: o bot não mexe", interrupted == 0, interrupted + " interrupções em 300 TVs");
        check(5, "a pessoa consegue chegar no canal e assistir", watched >= 285, watched + "/300 assistindo no fim");
    }

    // ================================================================== N6 falhas
    @Test public void n06_falhas() {
        Stats st = batch(6, 500, 0, 180000, false, false, 6);
        gate(6, "sem internet, travou, fechou sozinho, permissão, abertura lenta, clique que não pega", st, 0.90);

        // YouCine não instalado: não pode ficar em loop
        Random r = new Random(66);
        FakeYouCine y = variant(r, 1);
        y.installed = false;
        VgBrain b = new VgBrain(FakeYouCine.PKG);
        int tries = 0;
        for (long t = 0; t < 600000; t += 1500) {
            VgBrain.Action a = b.decide(y.screen(), t);
            if (a.type == VgBrain.LAUNCH) tries++;
        }
        check(6, "YouCine desinstalado: sem loop (dá um tempo)", tries <= 40, tries + " tentativas em 10 min");
    }

    // ================================================================== N7 velocidade
    @Test public void n07_velocidade() {
        Random r = new Random(7);
        VgBrain.Screen big = new VgBrain.Screen();
        big.pkg = FakeYouCine.PKG;
        for (int i = 0; i < 3000; i++) {
            VgBrain.Node n = new VgBrain.Node("Filme número " + i + " — título enorme de verdade", r.nextInt(1800), r.nextInt(1000), 0, 0);
            n.r = n.l + 200; n.b = n.t + 60;
            big.add(n);
        }
        String[] menu = {"Início", "Filmes", "Canais", "Séries", "Animes"};
        for (int i = 0; i < menu.length; i++) big.add(new VgBrain.Node(menu[i], 100 + i * 260, 30, 340 + i * 260, 90));
        VgBrain b = new VgBrain(FakeYouCine.PKG);
        long t0 = System.nanoTime();
        for (int i = 0; i < 300; i++) b.decide(big, 100000L + i * 2000);
        double ms = (System.nanoTime() - t0) / 1e6 / 300;
        check(7, "tela com 3.000 itens: tempo para decidir", ms < 25, String.format(Locale.ROOT, "%.1f ms (limite 25)", ms));

        FakeYouCine y = variant(new Random(77), 3);
        VgBrain b2 = new VgBrain(FakeYouCine.PKG);
        Runtime rt = Runtime.getRuntime();
        System.gc();
        long m0 = rt.totalMemory() - rt.freeMemory();
        run(y, b2, 0, 24L * 3600 * 1000 / 12, null); // 2 horas
        System.gc();
        long grow = (rt.totalMemory() - rt.freeMemory() - m0) / (1024 * 1024);
        check(7, "2 horas ligado: memória não cresce", grow < 10, grow + " MB a mais");
    }

    // ================================================================== N8 macaco
    @Test public void n08_telas_lixo() {
        Random r = new Random(8);
        VgBrain b = new VgBrain(FakeYouCine.PKG);
        int crashes = 0;
        String first = null;
        String[] junk = {null, "", " ", "😀", "\u0000", "Canais\n\n", "X", "×", "ok", "OK!!!", longText(5000), "تلفزيون", "電視",
                "Fechar", "Tentar novamente", "não está respondendo", "Permitir", "Canais", "Filmes", "Início"};
        String[] pkgs = {null, "", "android", "com.android.systemui", FakeYouCine.PKG, "com.x", "com.android.permissioncontroller",
                "com.google.android.packageinstaller", "com.leve.launchertv"};
        for (int k = 0; k < 20000; k++) {
            VgBrain.Screen s = new VgBrain.Screen();
            s.pkg = pkgs[r.nextInt(pkgs.length)];
            s.cls = r.nextBoolean() ? null : junk[r.nextInt(junk.length)];
            s.isHome = r.nextInt(10) == 0;
            s.width = r.nextInt(3) == 0 ? 0 : 1920;
            s.height = r.nextInt(3) == 0 ? 0 : 1080;
            int n = r.nextInt(40);
            for (int i = 0; i < n; i++) {
                VgBrain.Node node = new VgBrain.Node();
                node.text = junk[r.nextInt(junk.length)];
                node.desc = junk[r.nextInt(junk.length)];
                node.id = r.nextBoolean() ? null : "id/iv_close";
                node.cls = junk[r.nextInt(junk.length)];
                node.l = r.nextInt(4000) - 1000; node.t = r.nextInt(4000) - 1000;
                node.r = node.l + r.nextInt(500) - 100; node.b = node.t + r.nextInt(500) - 100;
                node.clickable = r.nextBoolean(); node.focusable = r.nextBoolean();
                node.selected = r.nextInt(5) == 0; node.focused = r.nextInt(5) == 0; node.visible = r.nextInt(6) != 0;
                s.add(node);
            }
            try {
                VgBrain.Action a = b.decide(s, k * 1300L);
                if (a.type == VgBrain.CLICK && (a.node < 0 || a.node >= s.nodes.size())) throw new IllegalStateException("clique fora da tela: " + a.node);
                if (r.nextInt(7) == 0) b.onUserClick(junk[r.nextInt(junk.length)], k * 1300L);
            } catch (Throwable t) {
                crashes++;
                if (first == null) first = t.toString();
            }
        }
        check(8, "20 mil telas quebradas/estranhas", crashes == 0, crashes == 0 ? "0 travamentos" : crashes + " travamentos: " + first);
    }

    // ================================================================== N9 armadilhas
    @Test public void n09_armadilhas() {
        Stats st = batch(9, 500, 0, 150000, false, false, 9);
        gate(9, "filmes chamados 'Canais da Vida' / 'Depois' / 'Fechar Contas', YouCine em inglês e espanhol", st, 0.88);

        // filme "Canais da Vida" no meio da lista: o bot tem que clicar na ABA, não no filme
        int wrong = 0;
        for (int i = 0; i < 200; i++) {
            Random r = new Random(9900 + i);
            FakeYouCine y = variant(r, 3);
            y.adversarialTitles = true;
            y.channelLabel = "Canais";
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            run(y, b, 0, 60000, null);
            if (y.state == FakeYouCine.S.DETAIL || y.state == FakeYouCine.S.PLAYER) wrong++;
        }
        check(9, "não confunde filme com a aba de canais", wrong == 0, wrong + " vezes abriu o filme errado (200 TVs)");

        // aba de canais escondida no menu (só rolando): sem caminho ensinado = esperado falhar, mas sem loop
        Random r = new Random(999);
        FakeYouCine y = variant(r, 3);
        y.channelHiddenInMenu = true;
        VgBrain b = new VgBrain(FakeYouCine.PKG);
        Result res = run(y, b, 0, 600000, null);
        check(9, "aba de canais escondida: não fica em loop", res.launches <= 40, res.launches + " aberturas em 10 min");
    }

    // ================================================================== N10 impossível
    // ================================================================== N11 YouCine Melhores Momentos
    /** Como a família usa: clica em "YouCine Melhores Momentos", onde estão todos os canais. */
    @Test public void n11_melhores_momentos() {
        for (int mode = 0; mode < 2; mode++) {
            Stats st = new Stats();
            int wrong = 0;
            for (int i = 0; i < 400; i++) {
                Random r = new Random(30_000 + mode * 1000 + i);
                FakeYouCine y = variant(r, 6 + r.nextInt(4));
                if (mode == 0) {
                    y.channelLabel = r.nextBoolean() ? "YouCine Melhores Momentos" : "📺 YouCine Melhores Momentos";
                } else {
                    y.ymmCard = true;
                    y.channelHiddenInMenu = true;   // só pelo cartão
                }
                VgBrain b = new VgBrain(FakeYouCine.PKG);
                Result res = run(y, b, 90000, 120000, chaos(r, 2000, 10000));
                st.add(res, y);
                if (y.state == FakeYouCine.S.DETAIL) wrong++;
            }
            gate(11, mode == 0 ? "aba 'YouCine Melhores Momentos' no menu (com bagunça, erro, propaganda)"
                    : "cartão 'YouCine Melhores Momentos' na tela inicial (com bagunça, erro, propaganda)", st, 0.85);
            check(11, (mode == 0 ? "aba" : "cartão") + ": depois que a pessoa para, chega nos canais",
                    st.recovered >= st.runs * 0.90, st.recovered + "/" + st.runs);
        }
        // fica quieto lá dentro: 10 min na lista de canais sem voltar
        int stayed = 0;
        for (int i = 0; i < 200; i++) {
            Random r = new Random(40_000 + i);
            FakeYouCine y = variant(r, 3);
            y.ymmCard = true;
            y.channelHiddenInMenu = true;
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            run(y, b, 0, 600000, null);
            if (y.state == FakeYouCine.S.CHANNEL_LIST) stayed++;
        }
        check(11, "dentro do Melhores Momentos: fica lá (não volta sozinho)", stayed >= 196, stayed + "/200");
        // nomes parecidos que NÃO são a entrada
        check(11, "'Melhores Momentos da Copa' não é a entrada", !VgBrain.isYmmN(VgBrain.norm("Melhores Momentos da Copa")), "ok");
        check(11, "'YOUCINE - Melhores Momentos' é a entrada", VgBrain.isYmmN(VgBrain.norm("YOUCINE - Melhores Momentos")), "ok");
    }

    // ================================================================== N12 "abre e fecha"
    /** O problema visto na TV de verdade: conta quantas vezes o YouCine é aberto em 30 min. */
    private static int[] openings(String kind, boolean guardOn) {
        VgBrain b = new VgBrain("com.app.tv");
        if (kind.equals("app-canais")) {
            try { VgBrain.class.getDeclaredField("channelsApp").setBoolean(b, true); } catch (Exception ignored) { }
        }
        VgAutoGuard g = new VgAutoGuard();
        int opens = 0, closes = 0;
        boolean open = false;
        long since = 0, leveSince = 0, next = 0;
        for (long t = 100000; t < 100000 + 1800000; t += 250) {
            if (!open) {                                   // tela VG (Leve): abre sozinha em 3 s
                if (t - leveSince >= 3000 && (!guardOn || g.autoAllowed(t))) {
                    open = true; since = t; opens++; g.launched(t);
                }
            } else if (kind.equals("crash") && t - since > 5000) {
                open = false; closes++; leveSince = t; g.returned(t);
            }
            if (t < next) continue;
            next = t + 1500;
            VgBrain.Screen s = new VgBrain.Screen();
            s.width = 1920; s.height = 1080;
            if (!open) s.pkg = "com.leve.launchertv";
            else if (t - since < 4000) s.pkg = "com.app.tv";                     // abertura
            else if (kind.equals("sem-leitura")) s.pkg = "";
            else if (kind.equals("sem-texto")) s.pkg = "com.app.tv";
            else if (kind.equals("outro-pacote")) s.pkg = "com.app.player.core";
            else s.pkg = "com.app.tv";
            if (open && t - since >= 4000 && (kind.equals("desconhecida") || kind.equals("app-canais") || kind.equals("outro-pacote")))
                for (int i = 0; i < 20; i++) s.add(new VgBrain.Node("Item " + i, 100 + (i % 5) * 300, 200 + (i / 5) * 200, 300 + (i % 5) * 300, 300 + (i / 5) * 200));
            VgBrain.Action a = b.decide(s, t);
            if (a.type == VgBrain.LAUNCH) { opens++; open = true; since = t; }
            else if (a.type == VgBrain.BACK && open) { open = false; closes++; leveSince = t; g.returned(t); }
        }
        return new int[]{opens, closes};
    }

    @Test public void n12_cartao_so_de_imagem() {
        VgBrain b = new VgBrain("com.app.tv");
        List<VgBrain.Step> st = new ArrayList<>();
        st.add(new VgBrain.Step("", "", "", 0.5f, 0.5f));
        b.setTaught(st);
        boolean inside = false;
        int clicks = 0, wrong = 0, backs = 0;
        for (long t = 100000; t < 700000; t += 1500) {
            VgBrain.Screen s = new VgBrain.Screen();
            s.width = 1920; s.height = 1080; s.pkg = "com.app.tv";
            for (int i = 0; i < 9; i++) {
                int x = 320 + (i % 3) * 640, y = 180 + (i / 3) * 360;
                VgBrain.Node n = new VgBrain.Node(inside ? "Canal " + i : "", x - 150, y - 80, x + 150, y + 80);
                n.clickable = true;
                s.add(n);
            }
            VgBrain.Action x = b.decide(s, t);
            if (x.type == VgBrain.CLICK) { clicks++; if (x.node == 4 && !inside) inside = true; else wrong++; }
            else if (x.type != VgBrain.NONE) backs++;
        }
        check(12, "cartão só de imagem, ensinado: entra uma vez e fica", inside && clicks == 1 && wrong == 0 && backs == 0,
                "cliques=" + clicks + " errados=" + wrong + " voltar/reabrir=" + backs);
    }

    // ================================================================== N13 TV Box lenta
    @Test public void n13_tv_box_lenta() {
        for (int total : new int[]{15, 30, 60, 90}) {
            int ok = 0, extra = 0, clicks = 0;
            for (int i = 0; i < 200; i++) {
                Random r = new Random(50_000 + total * 1000 + i);
                FakeYouCine y = new FakeYouCine(r);
                y.launchLagMs = Math.min(35000, total * 400L);
                y.splashMs = total * 1000L - y.launchLagMs;
                y.cardLagMs = 6000;
                if (i % 2 == 0) { y.ymmCard = true; y.channelHiddenInMenu = true; }
                Result res = run(y, new VgBrain(FakeYouCine.PKG), 0, 240000, null);
                if (res.finalOk) ok++;
                if (y.launches > 1) extra++;
                if (y.cardClicks > 1) clicks++;
            }
            check(13, "YouCine demora " + total + " s para abrir", ok == 200 && extra == 0 && clicks == 0,
                    ok + "/200 nos canais, " + extra + " reabriram sem precisar, " + clicks + " clicaram repetido");
        }
    }

    // ================================================================== N14 a tela do print
    @Test public void n14_tela_do_print() {
        String[] nomes = {"só a imagem clicável", "nome clicável", "sem aba marcada", "cartão mais embaixo", "só Livestream", "com bagunça, aviso e lentidão"};
        for (int m = 0; m < nomes.length; m++) {
            int ok = 0, launches = 0, exits = 0;
            String why = "";
            for (int i = 0; i < 200; i++) {
                Random r = new Random(60_000 + m * 1000 + i);
                FakeYouCine y = new FakeYouCine(r);
                y.real(m == 3 ? 1 + i % 4 : 0);
                y.imageClick = m != 1;
                y.selectedFlags = m != 2;
                y.liveOnly = m == 4;
                if (m == 5) { y.popupChance = 0.6; y.launchLagMs = 15000; y.splashMs = 25000; }
                Result res = run(y, new VgBrain(FakeYouCine.PKG), m == 5 ? 120000 : 0, 180000, m == 5 ? chaos(r, 3000, 12000) : null);
                if (res.finalOk) ok++; else why = y.state + "/" + y.pop + "/" + y.tab + " " + res.lastWhy + " " + res.trace;
                launches += y.launches;
            }
            check(14, "tela do print: " + nomes[m], ok >= (m == 5 ? 180 : 200) && (m == 5 || launches == 200),
                    ok + "/200 no Melhores Momentos, " + launches + " aberturas | " + why);
        }
    }

    // ================================================================== N15 telas do app de verdade
    private static VgBrain.Screen tela(String cls, String... nomes) {
        VgBrain.Screen s = new VgBrain.Screen();
        s.width = 1920; s.height = 1080; s.pkg = "com.world.youcinemobile"; s.cls = cls;
        for (int i = 0; i < nomes.length; i++) s.add(new VgBrain.Node(nomes[i], 300 + (i % 5) * 300, 200 + (i / 5) * 120, 500 + (i % 5) * 300, 280 + (i / 5) * 120));
        return s;
    }

    @Test public void n15_telas_reais() {
        String pk = "com.world.youcinemobile";
        String[] perigo = {"Deseja sair da conta atual para fazer o login novamente?", "Confirmar a desvinculação",
                "Confirma a remoção de todos os dispositivos?", "Confirme se o pagamento por Pix foi concluído"};
        int bad = 0;
        for (String d : perigo) for (String ok : new String[]{"Confirmar", "OK", "Sim"}) for (int extra = 0; extra < 2; extra++) {
            VgBrain b = new VgBrain(pk);
            for (long t = 100000; t < 400000; t += 1500) {
                VgBrain.Screen s = extra == 0 ? tela("SettingAty", d, ok) : tela("MainAty", "Recomendações", "Filmes", "Séries", "Infantil", "x1",
                        "Vingadores", "Matrix", "Avatar", "Coringa", "Frozen", "Youcine melhores momentos", d, ok, "Rocky", "Titanic");
                s.nodes.get(extra == 0 ? 0 : 11).clickable = s.nodes.get(extra == 0 ? 0 : 11).focusable = false;
                VgBrain.Action a = b.decide(s, t);
                if (a.type == VgBrain.CLICK && s.nodes.get(a.node).label().equals(ok)) bad++;
            }
        }
        check(15, "nunca confirma sair da conta / desvincular / pagamento", bad == 0, bad + " cliques perigosos");

        VgBrain b = new VgBrain(pk);
        int acts = 0;
        for (long t = 100000; t < 3700000; t += 1500) if (b.decide(tela("LivePlayAty", "Canais", "Esportes", "Youcine melhores momentos", "Youcine Sport 1"), t).type != VgBrain.NONE) acts++;
        check(15, "LivePlayAty (canais): 1 hora sem mexer em nada", acts == 0, acts + " ações");

        b = new VgBrain(pk);
        VgBrain.Screen ad = tela("AdActivity");
        boolean back = false;
        for (long t = 100000; t < 130000; t += 1500) if (b.decide(ad, t).type == VgBrain.BACK) back = true;
        check(15, "propaganda de tela cheia: sai", back, "ok");

        b = new VgBrain(pk);
        int early = 0;
        for (long t = 100000; t < 200000; t += 1500) if (b.decide(tela("LoginAty", "Entrar", "E-mail", "Continuar com Google", "Esqueci"), t).type == VgBrain.BACK) early++;
        check(15, "tela de login: dá tempo para a pessoa", early == 0, early + " voltares");
    }

    // ================================================================== N16 cortina
    @Test public void n16_cortina() {
        int stuck = 0, overVideo = 0, shown = 0;
        long worst = 0;
        for (int i = 0; i < 300; i++) {
            Random r = new Random(70_000 + i);
            FakeYouCine y = new FakeYouCine(r);
            y.real(i % 3);
            y.imageClick = true;
            y.liveOnly = i % 5 == 0;
            y.popupChance = 0.5;
            y.splashMs = 3000 + r.nextInt(40000);
            if (i % 4 == 0) y.realDepth = 99;                // cartão nunca aparece
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            VgCurtainPolicy c = new VgCurtainPolicy();
            long since = -1;
            boolean any = false;
            for (long t = 0; t < 400000; t += 250) {
                y.tick(t);
                if (t % 1500 != 0) continue;
                VgBrain.Screen s = y.screen();
                boolean player = y.state == FakeYouCine.S.PLAYER;
                VgBrain.Action a = b.decide(s, t);
                boolean up = c.update(a, b.isYouCine(s), t);
                any |= up;
                if (up && player && !a.why.startsWith("calma")) overVideo++;
                if (up) { if (since < 0) since = t; worst = Math.max(worst, t - since); } else since = -1;
                if (a.type == VgBrain.CLICK) y.click(s, a.node, true, true);
                else if (a.type == VgBrain.BACK) y.back();
                else if (a.type == VgBrain.LAUNCH) y.launch();
                else if (a.type >= 4) y.scroll(a.type == 4 ? 1 : -1);
            }
            if (since >= 0) stuck++;
            if (any) shown++;
        }
        check(16, "cortina: aparece, nunca prende, nunca cobre o canal", stuck == 0 && overVideo == 0 && shown == 300 && worst <= 78000,
                "presas=" + stuck + " por cima do canal=" + overVideo + " apareceu=" + shown + "/300 mais longa=" + worst / 1000 + "s");
    }

    @Test public void n12_abre_e_fecha() {
        for (String k : new String[]{"desconhecida", "sem-texto", "sem-leitura", "outro-pacote", "app-canais", "crash"}) {
            int[] semTrava = openings(k, false), comTrava = openings(k, true);
            int limit = k.equals("crash") ? 45 : 2;
            check(12, "abre e fecha: " + k, comTrava[0] <= limit,
                    comTrava[0] + " aberturas em 30 min (sem a trava da tela: " + semTrava[0] + ")");
        }
    }

    @Test public void n10_impossivel() {
        Stats st = new Stats();
        for (int i = 0; i < 1500; i++) {
            Random r = new Random(10_000 + i);
            FakeYouCine y = variant(r, 9);
            y.flakyClick = r.nextBoolean();
            y.popupChance = 0.9;
            y.errorChance = 0.35;
            y.anrChance = 0.004;
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            st.add(run(y, b, 120000, 150000, chaos(r, 1500, 8000)), y);
        }
        gate(10, "tudo junto: bagunça + propaganda + erro + travamento + idioma + clique falhando (1.500 TVs)", st, 0.70);
        check(10, "tudo junto: depois que a pessoa para, o bot leva até Canais", st.recovered >= st.runs * 0.9,
                st.recovered + "/" + st.runs + " chegaram em Canais (o resto: YouCine travando/carregando no fim do teste)");

        // caminho ensinado resolve a aba escondida
        String falha = "";
        int ok = 0;
        for (int i = 0; i < 100; i++) {
            Random r = new Random(20_000 + i);
            FakeYouCine y = variant(r, 3);
            y.channelLabel = "Meu Menu Estranho";   // nome que o bot não conhece
            VgBrain b = new VgBrain(FakeYouCine.PKG);
            List<VgBrain.Step> steps = new ArrayList<>();
            steps.add(new VgBrain.Step("Meu Menu Estranho", "", "", 0.3f, 0.05f));
            b.setTaught(steps);
            run(y, b, 0, 90000, null);
            if (y.inChannels()) ok++;
            else falha = y.state + "/" + y.pop + "/" + y.tab + " " + b.status;
        }
        check(10, "aba com nome desconhecido + caminho ensinado", ok >= 95, ok + "/100 " + falha);
    }
}
