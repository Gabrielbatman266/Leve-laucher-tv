package com.leve.launchertv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Cérebro do Bot VG: olha a tela (uma "foto" simples dos textos e botões) e decide o
 * próximo passo para a pessoa chegar — e ficar — na aba de CANAIS do YouCine.
 *
 * Não usa nada do Android: assim dá para testar no PC com milhares de telas falsas.
 * Quem tira a "foto" da tela e aperta os botões de verdade é o {@link VgBot}.
 *
 * Regras de ouro:
 *  1. Nunca atrapalha quem está ASSISTINDO (player aberto = não mexe em nada).
 *  2. Espera a pessoa parar de mexer antes de corrigir (não briga com o controle).
 *  3. Nunca fica em loop: limite de tentativas e de aberturas do YouCine.
 */
final class VgBrain {

    // ---------------------------------------------------------------- foto da tela

    static final class Node {
        String text = "", desc = "", id = "", cls = "";
        boolean clickable, focusable, selected, focused, checked, visible = true;
        int l, t, r, b;
        int parent = -1;

        Node() {
        }

        Node(String text, int l, int t, int r, int b) {
            this.text = text == null ? "" : text;
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
            this.clickable = true;
            this.focusable = true;
        }

        String label() {
            return text != null && !text.isEmpty() ? text : desc == null ? "" : desc;
        }

        private String nl;

        /** Rótulo já normalizado (calculado uma vez só: telas com milhares de itens). */
        String nlabel() {
            if (nl == null) nl = norm(label());
            return nl;
        }

        int cx() { return (l + r) / 2; }

        int cy() { return (t + b) / 2; }

        long area() { return (long) Math.max(0, r - l) * Math.max(0, b - t); }
    }

    static final class Screen {
        String pkg = "", cls = "";
        int width = 1920, height = 1080;
        boolean isHome;          // é a tela inicial de fábrica (outro launcher)
        boolean audio;          // está saindo som (canal/filme passando)
        final List<Node> nodes = new ArrayList<>();

        Node add(Node n) {
            nodes.add(n);
            return n;
        }
    }

    // ---------------------------------------------------------------- ações

    static final int NONE = 0, CLICK = 1, BACK = 2, LAUNCH = 3, SCROLL = 4, SCROLL_BACK = 5;

    static final class Action {
        final int type;
        final int node;
        final String why;

        Action(int type, int node, String why) {
            this.type = type;
            this.node = node;
            this.why = why;
        }

        @Override
        public String toString() {
            return (type == NONE ? "nada" : type == CLICK ? "clicar #" + node : type == BACK ? "voltar" : type == LAUNCH ? "abrir YouCine" : "rolar")
                    + " (" + why + ")";
        }
    }

    /** Um toque ensinado pela pessoa (modo "Ensinar o caminho"). */
    static final class Step {
        final String text, id, desc;
        final float rx, ry;     // posição relativa (0..1) na tela

        Step(String text, String id, String desc, float rx, float ry) {
            this.text = text == null ? "" : text;
            this.id = id == null ? "" : id;
            this.desc = desc == null ? "" : desc;
            this.rx = rx;
            this.ry = ry;
        }
    }

    // ---------------------------------------------------------------- tempos (ms)

    static final long MIN_GAP = 1200;          // entre duas ações do bot
    static final long LAUNCH_GAP = 6000;       // entre duas aberturas do YouCine
    static final long USER_GRACE = 4000;       // pessoa mexendo: espera
    static final long OTHER_APP_GRACE = 10000; // outro app aberto: espera antes de voltar
    static final long LOADING_LIMIT = 90000;   // tela carregando há muito tempo
    static final long FOCUS_REST = 6000;       // foco parado numa aba que não é canais
    static final int MAX_LAUNCHES = 6;         // aberturas em 2 minutos antes de dar um tempo
    static final long LAUNCH_WINDOW = 120000;
    static final long COOLDOWN = 60000;

    // ---------------------------------------------------------------- palavras

    /** Aba de canais (do mais certo para o menos certo). */
    static final String[] CHANNEL_WORDS = {
            "youcine melhores momentos", "melhores momentos youcine", "canais", "canais ao vivo", "tv ao vivo", "canal", "ao vivo", "melhores momentos", "tv online",
            "live tv", "channels", "canales", "tv en vivo", "en vivo", "live", "tv"};

    /** Outras abas do menu do YouCine. */
    static final String[] OTHER_TABS = {
            "inicio", "home", "principal", "filmes", "filme", "series", "serie", "animes", "anime", "novelas", "novela",
            "infantil", "kids", "desenhos", "documentarios", "doramas", "minha lista", "favoritos", "historico",
            "recomendacoes", "recomendados", "vod", "shorts", "previsao", "explorar", "buscar", "busca", "pesquisar", "procurar", "search", "configuracoes", "ajustes", "perfil", "conta", "eu",
            "movies", "tv shows", "shows", "peliculas", "mi lista", "lancamentos", "categorias", "esportes", "vip"};

    /** Botão "tentar de novo" em tela de erro. */
    static final String[] RETRY_WORDS = {
            "tentar novamente", "tentar de novo", "recarregar", "reconectar", "atualizar pagina", "retry",
            "try again", "reintentar", "reload"};

    /** Botões que fecham propaganda/aviso. Só valem se o texto for EXATAMENTE um destes. */
    static final String[] DISMISS_WORDS = {
            "fechar", "x", "×", "✕", "✖", "pular", "pular anuncio", "pular anúncio", "agora nao", "mais tarde",
            "depois", "lembrar depois", "cancelar", "nao", "nao, obrigado", "nao obrigado", "dispensar", "ignorar",
            "close", "skip", "skip ad", "not now", "later", "cancel", "no thanks", "dismiss", "cerrar", "omitir"};

    /** Botões de "entendi" (aviso sem opção de fechar). */
    static final String[] ACK_WORDS = {
            "ok", "entendi", "continuar", "aceito", "aceitar", "concordo", "prosseguir", "confirmar", "sim",
            "got it", "continue", "accept", "agree", "aceptar", "permitir", "allow", "permitir sempre",
            "durante o uso do app", "while using the app"};

    /** Avisos em que o ajudante NUNCA confirma: conta, pagamento, apagar. */
    static final String[] DANGER = {"sair da conta", "desvincul", "desconectar", "remocao", "remover", "excluir", "apagar",
            "pagamento", "pedido", "comprar", "renovacao", "senha", "log out", "logout", "payment", "adulto"};

    /** Telas de conta/pagamento: a pessoa pode estar digitando ou lendo com calma. */
    static final String[] CALM_CLASS = {"login", "account", "order", "pwd", "password", "phone", "email", "redemption", "exchange", "bind"};

    /** Avisos de que o canal não tocou. */
    static final String[] PLAY_ERROR = {"falha na reproducao", "problema de internet", "rede e anormal", "rede foi desconectada",
            "problema n reproducao", "falha na conexao"};

    static final String[] UPDATE_WORDS = {"atualizar", "atualizar agora", "update", "update now", "actualizar"};

