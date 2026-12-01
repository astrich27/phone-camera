package com.phonecam;

import android.content.Context;
import android.content.SharedPreferences;

/** Сохранённые настройки: качество, порт, камера, зум. */
public final class Prefs {

    private static final String FILE = "phonecam_settings";

    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public int width() {
        return sp.getInt("width", 1920);
    }

    public int height() {
        return sp.getInt("height", 1080);
    }

    public void setSize(int w, int h) {
        sp.edit().putInt("width", w).putInt("height", h).apply();
    }

    public int fps() {
        return sp.getInt("fps", 30);
    }

    public void setFps(int v) {
        sp.edit().putInt("fps", v).apply();
    }

    public int mbps() {
        return sp.getInt("mbps", 8);
    }

    public void setMbps(int v) {
        sp.edit().putInt("mbps", v).apply();
    }

    public int port() {
        return sp.getInt("port", 5000);
    }

    public void setPort(int v) {
        sp.edit().putInt("port", v).apply();
    }

    public boolean front() {
        return sp.getBoolean("front", false);
    }

    public void setFront(boolean v) {
        sp.edit().putBoolean("front", v).apply();
    }

    public int version() {
        return sp.getInt("version", 0);
    }

    public void setVersion(int v) {
        sp.edit().putInt("version", v).apply();
    }
}
