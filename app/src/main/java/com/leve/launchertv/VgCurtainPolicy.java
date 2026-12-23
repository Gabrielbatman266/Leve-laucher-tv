package com.leve.launchertv;

/**
 * Quando mostrar a faixa do ajudante. O tempo é SOMADO: no máximo 60 s até chegar nos canais,
 * mesmo que a tela mude ou a busca recomece no meio.
 */
final class VgCurtainPolicy {

    static final long MAX = 60000;
    private static final String[] WAITING = {"carregando", "conferindo", "abrindo o", "abrindo os", "procurando", "início do YouCine",
            "Livestream carregando", "YouCine carregando", "não achei", "cliquei"};

    private long used, last = -1;
    private boolean up;

    boolean update(VgBrain.Action a, boolean inYouCine, long now) {
        if (up && last >= 0) used += Math.min(5000, now - last);
        last = now;
        if (a.why.startsWith("assistindo") || a.why.startsWith("nos canais") || a.why.startsWith("na aba")) {
            used = 0;
            return up = false;
        }
        if (used >= MAX || !inYouCine) return up = false;
        if (a.why.startsWith("calma")) return up;
        boolean moving = a.type == VgBrain.CLICK || a.type == VgBrain.SCROLL || a.type == VgBrain.SCROLL_BACK;
        if (a.type == VgBrain.NONE) for (String w : WAITING) if (a.why.startsWith(w)) { moving = true; break; }
        return up = moving;
    }
}
