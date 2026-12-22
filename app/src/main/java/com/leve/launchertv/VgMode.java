package com.leve.launchertv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Modo VG: a TV Box vira "só YouCine". A tela do Leve mostra um botão só, o YouCine abre sozinho
 * e o ajudante (VgBot, dentro do Leve Mouse) leva sempre para a aba de canais.
 */
final class VgMode {

    private static final String PREFS = "vg";
    private static final String KEY_ON = "on", KEY_PKG = "pkg", KEY_STEPS = "steps";
    private static long lastScan = -120000;

    private VgMode() {
    }

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isOn(Context c) {
        return p(c).getBoolean(KEY_ON, false);
    }

    static void setOn(Context c, boolean on) {
        p(c).edit().putBoolean(KEY_ON, on).commit();
        VgBot.reset();
        try {
            if (RemoteHub.mouse != null) RemoteHub.mouse.refreshRemoteMouse();
        } catch (Throwable ignored) {
        }
    }

    /** Pacote do YouCine instalado (procura pelo nome do app; guarda o que achou). */
    static String youCinePkg(Context c) {
        PackageManager pm = c.getPackageManager();
        String saved = p(c).getString(KEY_PKG, "");
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastScan < 60000) return saved;
        lastScan = now;
        String found = "", best = "";
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
            List<ResolveInfo> l;
            try {
                l = pm.queryIntentActivities(q, 0);
            } catch (Exception e) {
                continue;
            }
            for (ResolveInfo ri : l) {
                String pkg = ri.activityInfo.packageName;
                String label = String.valueOf(ri.loadLabel(pm)).toLowerCase(Locale.ROOT).replace(" ", "");
                String pl = pkg.toLowerCase(Locale.ROOT);
                if (!(label.contains("youcine") || pl.contains("youcine") || label.contains("melhoresmomentos"))) continue;
                // "YouCine Melhores Momentos" (onde ficam os canais) ganha do YouCine comum
                if (label.contains("melhoresmomentos") || pl.contains("melhores")) best = pkg;
                else if (found.isEmpty()) found = pkg;
            }
        }
        if (!best.isEmpty()) found = best;
        if (!found.equals(saved)) p(c).edit().putString(KEY_PKG, found).apply();
        return found;
    }

    private static Intent launchIntent(PackageManager pm, String pkg) {
        try {
            Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = pm.getLaunchIntentForPackage(pkg);
            return i;
        } catch (Exception e) {
            return null;
        }
    }

    /** Abre o YouCine. Devolve false se não está instalado. */
    static boolean launchYouCine(Context c) {
        String pkg = youCinePkg(c);
        if (pkg.isEmpty()) return false;
        Intent i = launchIntent(c.getPackageManager(), pkg);
        if (i == null) return false;
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            return true;
        } catch (Exception e) {
            LeveApp.log("VgMode.launch", e);
            return false;
        }
    }

    private static java.util.Set<String> homes;

    /** Outro launcher (o de fábrica): se ele aparecer, o ajudante abre o YouCine. */
    static boolean isOtherHome(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(c.getPackageName())) return false;
        if (homes == null) {
            java.util.Set<String> h = new java.util.HashSet<>();
            try {
                Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                for (ResolveInfo ri : c.getPackageManager().queryIntentActivities(q, 0)) h.add(ri.activityInfo.packageName);
            } catch (Exception ignored) {
            }
            h.remove(c.getPackageName());
            homes = h;
        }
        return homes.contains(pkg);
    }

    @SuppressWarnings("deprecation")
    static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
            return n != null && n.isConnected();
        } catch (Exception e) {
            return true; // na dúvida, tenta abrir
        }
    }

    // ---------------- caminho ensinado

    static List<VgBrain.Step> steps(Context c) {
        List<VgBrain.Step> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(p(c).getString(KEY_STEPS, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new VgBrain.Step(o.optString("t"), o.optString("i"), o.optString("d"),
                        (float) o.optDouble("x", 0), (float) o.optDouble("y", 0)));
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    static void saveSteps(Context c, List<VgBrain.Step> steps) {
        JSONArray a = new JSONArray();
        try {
            for (VgBrain.Step s : steps) {
                a.put(new JSONObject().put("t", s.text).put("i", s.id).put("d", s.desc).put("x", s.rx).put("y", s.ry));
            }
        } catch (Exception ignored) {
        }
        p(c).edit().putString(KEY_STEPS, a.toString()).apply();
        VgBot.reset();
    }
}