    /** Janela de app travado (sistema). */
    static final String[] ANR_MARKS = {
            "nao esta respondendo", "nao responde", "isn't responding", "is not responding", "parou", "has stopped",
            "keeps stopping", "continua parando", "foi interrompido", "no responde", "se detuvo"};
    static final String[] ANR_WAIT = {"aguardar", "esperar", "wait"};
    static final String[] ANR_CLOSE = {"fechar app", "fechar o app", "fechar aplicativo", "fechar", "close app", "ok",
            "cerrar aplicacion", "cerrar"};

    /** Tela de vídeo (player). */
    static final String[] PLAYER_CLASS_MARKS = {"playaty", "playactivity", "player", "video", "exo", "ijk", "playback", "fullscreen", "vlc", "surface", "texture"};

    // ---------------------------------------------------------------- estado

    private final String youcinePkg;
    private List<Step> taught = new ArrayList<>();

    private long lastAction = -100000;
    private long lastLaunch = -100000;
    private final List<Long> launches = new ArrayList<>();
    private long cooldownUntil;
    static final long RECHECK = 45000;
    static final long INSIDE_LIMIT = 60000;
    private String pendingDismiss;
    private int channelsSig;
    private int sigDrift;
    private long believeSince = -1;
    private boolean pendingYmm, ymmInside;
    /** O app aberto pelo VG já é o "YouCine Melhores Momentos" (os canais): lá dentro não mexe. */
    boolean channelsApp;
    /** Modo calmo: só abre o app; lá dentro não clica em nada. */
    boolean calm;
    // proteção contra "abre e fecha": o Voltar saiu do app? então não usa mais Voltar no YouCine
    private long lastBackAt = -1, noBackUntil;
    // TV Box lenta: quanto esperar o YouCine aparecer / o menu carregar / o cartão abrir
    static final long SLOW_OPEN = 45000, SLOW_MENU = 60000, SLOW_CARD = 10000;
    private boolean seenSinceLaunch = true, inside, menuThisEntry;
    private static final String[] HOME_TABS = {"recomendacoes", "recomendados", "vod", "inicio", "home", "principal", "tela inicial", "para voce"};
    private long homeTabAt = -60000;
    private long enteredAt, cardClickAt = -1;
    private final java.util.Set<String> companions = new java.util.HashSet<>();
    private String chasedPkg = "";
    private long chasedAt;
    private boolean backFromYouCine;
    // relançar estando dentro do YouCine (travou/carregando/sem menu): no máximo 1 a cada 10 min
    private long lastInsideRelaunch = -600000;
    // já viu o YouCine "legível" (com menu)? app que não mostra texto: só observa
    private boolean seenReadable;
    private java.util.Set<String> ymmLabels = new java.util.HashSet<>();

