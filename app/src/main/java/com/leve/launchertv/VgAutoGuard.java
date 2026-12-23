package com.leve.launchertv;

/**
 * Trava do "abre e fecha": se o YouCine aberto pela tela VG volta para ela em menos de 1 min e meio
 * três vezes seguidas, a tela espera 2 minutos antes de abrir de novo (o botão continua funcionando).
 */
final class VgAutoGuard {

    static final long QUICK = 90000, PAUSE = 2 * 60000L;

    private long lastLaunch = -1, pauseUntil;
    private int quick;

    void launched(long now) {
        lastLaunch = now;
    }

    /** A tela VG apareceu de novo. */
    void returned(long now) {
        if (lastLaunch < 0) return;
        if (now - lastLaunch < QUICK) {
            quick++;
            if (quick >= 3) {
                pauseUntil = now + PAUSE;
                quick = 0;
            }
        } else {
            quick = 0;
        }
        lastLaunch = -1;
    }

    boolean autoAllowed(long now) {
        return now >= pauseUntil;
    }

    /** A pessoa apertou o botão: confia nela. */
    void manual() {
        pauseUntil = 0;
        quick = 0;
    }
}
