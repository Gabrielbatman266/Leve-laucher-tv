package com.leve.launchertv;

/** Decide quando a cortina "Abrindo os canais…" cobre o YouCine. Nunca fica presa: no máximo 75 s seguidos. */
final class VgCurtainPolicy {

    static final long MAX = 75000;
    private static final String[] WAITING = {"carregando", "conferindo", "abrindo o", "abrindo os", "procurando", "início do YouCine",
            "Livestream carregando", "YouCine carregando", "tento de novo", "não achei descendo"};

    private long since = -1;
    private boolean blocked;   // já passou do tempo: só volta depois de chegar nos canais
    private boolean up;

    boolean update(VgBrain.Action a, boolean inYouCine, long now) {
        if (a.why.startsWith("calma")) return up = up && now - since < MAX;
        boolean moving = a.type == VgBrain.CLICK || a.type == VgBrain.SCROLL || a.type == VgBrain.SCROLL_BACK;
        if (a.type == VgBrain.NONE) for (String w : WAITING) if (a.why.startsWith(w)) { moving = true; break; }
        if (!inYouCine || !moving) {
            if (a.why.startsWith("assistindo") || a.why.startsWith("nos canais") || a.why.startsWith("na aba")) blocked = false;
            since = -1;
            return up = false;
        }
        if (blocked) return up = false;
        if (since < 0) since = now;
        if (now - since >= MAX) { blocked = true; since = -1; return up = false; }
        return up = true;
    }
}
