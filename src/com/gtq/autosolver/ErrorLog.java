package com.gtq.autosolver;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ErrorLog {
    private static final String TAG = "AutoSolver";
    private static final String PREFS = "solver_error_logs";
    private static final String KEY = "logs";
    private static final int MAX_ENTRIES = 200;

    public static class Entry {
        public String time = "";
        public String where = "";
        public String message = "";
        public String detail = "";

        public JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("time", time);
            o.put("where", where);
            o.put("message", message);
            o.put("detail", detail);
            return o;
        }

        public static Entry fromJson(JSONObject o) {
            Entry e = new Entry();
            e.time = o.optString("time", "");
            e.where = o.optString("where", "");
            e.message = o.optString("message", "");
            e.detail = o.optString("detail", "");
            return e;
        }
    }

    private static String now() {
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
    }

    private static String stackTrace(Throwable t) {
        if (t == null) return "";
        try {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            String s = sw.toString();
            return s.length() > 1800 ? s.substring(0, 1800) + "\n…" : s;
        } catch (Exception e) {
            return String.valueOf(t);
        }
    }

    public static void add(Context c, String where, String message) {
        add(c, where, message, "");
    }

    public static void add(Context c, String where, Throwable t) {
        if (t == null) {
            add(c, where, "未知错误", "");
            return;
        }
        String msg = t.getMessage();
        if (msg == null || msg.length() == 0) msg = t.getClass().getSimpleName();
        add(c, where, msg, stackTrace(t));
    }

    public static synchronized void add(Context c, String where, String message, String detail) {
        String w = where == null ? "" : where;
        String m = message == null ? "" : message;
        String d = detail == null ? "" : detail;
        try {
            if (c != null) {
                JSONArray arr = loadArray(c);
                Entry e = new Entry();
                e.time = now();
                e.where = w;
                e.message = m;
                e.detail = d;
                arr.put(e.toJson());
                while (arr.length() > MAX_ENTRIES) arr.remove(0);
                c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString(KEY, arr.toString()).apply();
            }
        } catch (Exception ignored) {
        }
        if (d.length() > 0) {
            Log.e(TAG, w + ": " + m + "\n" + d);
        } else {
            Log.e(TAG, w + ": " + m);
        }
    }

    private static JSONArray loadArray(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String json = sp.getString(KEY, "");
        if (json != null && json.length() > 0) {
            try {
                return new JSONArray(json);
            } catch (Exception ignored) {
            }
        }
        return new JSONArray();
    }

    public static synchronized List<Entry> load(Context c) {
        List<Entry> out = new ArrayList<Entry>();
        JSONArray arr = loadArray(c);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) out.add(Entry.fromJson(o));
        }
        return out;
    }

    public static synchronized void clear(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }

    public static synchronized int count(Context c) {
        return loadArray(c).length();
    }

    public static String format(Entry e) {
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(e.time).append("] ").append(e.where).append('\n');
        sb.append(e.message).append('\n');
        if (e.detail != null && e.detail.length() > 0) {
            String d = e.detail;
            if (d.length() > 900) d = d.substring(0, 900) + "\n…";
            sb.append(d).append('\n');
        }
        sb.append('\n');
        return sb.toString();
    }
}