    private static java.util.Set<String> labels(Screen s) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Node n : s.nodes) {
            if (!n.visible || n.nlabel().isEmpty()) continue;
            out.add(n.nlabel());
            if (out.size() >= 60) break;
        }
        return out;
    }

    private static double overlap(java.util.Set<String> a, java.util.Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        int k = 0;
        for (String x : a) if (b.contains(x)) k++;
        return k / (double) Math.min(a.size(), b.size());
    }
    private int cooldowns;
    private long lastUserActivity = -100000;
    private long lastBotAction = -100000;
    private long otherAppSince = -1;
    private String otherAppPkg = "";
    private long loadingSince = -1;
    private int backsWithoutMenu;
    private boolean believeInChannels;   // o bot (ou a pessoa) entrou em Canais
    private boolean insideChannels;      // dentro de uma tela que veio de Canais (lista/categoria)
    private String focusedOther = "";
    private long focusOtherSince = -1;
    private int stepIndex;
    private long anrSeenAt = -1;
    // conferência: depois de clicar em Canais, a tela precisa mudar (senão tenta de novo)
    private int verifySig;
    private long verifyAt = -1;
    private int verifyFails;
    /** Quantas vezes seguidas clicou na mesma aba sem efeito (o VgBot troca para "toque na tela"). */
    int sameClickRepeats;
    private int anrCount;
    String status = "";

    VgBrain(String youcinePkg) {
        this.youcinePkg = youcinePkg == null ? "" : youcinePkg;
    }

    void setTaught(List<Step> steps) {
        taught = steps == null ? new ArrayList<>() : new ArrayList<>(steps);
        stepIndex = 0;
    }

    boolean inChannels() {
        return believeInChannels;
    }

    // ---------------------------------------------------------------- texto

    static String norm(String s) {
        if (s == null) return "";
        String t = s.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return t;
        boolean ascii = true;
        for (int i = 0; i < t.length(); i++) if (t.charAt(i) > 127) { ascii = false; break; }
        if (!ascii) t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{Mn}+", "");
        // tira emoji/símbolos do começo e fim ("📺 Canais" -> "canais"), mantém × e ✕ sozinhos
        if (t.length() > 1) t = t.replaceAll("^[^\\p{L}\\p{N}]+|[^\\p{L}\\p{N}]+$", "");
        return t.replaceAll("\\s+", " ");
    }

    private static final java.util.Map<String[], String[]> NORMED = new java.util.IdentityHashMap<>();

    /** Listas de palavras já normalizadas (uma vez só). */
    private static synchronized String[] normed(String[] words) {
        String[] n = NORMED.get(words);
        if (n == null) {
            n = new String[words.length];
            for (int i = 0; i < words.length; i++) n[i] = norm(words[i]);
            NORMED.put(words, n);
        }
        return n;
    }

    private static boolean isOneOf(String normText, String[] words) {
        if (normText.isEmpty()) return false;
        for (String w : normed(words)) if (normText.equals(w)) return true;
        return false;
    }

    private static boolean containsAny(String normText, String[] words) {
        for (String w : normed(words)) if (normText.contains(w)) return true;
        return false;
    }

    /** Força de "isto é a aba de canais": 0 = não é; maior = mais certo. */
    static int channelScore(String label) {
        return channelScoreN(norm(label));
    }

    static int channelScoreN(String n) {
        if (isYmmN(n)) return 101;   // é por aqui que a família entra nos canais
        if (n.isEmpty() || n.length() > 30) return 0;
        String[] w = normed(CHANNEL_WORDS);
        for (int i = 0; i < w.length; i++) {
            if (n.equals(w[i])) return 100 - i;
        }
        // "Canais (120)", "Canais Abertos", "TV ao Vivo 24h"
        if (n.startsWith("canais") || n.startsWith("tv ao vivo") || n.startsWith("melhores momentos")) return 50;
        return 0;
    }

    /** "YouCine Melhores Momentos" (onde ficam todos os canais), com ou sem emoji/variações. */
    static boolean isYmmN(String n) {
        if (n.length() <= 80 && n.contains("youcine") && n.contains("melhores momentos")) return true;
        if (n.length() <= 45 && n.startsWith("youcine melhores")) return true;   // nome cortado na tela
        if (n.isEmpty() || n.length() > 45 || !n.contains("melhores momentos")) return false;
        String rest = n.replace("melhores momentos", "").replace("youcine", "").replace("you cine", "")
                .replace("-", "").replace(":", "").replace("|", "").trim();
        return rest.isEmpty() || rest.equals("tv") || rest.equals("canais") || rest.equals("ao vivo");
    }

    private int findYmm(Screen s) {
        int hidden = -1;
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            String yl = n.nlabel();
            if (!isYmmN(yl) || !(yl.contains("youcine") || (yl.equals("melhores momentos") && looksReal(s)))) continue;
            int target = i;
            if (!(n.clickable || n.focusable)) {
                // o nome é só um texto embaixo da imagem: quem recebe o clique é a imagem logo acima
                double best = Math.max(60, s.height * 0.08);
                for (int k = 0; k < s.nodes.size(); k++) {
                    Node c = s.nodes.get(k);
                    if (!c.clickable || !c.nlabel().isEmpty() || c.cx() < n.l - 40 && c.r < n.l || c.l > n.r) continue;
                    if (Math.abs(c.l - n.l) > s.width * 0.06) continue;
                    double gap = Math.abs(n.t - c.b);
                    if (c.t < n.t && gap < best) { best = gap; target = k; }
                }
            }
            if (banned(s.nodes.get(target))) continue;
            if (n.visible) return target;
            if (hidden < 0) hidden = target;   // fora da tela, mas já carregado: dá para clicar assim mesmo
        }
        return hidden;
    }

    /** Tela inicial do YouCine de verdade (Recomendações / Livestream). */
    private static boolean looksReal(Screen s) {
        for (Node n : s.nodes) if (n.nlabel().equals("recomendacoes") || n.nlabel().equals("livestream")) return true;
        return false;
    }

    private Action clickCard(Screen s, int ymm, long now) {
        if (now < cardPausedUntil) return none("cliquei no Melhores Momentos e ele não abriu");
        pendingYmm = true;
        // TV Box lenta: já clicou, dá tempo de abrir antes de clicar de novo
        if (cardClickAt >= 0 && now - cardClickAt < SLOW_CARD) return none("abrindo o Melhores Momentos: esperando");
        if (cardClickAt >= 0 && now - cardClickAt < 60000) {
            // o cartão não abriu: pode ter um aviso (só "OK") na frente
            int ok = findButton(s, ACK_WORDS);
            cardClickAt = -1;
            if (ok >= 0) return dismiss(s, ok, "aviso na frente do cartão: ok", now);
        }
        cardClickAt = now;
        if (++cardTries > 6) {
            cardTries = 0;
            cardPausedUntil = now + 120000;
        }
        return act(s, CLICK, ymm, "entrar em YouCine Melhores Momentos", now);
    }

    private int scrolls, scrollsBack;
    private long lastScroll = -60000, liveSince = -1, searchPausedUntil;
    private boolean pendingLive;
    private int searchRounds, cardTries;
    private long cardPausedUntil;
    private long adSince = -1, playErrSince = -1;

    private void resetSearch() {
        scrolls = 0;
        scrollsBack = 0;
        liveSince = -1;
        searchPausedUntil = 0;
        searchRounds = 0;
        cardTries = 0;
        cardPausedUntil = 0;
        homeTabAt = -60000;
    }

    /**
     * O cartão não está na tela: vai para Recomendações, desce até achar e, se não achar, abre "Livestream".
     * Nunca usa o Voltar (na tela inicial ele fecha o YouCine). null = não há o que procurar aqui.
     */
    private Action searchCard(Screen s, long now) {
        int home = -1;
        boolean atHome = false;
        String[] hs = normed(HOME_TABS);
        for (int h = 0; h < hs.length && home < 0; h++) {
            for (int i = 0; i < s.nodes.size(); i++) {
                Node n = s.nodes.get(i);
                if (!n.visible || !n.nlabel().equals(hs[h]) || !(n.clickable || n.focusable)) continue;
                home = i;
                atHome = n.selected || n.checked;
                break;
            }
        }
        if (home < 0 && scrolls == 0) return null;
        // procurou e não achou: para de mexer e deixa a pessoa usar (se o cartão aparecer, entra)
        if (searchRounds >= 1) return channelTab(s, tabBar(s)) >= 0 ? null : none("não achei o Melhores Momentos nesta tela");
        if (home >= 0 && !atHome && now - homeTabAt > 60000 && scrolls == 0) {
            homeTabAt = now;
            return act(s, CLICK, home, "ir para o início do YouCine", now);
        }
        if (now < searchPausedUntil) return channelTab(s, tabBar(s)) >= 0 ? null : none("não achei o Melhores Momentos: tento de novo já já");
        if (now - homeTabAt < 5000) return none("início do YouCine carregando");
        if (scrollsBack > 0) {
            scrollsBack--;
            if (scrollsBack == 0) { searchRounds++; scrolls = 0; searchPausedUntil = now + 15000; homeTabAt = -60000; }
            return act(SCROLL_BACK, -1, "voltar para o alto da tela", now);
        }
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if (!n.visible || !n.nlabel().equals("livestream") || banned(n)) continue;
            if (liveSince < 0) liveSince = now;
            if (now - liveSince < 6000) return none("Livestream carregando");
            if (now - liveSince < 60000) {
                liveSince = now - 60000;   // só uma tentativa por busca
                pendingLive = true;
                return act(s, CLICK, i, "abrir Livestream", now);
            }
        }
        if (now - lastScroll < 2500) return none("procurando o Melhores Momentos");
        if (scrolls < 5) {
            scrolls++;
            lastScroll = now;
            return act(SCROLL, -1, "descer para achar o Melhores Momentos", now);
        }
        scrollsBack = scrolls;
        return none("não achei descendo: volta para o alto");
    }

    /** Botões que nunca são o cartão dos canais (ao aprender). */
    static boolean isControl(String n) {
        return isOneOf(n, DISMISS_WORDS) || isOneOf(n, ACK_WORDS) || isOneOf(n, RETRY_WORDS) || isOneOf(n, UPDATE_WORDS)
                || isOneOf(n, HOME_TABS) || n.contains("vip") || containsAny(n, DANGER);
    }

    static boolean isOtherTab(String label) {
        return isOneOf(norm(label), OTHER_TABS);
    }

    static boolean isOtherTabN(String n) {
        return isOneOf(n, OTHER_TABS);
    }

    // ---------------------------------------------------------------- análise da tela

    boolean isYouCine(Screen s) {
        String p = s.pkg == null ? "" : s.pkg.toLowerCase(Locale.ROOT);
        if (!youcinePkg.isEmpty() && p.equals(youcinePkg.toLowerCase(Locale.ROOT))) return true;
        return p.contains("youcine") || p.contains("myfamilycinema") || p.contains("my.family.cinema");
    }

    /** Tem um vídeo (mesmo pequeno) na tela. */
    static boolean hasVideo(Screen s) {
        for (Node n : s.nodes) {
            if (n.cls != null && (n.cls.contains("SurfaceView") || n.cls.contains("TextureView"))
                    && (n.r - n.l) * (long) (n.b - n.t) > s.width * (long) s.height / 10) return true;
        }
        return false;
    }

    static boolean isPlayer(Screen s) {
        String c = norm(s.cls);
        for (String m : PLAYER_CLASS_MARKS) if (c.contains(m) && !c.contains("list")) return true;
        long screen = (long) s.width * s.height;
        for (Node n : s.nodes) {
            String nc = norm(n.cls);
            if (n.visible && (nc.contains("surfaceview") || nc.contains("textureview") || nc.contains("playerview")
                    || nc.contains("videoview")) && n.area() * 2 > screen) return true;
        }
        return false;
    }

    private static final ThreadLocal<java.util.Set<String>> EXTRA = new ThreadLocal<>();

    private static boolean extraTab(String nlab) {
        java.util.Set<String> e = EXTRA.get();
        return e != null && e.contains(nlab);
    }

    /** Nós que parecem o menu de abas (3+ abas alinhadas numa linha ou coluna). */
    List<Integer> tabBar(Screen s) {
        java.util.Set<String> extra = new java.util.HashSet<>();
        for (Step st : taught) { extra.add(norm(st.text)); extra.add(norm(st.desc)); }
        extra.remove("");
        EXTRA.set(extra);
        try {
            return tabBarImpl(s);
        } finally {
            EXTRA.remove();
        }
    }

    static List<Integer> tabBarImpl(Screen s) {
        List<Integer> cand = new ArrayList<>();
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if (!n.visible) continue;
            String lab = n.nlabel();
            if (channelScoreN(lab) > 0 || isOtherTabN(lab) || extraTab(lab)) cand.add(i);
        }
        if (cand.size() < 3) return new ArrayList<>();
        // agrupa por linha (mesma altura) ou coluna (mesma esquerda)
        List<Integer> best = new ArrayList<>();
        for (int a : cand) {
            Node na = s.nodes.get(a);
            List<Integer> row = new ArrayList<>(), col = new ArrayList<>();
            for (int b : cand) {
                Node nb = s.nodes.get(b);
                if (Math.abs(nb.cy() - na.cy()) <= Math.max(20, s.height / 25)) row.add(b);
                if (Math.abs(nb.l - na.l) <= Math.max(20, s.width / 30)) col.add(b);
            }
            if (row.size() > best.size()) best = row;
            if (col.size() > best.size()) best = col;
        }
        if (best.size() < 3) return new ArrayList<>();
        // um menu de verdade tem pelo menos uma aba conhecida que não é canais
        int others = 0;
        for (int i : best) if (isOtherTabN(s.nodes.get(i).nlabel())) others++;
        return others >= 2 ? best : new ArrayList<>();
    }

    /** Melhor "Canais" da tela: preferindo o do menu. */
    static int channelTab(Screen s, List<Integer> bar) {
        int best = -1, bestScore = 0;
        for (int i : bar) {
            int sc = channelScoreN(s.nodes.get(i).nlabel());
            if (sc > bestScore) { bestScore = sc; best = i; }
        }
        return best;
    }

    private int findButton(Screen s, String[] words) {
        if ((words == ACK_WORDS || words == UPDATE_WORDS) && containsAny(allText(s), DANGER)) return -1;
        String[] ws = normed(words);
        for (String nw : ws) {
            for (int i = 0; i < s.nodes.size(); i++) {
                Node n = s.nodes.get(i);
                if (!n.visible || !(n.clickable || n.focusable)) continue;
                if (banned(n)) continue;
                String lab = n.nlabel();
                if (lab.equals(nw)) return i;
            }
        }
        return -1;
    }

    // ---- botões que o bot já apertou várias vezes sem efeito (ex.: letra X do teclado)
    private final java.util.Map<String, Long> bannedUntil = new java.util.HashMap<>();
    private String lastClickKey = "";
    private int lastClickRepeats;
    private long now;

    private static String key(Node n) {
        return n.nlabel() + "|" + n.id + "|" + (n.cx() / 50) + "," + (n.cy() / 50);
    }

    private boolean banned(Node n) {
        Long u = bannedUntil.get(key(n));
        return u != null && now < u;
    }

    /** Fechar de verdade: "X" só vale no alto da tela, perto do canto (não a letra X do teclado). */
    private static boolean xLike(String lab) {
        return lab.equals("x") || lab.equals("×") || lab.equals("✕") || lab.equals("✖");
    }

    private int findClose(Screen s, boolean strongOnly) {
        String[] strong = normed(STRONG_DISMISS);
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if (!n.visible || !(n.clickable || n.focusable) || banned(n)) continue;
            String lab = n.nlabel();
            if (xLike(lab)) {
                boolean corner = s.width <= 0 || s.height <= 0 || (n.cx() > s.width * 0.55 && n.cy() < s.height * 0.45);
                if (corner) return i;
                continue;
            }
            for (String w : strong) if (lab.equals(w)) return i;
        }
        int id = closeById(s);
        if (id >= 0 && !banned(s.nodes.get(id))) return id;
        return -1;
    }

    /** Fecham propaganda com certeza (nenhum filme se chama assim). */
    static final String[] STRONG_DISMISS = {
            "fechar", "pular", "pular anuncio", "agora nao", "mais tarde", "lembrar depois", "nao, obrigado",
            "nao obrigado", "dispensar", "close", "skip", "skip ad", "not now", "later", "no thanks", "dismiss",
            "cerrar", "omitir", "ahora no", "mas tarde"};

    /** Botão de fechar sem texto: "X" pequeno no canto (id close/btn_close/iv_close). */
    private static int closeById(Screen s) {
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if (!n.visible || !(n.clickable || n.focusable)) continue;
            String id = norm(n.id);
            String d = norm(n.desc);
            if (!n.nlabel().isEmpty() && !n.nlabel().equals(d)) continue;
            if (id.endsWith("close") || id.endsWith("_close") || id.contains("btn_close") || id.contains("iv_close") || id.contains("ivclose")
                    || id.contains("skip") || d.equals("fechar") || d.equals("close")) return i;
        }
        return -1;
    }

    private static String allText(Screen s) {
        StringBuilder sb = new StringBuilder();
        for (Node n : s.nodes) {
            if (!n.visible) continue;
            if (sb.length() > 4000) break;
            sb.append(' ').append(n.nlabel());
        }
        return sb.toString();
    }

    private static int textCount(Screen s) {
        int c = 0;
        for (Node n : s.nodes) if (n.visible && !n.label().trim().isEmpty()) c++;
        return c;
    }

    private static String sel(Screen s, List<Integer> bar) {
        for (int i : bar) {
            Node n = s.nodes.get(i);
            if (n.selected || n.checked) return n.label();
        }
        // aba ensinada (nome desconhecido) fora do menu reconhecido
        return null;
    }

    private static String focused(Screen s, List<Integer> bar) {
        for (int i : bar) {
            Node n = s.nodes.get(i);
            if (n.focused) return n.label();
        }
        return null;
    }

    // ---------------------------------------------------------------- eventos da pessoa

    /**
     * A pessoa tocou/clicou em algo (vem da acessibilidade). Cliques logo depois de uma ação
     * do próprio bot são do bot e não contam.
     */
    void onUserClick(String label, long now) {
        if (now - lastBotAction < 800) return;
        lastUserActivity = now;
        if (label == null) return;
        pendingYmm = false;   // a pessoa clicou em outra coisa: a próxima tela não é a dos canais
        if (channelScore(label) > 0 || isTaughtTarget(label)) {
            believeInChannels = true;
            insideChannels = false;
            channelsSig = 0;
            if (isYmmN(norm(label)) || isTaughtTarget(label)) pendingYmm = true;
        } else if (isOtherTab(label)) {
            believeInChannels = false;
            insideChannels = false;
            stepIndex = 0;
        } else if (believeInChannels) {
            // clicou num canal/categoria dentro de Canais: deixa a pessoa assistir
            insideChannels = true;
        }
    }

    /** A pessoa apertou alguma tecla do controle. */
    void onUserKey(long now) {
        if (now - lastBotAction < 800) return;
        lastUserActivity = now;
    }

    // ---------------------------------------------------------------- decisão

    private Action act(int type, int node, String why, long now) {
        return act(null, type, node, why, now);
    }

    private Action act(Screen s, int type, int node, String why, long now) {
        if (type == CLICK && s != null && node >= 0 && node < s.nodes.size()) {
            String k = key(s.nodes.get(node));
            if (k.equals(lastClickKey)) lastClickRepeats++;
            else { lastClickKey = k; lastClickRepeats = 1; }
            sameClickRepeats = lastClickRepeats - 1;
            // o mesmo botão 4x seguidas sem mudar nada: deixa de lado por 1 minuto
            if (lastClickRepeats >= 4 && !why.startsWith("ir para")) {
                bannedUntil.put(k, now + 60000);
                lastClickRepeats = 0;
            }
        } else if (type != NONE) {
            lastClickKey = "";
            lastClickRepeats = 0;
            sameClickRepeats = 0;
        }
        if (type != NONE) {
            lastAction = now;
            lastBotAction = now;
            if (type == LAUNCH) {
                seenSinceLaunch = false;
                inside = false;
                cardClickAt = -1;
                lastLaunch = now;
                launches.add(now);
                believeInChannels = false;
                insideChannels = false;
                ymmInside = false;
                pendingYmm = false;
                stepIndex = 0;
                backsWithoutMenu = 0;
            }
        }
        status = why;
        return new Action(type, node, why);
    }

    private Action none(String why) {
        status = why;
        return new Action(NONE, -1, why);
    }

    /** O YouCine abriu direito até o menu com Canais: as aberturas anteriores não eram loop. */
    private void launchesOk(long now) {
        if (now - lastLaunch > 3000) { launches.clear(); cooldowns = 0; cooldownUntil = 0; }
    }

    private boolean canLaunch(long now) {
        if (now < cooldownUntil) return false;
        while (!launches.isEmpty() && now - launches.get(0) > LAUNCH_WINDOW) launches.remove(0);
        if (launches.size() >= MAX_LAUNCHES) {
            // cada vez espera mais (1, 2, 4, 8 min) — YouCine sumido não vira loop
            cooldowns++;
            cooldownUntil = now + COOLDOWN * (1L << Math.min(3, cooldowns - 1));
            launches.clear();
            return false;
        }
        if (launches.isEmpty() && now - lastLaunch > 10 * 60000) cooldowns = 0;
        return now - lastLaunch >= LAUNCH_GAP;
    }

    private Action launch(String why, long now) {
        if (!canLaunch(now)) return none(now < cooldownUntil ? "YouCine não abre: esperando 1 minuto" : "esperando para abrir de novo");
        return act(LAUNCH, -1, why, now);
    }

    Action decide(Screen s, long now) {
        this.now = now;
        if (s == null) return none("sem tela");
        if (now - lastAction < MIN_GAP) return none("calma (acabou de agir)");
        String pkg = s.pkg == null ? "" : s.pkg;
        String text = allText(s);

        // ---- janela de app travado / fechou (do sistema)
        if ((pkg.equals("android") || pkg.contains("systemui") || pkg.isEmpty()) && containsAny(text, ANR_MARKS)) {
            boolean recent = anrSeenAt >= 0 && now - anrSeenAt < 60000;
            anrSeenAt = now;
            anrCount = recent ? anrCount + 1 : 1;
            int b = anrCount == 1 ? findButton(s, ANR_WAIT) : -1;
            if (b < 0) b = findButton(s, ANR_CLOSE);
            if (b >= 0) return act(s, CLICK, b, anrCount == 1 ? "YouCine travou: aguardar" : "YouCine travou de novo: fechar", now);
            return act(BACK, -1, "janela de erro sem botão", now);
        }

        // ---- permissões (o YouCine pede na primeira vez)
        if (pkg.contains("permissioncontroller") || (pkg.contains("packageinstaller") && containsAny(text, new String[]{"permitir", "allow"}))) {
            int b = findButton(s, new String[]{"permitir", "durante o uso do app", "allow", "while using the app", "permitir sempre"});
            if (b >= 0) return act(s, CLICK, b, "permitir o que o YouCine pediu", now);
            return none("pedido de permissão");
        }

        // ---- instalador (atualização do YouCine): deixa a pessoa decidir
        if (pkg.contains("packageinstaller") || pkg.contains("installer")) {
            otherAppSince = -1;
            return none("instalador aberto: esperando");
        }

        boolean exited = pkg.equals("com.leve.launchertv") || (s.isHome && !isYouCine(s));
        if (exited && backFromYouCine && lastBackAt >= 0 && now - lastBackAt < 5000) {
            // o Voltar fechou o YouCine: nunca mais Voltar dentro dele (por 30 min)
            noBackUntil = now + 30 * 60000L;
            status = "o Voltar fechava o YouCine: desligado";
        }
        if (exited) backFromYouCine = false;
        if (!isYouCine(s)) {
            if (exited) inside = false;
        } else {
            seenSinceLaunch = true;
            if (!inside) { inside = true; enteredAt = now; menuThisEntry = false; resetSearch(); }
        }

        // ---- o próprio Leve: a tela VG abre o YouCine sozinha
        if (pkg.equals("com.leve.launchertv")) {
            otherAppSince = -1;
            return none("tela do Leve");
        }

        // ---- volume / notificações por cima: não mexe
        if (pkg.contains("systemui") || pkg.contains("inputmethod") || pkg.contains("keyboard")) return none("painel do sistema");

        // tela que o Android não deixa ler (vídeo, tela protegida, troca de app): não é "outro app"
        if (pkg.isEmpty()) return none("tela sem leitura: esperando");

        if (!isYouCine(s)) {
            if (s.isHome) {
                otherAppSince = -1;
                if (!seenSinceLaunch && now - lastLaunch < SLOW_OPEN) return none("YouCine abrindo (TV Box lenta): esperando");
                return launch("tela inicial de fábrica: abrir YouCine", now);
            }
            if (!pkg.equals(otherAppPkg)) {
                otherAppPkg = pkg;
                otherAppSince = now;
            }
            long since = now - otherAppSince;
            long idle = now - lastUserActivity;
            // no VG só dá para abrir o YouCine: se este app volta logo depois de abrir o YouCine, faz parte dele
            if (companions.contains(pkg)) return none("app que faz parte do YouCine (" + pkg + "): deixa");
            if (!pkg.contains("settings") && pkg.equals(chasedPkg) && lastLaunch - chasedAt <= 2000
                    && otherAppSince - lastLaunch < 60000) {
                companions.add(pkg);
                return none("app que faz parte do YouCine (" + pkg + "): deixa");
            }
            if (since >= OTHER_APP_GRACE && idle >= USER_GRACE) {
                Action a = launch("outro app aberto (" + pkg + "): voltar ao YouCine", now);
                if (a.type == LAUNCH) {
                    chasedPkg = pkg;
                    chasedAt = now;
                    otherAppPkg = "";
                }
                return a;
            }
            return none("outro app aberto (" + pkg + "): esperando");
        }
        otherAppSince = -1;
        otherAppPkg = "";

        // ================= dentro do YouCine =================

        if (calm) return none("modo calmo: só abre, não mexe");

        // app "YouCine Melhores Momentos" separado: ele mesmo é a tela dos canais
        if (channelsApp && pkg.equals(youcinePkg)) {
            int r = findButton(s, RETRY_WORDS);
            if (r >= 0) return act(s, CLICK, r, "erro: tentar de novo", now);
            int c = findClose(s, true);
            if (c >= 0) return dismiss(s, c, "fechar propaganda", now);
            return none("no YouCine Melhores Momentos (canais)");
        }

        // 1. assistindo: nunca atrapalha
        String cn = norm(s.cls);
        // propaganda de tela cheia (Google): fecha no X; se não tem X que dê para ver, Voltar depois de 12 s
        if (cn.endsWith("adactivity")) {
            if (adSince < 0) adSince = now;
            int x = findClose(s, false);
            if (x >= 0) return act(s, CLICK, x, "fechar propaganda", now);
            if (now - adSince < 12000) return none("propaganda: esperando poder fechar");
            adSince = now;
            return act(BACK, -1, "sair da propaganda", now);
        }
        adSince = -1;

        // canal que não toca: sem som e com aviso de falha por 45 s = sai e entra de novo
        if (isPlayer(s) && !s.audio && containsAny(text, PLAY_ERROR)) {
            if (playErrSince < 0) playErrSince = now;
            if (now - playErrSince >= 45000 && now - lastUserActivity >= 15000) {
                playErrSince = -1;
                return act(BACK, -1, "o canal não tocou: entrar de novo", now);
            }
        } else playErrSince = -1;

        // tela inicial com trailer/vídeo no fundo: ainda não é o canal
        boolean homeTrailer = !ymmInside && !pendingYmm && !cn.contains("play") && !cn.contains("live") && looksReal(s)
                && (findYmm(s) >= 0 || !tabBar(s).isEmpty());
        if (!homeTrailer) if (isPlayer(s) || (s.audio && tabBar(s).isEmpty())) {
            pendingLive = false;
            loadingSince = -1;
            backsWithoutMenu = 0;
            return none("assistindo");
        }

        // 2. erro de internet / carregamento: tentar de novo
        int retry = findButton(s, RETRY_WORDS);
        if (retry >= 0) return act(s, CLICK, retry, "erro: tentar de novo", now);

        List<Integer> bar = tabBar(s);
        boolean smallScreen = textCount(s) <= 12;

        // o "fechar" anterior abriu outra coisa (era um filme chamado "Depois"?): nunca mais
        if (pendingDismiss != null) {
            if (bar.isEmpty() && !smallScreen) bannedUntil.put(pendingDismiss, now + 30 * 60000L);
            pendingDismiss = null;
        }

        // 3. propaganda / aviso por cima: botões que só servem para fechar
        int pop = findClose(s, !(smallScreen || bar.isEmpty() || verifyFails > 0));
        if (pop >= 0) return dismiss(s, pop, "fechar aviso/propaganda", now);
        if (!smallScreen) {
            int dlg = dialogButton(s, bar);
            if (dlg >= 0) return dismiss(s, dlg, "aviso por cima: ok", now);
        }
        if (smallScreen || verifyFails > 0) {
            // aviso sem "fechar" (só OK) — ou a aba de canais não pegou porque tem algo na frente
            int weak = smallScreen ? findButton(s, DISMISS_WORDS) : -1;
            if (weak >= 0) return dismiss(s, weak, "fechar aviso", now);
            int ack = findButton(s, ACK_WORDS);
            if (ack >= 0) return dismiss(s, ack, "aviso: ok", now);
            int upd = findButton(s, UPDATE_WORDS);
            if (upd >= 0 && (bar.isEmpty() || verifyFails > 1)) return act(s, CLICK, upd, "YouCine pediu atualização", now);
            if (verifyFails > 1 && !bar.isEmpty()) {
                verifyFails = 0;
                return back("algo na frente da aba de canais: voltar", now);
            }
        }

        long idle = now - lastUserActivity;

        // 4. com o menu de abas na tela
        if (!bar.isEmpty()) {
            loadingSince = -1;
            backsWithoutMenu = 0;
            seenReadable = true;
            menuThisEntry = true;
            insideChannels = false;
            if (ymmInside) believeInChannels = false;   // saiu do Melhores Momentos: voltou pro menu
            ymmInside = false;
            pendingYmm = false;
            // cartão ensinado pela pessoa (na TV ele é só imagem, sem nome): vai pro início e clica nele
            int tc = taughtNode(s);
            if (tc >= 0 && !bar.contains(tc) && stepIndex >= taught.size() && findYmm(s) < 0) {
                believeInChannels = false;
                verifyAt = -1;
                if (idle < USER_GRACE) return none("pessoa mexendo: esperando");
                if (cardClickAt < 0 || now - cardClickAt >= SLOW_CARD) {
                    if (now - homeTabAt > 30000) {
                        homeTabAt = now;
                        for (int i : bar) {
                            Node n = s.nodes.get(i);
                            if (!isOneOf(n.nlabel(), HOME_TABS)) continue;
                            if (n.selected || n.checked) break;
                            return act(s, CLICK, i, "ir para o início do YouCine", now);
                        }
                    }
                    if (now - homeTabAt < 5000) return none("início do YouCine carregando");
                }
                return clickCard(s, tc, now);
            }
            String selected = sel(s, bar);
            int taughtSel = taughtSelected(s);
            if (taughtSel >= 0) selected = s.nodes.get(taughtSel).label();
            // conferência do último clique em Canais
            if (verifyAt >= 0 && now - verifyAt >= 2800) {
                int sigNow = contentSig(s, bar);
                boolean worked = selected != null
                        ? channelScore(selected) > 0 || isTaughtTarget(selected)
                        : sigNow != verifySig || (channelsSig != 0 && sigNow == channelsSig);
                if (worked && selected == null) channelsSig = sigNow;
                sigDrift = 0;
                verifyFails = worked ? 0 : verifyFails + 1;
                believeInChannels = worked;
                verifyAt = -1;
                if (!worked && verifyFails >= 2) {
                    // tenta tirar o que estiver na frente antes de clicar de novo
                    return decideAfterFail(s, now);
                }
            } else if (selected != null) {
                believeInChannels = channelScore(selected) > 0 || isTaughtTarget(selected);
            } else if (believeInChannels && channelsSig == 0 && idle >= USER_GRACE) {
                channelsSig = contentSig(s, bar);
            } else if (believeInChannels && channelsSig != 0 && idle >= USER_GRACE) {
                // aba sem marcação: se o conteúdo mudou e não voltou, alguém trocou de aba
                if (contentSig(s, bar) != channelsSig) {
                    if (++sigDrift >= 2) { believeInChannels = false; sigDrift = 0; }
                } else sigDrift = 0;
            }
            String foc = focused(s, bar);
            if (foc != null && isOtherTab(foc) && selected == null) {
                if (!foc.equals(focusedOther)) { focusedOther = foc; focusOtherSince = now; }
                if (now - focusOtherSince >= FOCUS_REST) believeInChannels = false;
            } else {
                focusedOther = "";
                focusOtherSince = -1;
            }
            if (!believeInChannels) believeSince = -1;
            if (believeInChannels && verifyAt < 0 && selected == null && idle >= RECHECK
                    && now - lastBotAction >= RECHECK) {
                // aba sem marcação: de tempos em tempos clica de novo em Canais (se já estava, nada muda)
                int tab = taughtNode(s);
                if (tab < 0) tab = channelTab(s, bar);
                if (tab >= 0) {
                    verifySig = contentSig(s, bar);
                    verifyAt = now;
                    return act(s, CLICK, tab, "conferir a aba de canais", now);
                }
            }
            if (believeInChannels && verifyAt < 0) {
                if (believeSince < 0) believeSince = now;
                if (now - believeSince >= 20000) launchesOk(now);
                sameClickRepeats = 0;
                return none("na aba de canais");
            }
            if (verifyAt >= 0) return none("conferindo se entrou em canais");
            if (idle < USER_GRACE) return none("pessoa mexendo: esperando");
            int tab = taughtNode(s);
            if (tab < 0) tab = channelTab(s, bar);
            // "YouCine Melhores Momentos" é um cartão em Recomendações → Livestream: é a entrada dos canais
            boolean tabIsYmm = tab >= 0 && isYmmN(s.nodes.get(tab).nlabel());
            boolean taughtHere = taughtNode(s) >= 0;
            if (!tabIsYmm) {
                int ymm = findYmm(s);
                if (ymm >= 0 && !bar.contains(ymm)) return clickCard(s, ymm, now);
                if (!taughtHere && (tab < 0 || looksReal(s))) {
                    Action a = searchCard(s, now);
                    if (a != null) return a;
                }
            }
            if (tab >= 0) {
                if (verifyFails >= 6) {
                    verifyFails = 0;
                    return insideRelaunch("a aba de canais não abre: abrir o YouCine de novo", now);
                }
                verifySig = contentSig(s, bar);
                verifyAt = now;
                // caminho ensinado que é um cartão (não uma aba): a tela que abrir são os canais
                if (!taught.isEmpty() && !bar.contains(tab) && stepIndex >= taught.size()) pendingYmm = true;
                return act(s, CLICK, tab, verifyFails > 0 ? "ir para canais (tentativa " + (verifyFails + 1) + ")" : "ir para a aba de canais", now);
            }
            return back("menu sem a aba de canais", now);
        }

        // 5. sem menu: dentro de Canais (lista/categoria) = deixa
        if (pendingLive && textCount(s) > 2) {
            pendingLive = false;
            pendingYmm = true;   // página Livestream: se o cartão estiver aqui entra nele, senão fica nela
            cardClickAt = -1;
            int y = findYmm(s);
            if (y >= 0) return clickCard(s, y, now);
        }
        if (scrolls > 0 && now - lastScroll < 20000 && !pendingYmm && !ymmInside && idle >= USER_GRACE) {
            // desceu tanto que o menu sumiu da tela: continua a busca
            int y = findYmm(s);
            if (y >= 0) return clickCard(s, y, now);
            Action a = searchCard(s, now);
            if (a != null) return a;
        }
        if (pendingYmm && textCount(s) <= 2) return none("abrindo os canais");
        if (pendingYmm) {
            // abriu o Melhores Momentos: é aqui que estão os canais
            pendingYmm = false;
            if (textCount(s) > 2) {
                ymmInside = true;
                insideChannels = true;
                believeInChannels = true;
                ymmLabels = labels(s);
            }
        }
        if (ymmInside) {
            // continua dentro enquanto a tela parece a do Melhores Momentos (ou a pessoa está mexendo)
            if (overlap(labels(s), ymmLabels) >= 0.3 || hasVideo(s) || idle < USER_GRACE + 2000) return none("nos canais (YouCine Melhores Momentos)");
            ymmInside = false;
            insideChannels = false;
            believeInChannels = false;
        }
        if (insideChannels) {
            if (now - lastUserActivity < INSIDE_LIMIT) return none("dentro de canais");
            insideChannels = false;   // ficou parado fora do player: volta pro menu de Canais
        }

        // 6. caminho ensinado (passo a passo)
        int t = taughtNode(s);
        if (t >= 0 && idle >= USER_GRACE && stepIndex >= taught.size()) pendingYmm = true;   // último passo = canais
        if (t >= 0 && idle >= USER_GRACE) return act(s, CLICK, t, "caminho ensinado: passo " + (stepIndex + 1), now);

        // 7. "Canais" solto na tela (ex.: atalho grande na tela inicial do YouCine)
        int lone = -1, loneScore = 0;
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if (!n.visible || !(n.clickable || n.focusable)) continue;
            int sc = channelScore(n.label());
            if (sc > loneScore && sc >= 50) { loneScore = sc; lone = i; }
        }
        if (lone >= 0 && idle >= USER_GRACE && (textCount(s) <= 40 || loneScore >= 101)) {
            believeInChannels = true;
            if (loneScore >= 101) pendingYmm = true;
            return act(s, CLICK, lone, "atalho de canais", now);
        }

        // 8. carregando (quase nada na tela)
        if (textCount(s) <= 2) {
            if (loadingSince < 0) loadingSince = now;
            if (menuThisEntry) return none("tela só com imagem (vídeo?): deixa");
            if (now - loadingSince < LOADING_LIMIT) return none("carregando");
            if (!seenReadable) return none("YouCine aberto (tela sem texto): só olhando");
            loadingSince = -1;
            return insideRelaunch("travou carregando: abrir de novo", now);
        }
        loadingSince = -1;

        // 9. outra tela do YouCine (filme, busca, configurações…): volta pro menu
        if (idle < USER_GRACE + 2000) return none("pessoa mexendo em outra tela: esperando");
        if (!seenReadable) return none("tela do YouCine que o ajudante não conhece: deixa");
        if (hasVideo(s)) return none("vídeo na tela: deixa");
        if (idle < 120000 && containsAny(cn, CALM_CLASS)) return none("tela de conta: esperando a pessoa");
        if (!menuThisEntry && now - enteredAt < SLOW_MENU) return none("YouCine carregando (TV Box lenta): esperando");
        if (backsWithoutMenu >= 4) {
            backsWithoutMenu = 0;
            return insideRelaunch("não achou o menu: abrir de novo", now);
        }
        backsWithoutMenu++;
        return back("voltar para o menu", now);
    }

    /** Voltar dentro do YouCine — a não ser que já tenha visto o Voltar fechar o app. */
    private Action back(String why, long now) {
        if (now < noBackUntil) return none(why + " (sem Voltar: ele fechava o YouCine)");
        lastBackAt = now;
        backFromYouCine = true;
        return act(BACK, -1, why, now);
    }

    /** Reabrir o YouCine estando dentro dele: raro (1 vez a cada 10 min), senão vira "abre e fecha". */
    private Action insideRelaunch(String why, long now) {
        if (now - lastInsideRelaunch < 10 * 60000L) return none(why + " (esperando: já reabriu há pouco)");
        lastInsideRelaunch = now;
        return launch(why, now);
    }

    /** "OK"/"Entendi" logo abaixo de um texto de aviso (texto longo que não é botão). */
    private int dialogButton(Screen s, List<Integer> bar) {
        if (containsAny(allText(s), DANGER)) return -1;
        String[] ack = normed(ACK_WORDS);
        String[] weak = normed(DISMISS_WORDS);
        for (int i = 0; i < s.nodes.size(); i++) {
            Node b = s.nodes.get(i);
            if (!b.visible || !(b.clickable || b.focusable) || banned(b) || bar.contains(i)) continue;
            String lab = b.nlabel();
            boolean hit = false;
            for (String w : ack) if (lab.equals(w)) { hit = true; break; }
            if (!hit) for (String w : weak) if (lab.equals(w) && lab.length() > 1) { hit = true; break; }
            if (!hit) continue;
            for (Node t : s.nodes) {
                if (t == b || !t.visible || t.clickable || t.focusable) continue;
                if (t.label().length() < 15) continue;
                int dy = b.cy() - t.cy();
                if (dy > 0 && dy < 450 && Math.abs(b.cx() - t.cx()) < 600) return i;
            }
        }
        return -1;
    }

    private Action dismiss(Screen s, int node, String why, long now) {
        pendingDismiss = key(s.nodes.get(node));
        // fechar um aviso muda a tela: a conferência da aba de canais recomeça do zero
        verifyAt = -1;
        believeInChannels = false;
        channelsSig = 0;
        return act(s, CLICK, node, why, now);
    }

    /** A aba de canais não pegou: procura algo na frente (aviso) para tirar. */
    private Action decideAfterFail(Screen s, long now) {
        int pop = findClose(s, false);
        if (pop >= 0) return dismiss(s, pop, "fechar o que está na frente", now);
        int ack = findButton(s, ACK_WORDS);
        if (ack >= 0) return dismiss(s, ack, "aviso na frente: ok", now);
        if (verifyFails == 2 || verifyFails == 4) return back("algo na frente: voltar", now);
        return none("tentar de novo daqui a pouco");
    }

    /** Aba ensinada que está marcada como selecionada. */
    private int taughtSelected(Screen s) {
        if (taught.isEmpty()) return -1;
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if ((n.selected || n.checked) && isTaughtTarget(n.label())) return i;
        }
        return -1;
    }

    /** "Impressão digital" do conteúdo fora do menu (para saber se a tela mudou). */
    private static int contentSig(Screen s, List<Integer> bar) {
        int h = 17;
        int k = 0;
        for (int i = 0; i < s.nodes.size() && k < 60; i++) {
            if (bar.contains(i)) continue;
            Node n = s.nodes.get(i);
            if (!n.visible) continue;
            String lab = n.label();
            if (lab.isEmpty()) continue;
            h = h * 31 + lab.hashCode();
            k++;
        }
        return h;
    }

    /** O botão está dentro de uma caixinha (aviso) e não no meio da lista de filmes? */
    private static boolean isDialogButton(Screen s, int i) {
        Node n = s.nodes.get(i);
        String lab = norm(n.label());
        return lab.equals("fechar") || lab.equals("x") || lab.equals("×") || lab.equals("✕") || lab.equals("pular")
                || lab.equals("close") || lab.equals("skip") || lab.startsWith("pular");
    }

    /** É o último toque do caminho ensinado (a aba de canais com nome próprio)? */
    boolean isTaughtTarget(String label) {
        if (taught.isEmpty() || label == null) return false;
        Step last = taught.get(taught.size() - 1);
        String n = norm(label);
        return !n.isEmpty() && (n.equals(norm(last.text)) || n.equals(norm(last.desc)));
    }

    /** Próximo passo ensinado visível na tela. */
    private int taughtNode(Screen s) {
        if (taught.isEmpty()) return -1;
        // procura do passo atual em diante (a pessoa pode já ter feito parte)
        for (int k = taught.size() - 1; k >= 0; k--) {
            Step st = taught.get(k);
            int i = match(s, st);
            if (i >= 0) {
                stepIndex = Math.min(k + 1, taught.size());
                return i;
            }
        }
        return -1;
    }

    static int match(Screen s, Step st) {
        String t = norm(st.text.isEmpty() ? st.desc : st.text), d = norm(st.desc.isEmpty() ? st.text : st.desc);
        boolean named = !t.isEmpty() || !d.isEmpty();
        int byText = -1, byPlace = -1;
        double textDist = 9, placeDist = 0.05;
        for (int i = 0; i < s.nodes.size(); i++) {
            Node n = s.nodes.get(i);
            if (!n.visible) continue;
            double dist = s.width <= 0 || s.height <= 0 ? 1
                    : Math.hypot(n.cx() / (double) s.width - st.rx, n.cy() / (double) s.height - st.ry);
            if (named) {
                String nt = norm(n.text), nd = norm(n.desc);
                if ((!t.isEmpty() && (t.equals(nt) || t.equals(nd))) || (!d.isEmpty() && (d.equals(nd) || d.equals(nt)))) {
                    // nome repetido na tela: vale o mais perto de onde a pessoa clicou
                    double k = !st.id.isEmpty() && st.id.equals(n.id) ? dist - 0.02 : dist;
                    if (byText < 0 || k < textDist) { textDist = k; byText = i; }
                }
            }
            // só imagem (ou o nome mudou de um dia para o outro): vale o lugar, com o mesmo id
            if (st.rx > 0 && (n.clickable || n.focusable) && dist < placeDist
                    && (st.id.isEmpty() ? !named : st.id.equals(n.id))) { placeDist = dist; byPlace = i; }
        }
        return byText >= 0 ? byText : byPlace;
    }
}
