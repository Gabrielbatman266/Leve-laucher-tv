package com.leve.launchertv;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * YouCine de mentira para treinar e testar o Bot VG: telas, abas, propagandas, travamentos,
 * erros de internet, player… com muitas variações (textos, posição do menu, sem "selecionado").
 */
final class FakeYouCine {

    static final String PKG = "com.youcine.tv";

    enum S { LAUNCHER, SPLASH, HOME, DETAIL, SEARCH, CHANNEL_LIST, PLAYER, ERROR, ANR, SETTINGS_APP, PERMISSION, BLACK }

    enum Pop { NONE, VIP, VIP_ICON, UPDATE, RATE, NOTICE }

    // ---------------- variação (o "jeito" desse YouCine)
    String channelLabel = "Canais";
    String[] otherTabs = {"Início", "Filmes", "Séries", "Animes", "Infantil"};
    boolean leftMenu;            // menu na lateral em vez de em cima
    boolean selectedFlags = true; // o app marca a aba selecionada
    boolean descOnly;            // textos só na descrição (sem text)
    long launchLagMs;            // TV Box lenta: demora até a tela do YouCine aparecer
    long cardLagMs;              // … e até o cartão abrir
    long pendingLaunch = -1, pendingCard = -1;
    int cardClicks;
    int realDepth = -1;          // tela do print: cartão em Recomendações → Livestream, tantas rolagens abaixo
    boolean imageClick;          // só a imagem do cartão é clicável (o nome é um texto solto)
    boolean liveOnly;            // hoje não tem o cartão, só o "Livestream"
    int scrollPos;
    void real(int depth) { realDepth = depth; channelHiddenInMenu = true; otherTabs = new String[]{"Recomendações", "Filmes", "Séries", "Infantil"}; tab = "Recomendações"; }
    boolean ymmCard;             // "YouCine Melhores Momentos" é um cartão na tela inicial (não aba)
    boolean flakyClick;          // clique de acessibilidade às vezes não pega (precisa tocar)
    boolean channelHiddenInMenu; // aba de canais escondida no fim do menu (rolagem)
    boolean adversarialTitles;   // filmes chamados "Canais da Vida", "Depois", "Fechar Contas"
    boolean installed = true;
    boolean crashOnStart;        // fecha sozinho ao abrir (às vezes)
    double popupChance = 0;      // chance de propaganda ao abrir
    double anrChance = 0;
    double errorChance = 0;
    long splashMs = 2500;
    boolean permissionFirst;     // pede permissão na primeira abertura
    String lang = "pt";

    // ---------------- estado
    S state = S.LAUNCHER;
    Pop pop = Pop.NONE;
    String tab = "Início";
    S beforeError = S.HOME;
    long stateSince;
    boolean fromChannels;        // a tela atual veio da aba de canais
    boolean permissionDone;
    final Random r;
    int width = 1920, height = 1080;
    int launches;
    long now;

    FakeYouCine(Random r) {
        this.r = r;
    }

    void lang(String l) {
        lang = l;
        if (l.equals("en")) {
            otherTabs = new String[]{"Home", "Movies", "TV Shows", "Anime", "Kids"};
            tab = "Home";
        } else if (l.equals("es")) {
            otherTabs = new String[]{"Inicio", "Películas", "Series", "Anime", "Infantil"};
            tab = "Inicio";
        }
    }

    String homeTab() {
        return otherTabs[0];
    }

    boolean inChannels() {
        return (state == S.HOME && tab.equals(channelLabel) && pop == Pop.NONE)
                || (state == S.CHANNEL_LIST && pop == Pop.NONE) || (state == S.PLAYER && fromChannels);
    }

    void scroll(int d) { if (state == S.HOME && pop == Pop.NONE) scrollPos = Math.max(0, scrollPos + d); }

    void go(S s) {
        if (s == S.SPLASH || s == S.LAUNCHER) scrollPos = 0;
        state = s;
        stateSince = now;
    }

