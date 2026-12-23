package com.leve.launchertv;

import org.junit.Test;

public class CurtainLoopTest {
    /** O Android devolve a própria cortina como tela ativa: conta quanto tempo a TV fica coberta em 10 min. */
    @Test public void cobertaQuantoTempo() {
        VgBrain b = new VgBrain("com.world.youcine");
        VgCurtainPolicy c = new VgCurtainPolicy();
        boolean up = false;
        long covered = 0;
        int acts = 0;
        for (long t = 100000; t < 700000; t += 1500) {
            VgBrain.Screen s = new VgBrain.Screen();
            s.width = 1920; s.height = 1080;
            if (up && (t / 1500) % 2 == 0) s.pkg = "com.leve.launchertv";
            else {
                s.pkg = "com.world.youcine";
                String[] n = {"Recomendações", "Filmes", "Séries", "Infantil", "Vingadores", "Matrix", "Avatar", "Frozen", "Rocky", "Titanic", "Coringa", "Shrek", "Up", "Wall-E"};
                for (int i = 0; i < n.length; i++) s.add(new VgBrain.Node(n[i], 100 + (i % 4) * 400, 60 + (i / 4) * 250, 400 + (i % 4) * 400, 120 + (i / 4) * 250));
            }
            VgBrain.Action a = b.decide(s, t);
            if (a.type != VgBrain.NONE) acts++;
            up = c.update(a, b.isYouCine(s), t);
            if (up) covered += 1500;
        }
        VgBotStressTest.check(17, "faixa do ajudante nunca fica infinita (caso da foto)", covered <= 65000, covered / 1000 + "s de 600s");
        System.out.println("COBERTA " + covered / 1000 + "s de 600s, acoes=" + acts);
    }

    private static VgBrain.Screen home(boolean card, String cardName, boolean trailer) {
        VgBrain.Screen s = new VgBrain.Screen();
        s.width = 1920; s.height = 1080; s.pkg = "com.world.youcine"; s.cls = "MainAty"; s.audio = trailer;
        if (trailer) {
            VgBrain.Node v = new VgBrain.Node("", 0, 0, 1920, 1080);
            v.cls = "android.view.SurfaceView"; v.clickable = v.focusable = false;
            s.add(v);
        }
        String[] n = {"Recomendações", "Filmes", "Séries", "Infantil"};
        for (int i = 0; i < 4; i++) s.add(new VgBrain.Node(n[i], 100 + i * 400, 40, 400 + i * 400, 100));
        for (int i = 0; i < 10; i++) s.add(new VgBrain.Node("Filme " + i, 100 + (i % 5) * 350, 700 + (i / 5) * 150, 400 + (i % 5) * 350, 800 + (i / 5) * 150));
        if (card) s.add(new VgBrain.Node(cardName, 60, 420, 440, 640));
        return s;
    }

    @Test public void cartaoNaTv() {
        for (int m = 0; m < 4; m++) {
            VgBrain b = new VgBrain("com.world.youcine");
            if (m == 2) {   // caminho ensinado errado, de antes
                java.util.List<VgBrain.Step> st = new java.util.ArrayList<>();
                st.add(new VgBrain.Step("Filmes", "", "", 0.3f, 0.05f));
                b.setTaught(st);
            }
            boolean ok = false;
            for (long t = 100000; t < 160000 && !ok; t += 1500) {
                VgBrain.Screen s = home(true, m == 3 ? "Melhores momentos" : "Youcine melhores momentos", m == 1);
                VgBrain.Action a = b.decide(s, t);
                ok = a.type == VgBrain.CLICK && a.node == s.nodes.size() - 1;
            }
            VgBotStressTest.check(17, new String[]{"cartão simples", "trailer tocando no fundo", "caminho ensinado errado", "nome sem YouCine"}[m] + ": entra", ok, "" + b.status);
        }
        VgBrain b = new VgBrain("com.world.youcine");
        int late = 0;
        for (long t = 100000; t < 3700000; t += 1500) if (b.decide(home(false, "", false), t).type != VgBrain.NONE && t > 400000) late++;
        VgBotStressTest.check(17, "cartão não existe: desiste e deixa a pessoa usar", late == 0, late + " ações depois de 5 min");
    }

