package com.gtq.autosolver;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class AnswerStore {
    private static final String PREFS = "solver_records";
    private static final String KEY = "records";
    private static final int MAX_RECORDS = 200;

    public static class Record {
        public String time = "";
        public String question = "";
        public String options = "";
        public String answer = "";
        public String answerText = "";
        public String explanation = "";
        public String model = "";
        public String profile = "";

        public JSONObject toJson() throws Exception {
            JSONObject o = new JSONObject();
            o.put("time", time);
            o.put("question", question);
            o.put("options", options);
            o.put("answer", answer);
            o.put("answer_text", answerText);
            o.put("explanation", explanation);
            o.put("model", model);
            o.put("profile", profile);
            return o;
        }

        public static Record fromJson(JSONObject o) {
            Record r = new Record();
            r.time = o.optString("time", "");
            r.question = o.optString("question", "");
            r.options = o.optString("options", "");
            r.answer = o.optString("answer", "");
            r.answerText = o.optString("answer_text", "");
            r.explanation = o.optString("explanation", "");
            r.model = o.optString("model", "");
            r.profile = o.optString("profile", "");
            return r;
        }
    }

    public static String now() {
        return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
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

    public static synchronized void add(Context c, Record r) {
        JSONArray arr = loadArray(c);
        try {
            arr.put(r.toJson());
            while (arr.length() > MAX_RECORDS) arr.remove(0);
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static synchronized List<Record> load(Context c) {
        List<Record> out = new ArrayList<Record>();
        JSONArray arr = loadArray(c);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) out.add(Record.fromJson(o));
        }
        return out;
    }

    public static synchronized void clear(Context c) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply();
    }

    public static synchronized int count(Context c) {
        return loadArray(c).length();
    }
}