    // ---------------- passagem do tempo
    void tick(long t) {
        now = t;
        if (pendingLaunch >= 0 && t >= pendingLaunch) { pendingLaunch = -1; go(S.SPLASH); }
        if (pendingCard >= 0 && t >= pendingCard) { pendingCard = -1; if (state == S.HOME) { go(S.CHANNEL_LIST); fromChannels = true; } }
        if (state == S.SPLASH && now - stateSince >= splashMs) {
            if (permissionFirst && launches <= 1 && !permissionDone) { permissionDone = true; go(S.PERMISSION); return; }
            if (crashOnStart && r.nextDouble() < 0.5) { go(S.LAUNCHER); return; }
            if (r.nextDouble() < errorChance) { beforeError = S.HOME; go(S.ERROR); return; }
            go(S.HOME);
            tab = homeTab();
            if (r.nextDouble() < popupChance) pop = Pop.values()[1 + r.nextInt(Pop.values().length - 1)];
        }
        if ((state == S.HOME || state == S.CHANNEL_LIST) && anrChance > 0 && r.nextDouble() < anrChance) go(S.ANR);
    }

    // ---------------- o que aparece na tela
    VgBrain.Screen screen() {
        VgBrain.Screen s = new VgBrain.Screen();
        s.width = width;
        s.height = height;
        switch (state) {
            case LAUNCHER:
                s.pkg = "com.android.tv.launcher";
                s.isHome = true;
                add(s, "YouCine", 100, 300);
                add(s, "Configurações", 400, 300);
                break;
            case SETTINGS_APP:
                s.pkg = "com.android.tv.settings";
                add(s, "Rede e Internet", 100, 200);
                add(s, "Som", 100, 300);
                break;
            case BLACK:
                s.pkg = PKG;
                break;
            case PERMISSION:
                s.pkg = "com.android.permissioncontroller";
                add(s, "Permitir que YouCine acesse fotos e mídia?", 500, 300).clickable = false;
                add(s, "Permitir", 600, 600);
                add(s, "Não permitir", 900, 600);
                break;
            case SPLASH:
                s.pkg = PKG;
                s.cls = "com.youcine.SplashActivity";
                if (r.nextBoolean()) add(s, "YouCine", 900, 500).clickable = false;
                break;
            case ERROR:
                s.pkg = PKG;
                add(s, lang.equals("en") ? "No connection" : "Sem conexão com a internet", 700, 400).clickable = false;
                add(s, lang.equals("en") ? "Try again" : "Tentar novamente", 800, 600);
                break;
            case ANR:
                s.pkg = "android";
                add(s, "YouCine não está respondendo", 600, 400).clickable = false;
                add(s, "Fechar app", 600, 600);
                add(s, "Aguardar", 900, 600);
                break;
            case PLAYER:
                s.pkg = PKG;
                s.cls = r.nextBoolean() ? "com.youcine.player.PlayerActivity" : "com.youcine.MainActivity";
                VgBrain.Node v = new VgBrain.Node();
                v.cls = "android.view.SurfaceView";
                v.l = 0; v.t = 0; v.r = width; v.b = height;
                s.add(v);
                add(s, "Ao vivo", 50, 50).clickable = false;
                break;
            case DETAIL:
                s.pkg = PKG;
                add(s, "Vingadores: Ultimato", 300, 150).clickable = false;
                add(s, "Assistir", 300, 700);
                add(s, "Temporadas", 600, 700);
                add(s, "Sinopse: os heróis…", 300, 400).clickable = false;
                break;
            case SEARCH:
                s.pkg = PKG;
                add(s, "Pesquisar", 300, 100);
                for (char c = 'A'; c <= 'Z'; c++) add(s, String.valueOf(c), 100 + (c - 'A') * 60, 600);
                break;
            case CHANNEL_LIST:
                s.pkg = PKG;
                add(s, "Esportes", 300, 150).clickable = false;
                for (int i = 0; i < 12; i++) add(s, "Canal " + (i + 1) + " HD", 200 + (i % 4) * 400, 300 + (i / 4) * 200);
                break;
            case HOME:
                s.pkg = PKG;
                s.cls = "com.youcine.MainActivity";
                menu(s);
                content(s);
                break;
        }
        if (pop != Pop.NONE && (state == S.HOME)) popup(s);
        return s;
    }