    /** A tela da TV Box (foto): com.world.youcinetv, cartões só de imagem. */
    private static VgBrain.Screen tv(int banner, boolean tabSel) {
        VgBrain.Screen s = new VgBrain.Screen();
        s.width = 1920; s.height = 1080; s.pkg = "com.world.youcinetv"; s.cls = "MainAty";
        String[] top = {"YouCine", "17:2" + banner % 10, "Seja um membro VIP", "INICIO", "FILMES", "SÉRIES", "ANIME", "EXPLORAR"};
        for (int i = 0; i < top.length; i++) {
            VgBrain.Node n = new VgBrain.Node(top[i], i < 3 ? 60 + i * 700 : 100 + (i - 3) * 300, i < 3 ? 20 : 110, i < 3 ? 300 + i * 700 : 300 + (i - 3) * 300, i < 3 ? 70 : 160);
            n.clickable = n.focusable = i >= 2;
            n.selected = tabSel && i == 3;
            s.add(n);
        }
        for (int i = 0; i < 6; i++) {
            VgBrain.Node n = new VgBrain.Node("", 60 + i * 300, 250, 340 + i * 300, 520);
            n.id = "com.world.youcinetv:id/item";
            s.add(n);
        }
        s.add(new VgBrain.Node("Sports", 60, 560, 300, 600));
        for (int i = 0; i < 5; i++) s.add(new VgBrain.Node("Premier League", 60 + i * 360, 640, 400 + i * 360, 860));
        return s;
    }

    @Test public void tvBoxDaFoto() {
        for (int m = 0; m < 4; m++) {
            VgBrain b = new VgBrain("com.world.youcinetv");
            java.util.List<VgBrain.Step> st = new java.util.ArrayList<>();
            // 0/1: só imagem; 2: nome repetido (3º Premier League); 3: nome que muda todo dia
            if (m < 2) st.add(new VgBrain.Step("", "com.world.youcinetv:id/item", "", 800 / 1920f, 385 / 1080f));
            else if (m == 2) st.add(new VgBrain.Step("Premier League", "", "", 950 / 1920f, 750 / 1080f));
            else st.add(new VgBrain.Step("Melhores 22/12", "com.world.youcinetv:id/item", "", 800 / 1920f, 385 / 1080f));
            b.setTaught(st);
            int want = m == 2 ? 17 : 10, enter = 0, wrong = 0, returned = 0;
            boolean in = false;
            long since = 0;
            for (long t = 100000; t < 1300000; t += 1500) {
                VgBrain.Screen s;
                if (in) {
                    s = new VgBrain.Screen();
                    s.width = 1920; s.height = 1080; s.pkg = "com.world.youcinetv"; s.cls = "LiveAty";
                    for (int i = 0; i < 10; i++) s.add(new VgBrain.Node("Canal " + i, 60, 100 + i * 80, 500, 160 + i * 80));
                    if (t - since > 300000) { in = false; returned++; continue; }   // a pessoa apertou Voltar
                } else s = tv((int) (t / 9000), m == 1);
                VgBrain.Action a = b.decide(s, t);
                if (a.type == VgBrain.NONE) continue;
                if (!in && a.type == VgBrain.CLICK && a.node == want) { in = true; since = t; enter++; }
                else if (in || a.type != VgBrain.CLICK || a.node != 3) wrong++;
            }
            VgBotStressTest.check(18, "TV Box da foto, ensinado (" + new String[]{"só imagem", "só imagem, aba marcada", "nome repetido", "nome muda todo dia"}[m] + "): entra e volta a entrar",
                    enter >= 3 && wrong == 0, "entrou " + enter + "x, " + returned + " saídas, " + wrong + " ações erradas");
        }
        VgBrain b = new VgBrain("com.world.youcinetv");
        int late = 0;
        String why = "";
        for (long t = 100000; t < 700000; t += 1500) { VgBrain.Action a = b.decide(tv((int) (t / 9000), false), t); if (a.type != VgBrain.NONE && t > 160000) late++; why = a.why; }
        VgBotStressTest.check(18, "TV Box da foto sem ensinar: para em 1 min e pede ajuda", late == 0 && why.startsWith("não achei"), late + " ações depois, " + why);
    }
}