    private VgBrain.Node add(VgBrain.Screen s, String label, int x, int y) {
        VgBrain.Node n = new VgBrain.Node(descOnly ? "" : label, x, y, x + 240, y + 70);
        if (descOnly) n.desc = label;
        s.add(n);
        return n;
    }

    private List<String> menuLabels() {
        List<String> m = new ArrayList<>();
        for (String t : otherTabs) m.add(t);
        if (channelHiddenInMenu) return m;   // "Canais" só aparece rolando o menu
        m.add(Math.min(2, m.size()), channelLabel);
        return m;
    }

    private void menu(VgBrain.Screen s) {
        List<String> m = menuLabels();
        for (int i = 0; i < m.size(); i++) {
            String lab = m.get(i);
            VgBrain.Node n = leftMenu ? add(s, lab, 20, 120 + i * 110) : add(s, lab, 150 + i * 260, 40);
            n.selected = selectedFlags && lab.equals(tab);
            n.id = "com.youcine.tv:id/tab_" + i;
        }
    }

    private void content(VgBrain.Screen s) {
        if (realDepth >= 0) {
            String[] low = {"VOD", "Shorts", "Previsão", "Perfil"};
            for (int i = 0; i < 4; i++) add(s, low[i], 150 + i * 420, 1000).selected = selectedFlags && i == 0;
            if (tab.equals(homeTab()) && scrollPos >= realDepth) {
                add(s, "Livestream", 60, 330);
                for (int i = liveOnly ? 1 : 0; i < 3; i++) {
                    String nm = i == 0 ? "Youcine melhores momentos" : "Youcine Sport " + i;
                    VgBrain.Node img = new VgBrain.Node("", 60 + i * 420, 420, 440 + i * 420, 640);
                    img.id = imageClick ? "img:" + nm : "";
                    img.clickable = img.focusable = imageClick;
                    s.add(img);
                    VgBrain.Node tx = add(s, nm, 60 + i * 420, 660);
                    tx.clickable = tx.focusable = !imageClick;
                }
            }
            for (int i = 0; i < 4; i++) add(s, "Filme " + tab + i, 60 + i * 420, 800);
            return;
        }
        if (tab.equals(channelLabel)) {
            String[] cats = {"Abertos", "Esportes", "Notícias", "Infantil 24h", "Filmes 24h", "Melhores Momentos"};
            for (int i = 0; i < cats.length; i++) add(s, cats[i], 400 + (i % 3) * 450, 300 + (i / 3) * 300);
            return;
        }
        if (ymmCard && tab.equals(homeTab())) add(s, "YouCine Melhores Momentos", 400, 200);
        String[] titles = adversarialTitles
                ? new String[]{"Canais da Vida", "Depois", "Fechar Contas", "Ok Computer", "X-Men", "Tv Ao Vivo Doc", tab + " em alta"}
                : new String[]{"Vingadores", "Coringa", "Frozen", "Matrix", "Titanic", "Avatar", tab + " em alta"};
        for (int i = 0; i < titles.length; i++) add(s, titles[i], 400 + (i % 4) * 380, 300 + (i / 4) * 330);
    }

    private void popup(VgBrain.Screen s) {
        switch (pop) {
            case VIP:
                add(s, "Seja VIP e assista sem anúncios", 600, 300).clickable = false;
                add(s, "Assinar", 700, 600);
                add(s, lang.equals("en") ? "Close" : "Fechar", 1000, 600);
                break;
            case VIP_ICON: {
                add(s, "Promoção!", 700, 300).clickable = false;
                VgBrain.Node x = new VgBrain.Node("", 1300, 200, 1360, 260);
                x.id = "com.youcine.tv:id/iv_close";
                s.add(x);
                break;
            }
            case UPDATE:
                add(s, "Nova versão disponível", 600, 300).clickable = false;
                add(s, "Atualizar", 700, 600);
                add(s, "Agora não", 1000, 600);
                break;
            case RATE:
                add(s, "Gostou do YouCine? Avalie!", 600, 300).clickable = false;
                add(s, "Avaliar", 700, 600);
                add(s, "Mais tarde", 1000, 600);
                break;
            case NOTICE:
                add(s, "Aviso: novos canais adicionados", 600, 300).clickable = false;
                add(s, "OK", 800, 600);
                break;
            default:
        }
    }

    // ---------------- ações
    /** Clique (do bot ou da pessoa). Devolve false se o clique "não pegou". */
    boolean click(VgBrain.Screen s, int idx, boolean byBot, boolean tapFallback) {
        if (idx < 0 || idx >= s.nodes.size()) return false;
        if (byBot && flakyClick && !tapFallback && r.nextDouble() < 0.7) return false;
        VgBrain.Node n = s.nodes.get(idx);
        String lab = n.label();
        if (state == S.ANR) {
            if (lab.equals("Aguardar")) go(beforeError == S.CHANNEL_LIST ? S.CHANNEL_LIST : S.HOME);
            else { go(S.LAUNCHER); }
            return true;
        }
        if (state == S.PERMISSION) { go(S.SPLASH); return true; }
        if (state == S.ERROR) { go(S.SPLASH); return true; }
        if (state == S.LAUNCHER) { if (lab.equals("YouCine")) launch(); else go(S.SETTINGS_APP); return true; }
        if (pop != Pop.NONE && state == S.HOME) {
            String l = VgBrain.norm(lab);
            if (l.equals("fechar") || l.equals("close") || l.equals("agora nao") || l.equals("mais tarde") || l.equals("ok")
                    || n.id.endsWith("iv_close")) {
                pop = Pop.NONE;
                return true;
            }
            if (l.equals("assinar") || l.equals("avaliar")) { go(S.SETTINGS_APP); pop = Pop.NONE; return true; }
            if (l.equals("atualizar")) { pop = Pop.NONE; go(S.SPLASH); return true; }
            return true; // clique atrás do aviso não faz nada
        }
        switch (state) {
            case HOME: {
                if (realDepth >= 0) {
                    if (n.id.startsWith("img:")) lab = n.id.substring(4);
                    if (lab.equals("Youcine melhores momentos") || lab.equals("Livestream")) {
                        cardClicks++; go(S.PLAYER); fromChannels = true; return true;
                    }
                    if (lab.equals("VOD")) return true;
                    if (!n.clickable) return false;
                }
                if (ymmCard && lab.equals("YouCine Melhores Momentos")) { cardClicks++; if (cardLagMs > 0) { pendingCard = now + cardLagMs; return true; } go(S.CHANNEL_LIST); fromChannels = true; return true; }
                if (menuLabels().contains(lab)) {
                    tab = lab;
                    return true;
                }
                if (tab.equals(channelLabel)) { go(S.CHANNEL_LIST); fromChannels = true; return true; }
                go(S.DETAIL);
                fromChannels = false;
                return true;
            }
            case DETAIL:
                if (lab.equals("Assistir")) { go(S.PLAYER); fromChannels = false; }
                return true;
            case CHANNEL_LIST:
                if (lab.startsWith("Canal ")) { go(S.PLAYER); fromChannels = true; }
                return true;
            case SEARCH:
                return true;
            default:
                return true;
        }
    }

    void back() {
        if (pop != Pop.NONE && state == S.HOME) {
            if (pop != Pop.UPDATE) pop = Pop.NONE;
            return;
        }
        switch (state) {
            case PLAYER: go(realDepth >= 0 ? S.HOME : fromChannels ? S.CHANNEL_LIST : S.DETAIL); break;
            case CHANNEL_LIST: go(S.HOME); if (!ymmCard) tab = channelLabel; break;
            case DETAIL: case SEARCH: go(S.HOME); break;
            case HOME:
                if (!tab.equals(homeTab())) tab = homeTab(); // volta pra aba inicial
                else go(S.LAUNCHER);                     // sai do app
                break;
            case SETTINGS_APP: go(S.LAUNCHER); break;
            case ERROR: go(S.LAUNCHER); break;
            case ANR: go(S.LAUNCHER); break;
            default:
        }
    }

    void launch() {
        if (!installed) return;
        launches++;
        pop = Pop.NONE;
        fromChannels = false;
        if (launchLagMs > 0) { pendingLaunch = now + launchLagMs; return; }
        go(S.SPLASH);
    }

    void home() {
        pop = Pop.NONE;
        go(S.LAUNCHER);
    }
}
