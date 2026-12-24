package com.gtq.autosolver;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

public class Config {
    private static final String PREFS = "solver_config";
    public static final String DEFAULT_URL = "https://api.openai.com/v1/chat/completions";
    public static final String DEFAULT_MODEL = "gpt-4o-mini";

    public List<ApiProfile> profiles = new ArrayList<ApiProfile>();
    public int activeProfileIndex = 0;
    public int mode = 0; // 0 auto, 1 root, 2 no-root
    public boolean autoClick = true;
    public boolean visionFallback = true;
    public boolean showExplanation = true;
    public boolean hideShortcutPopup = true;
    public boolean shortcutsEnabled = true;
    public int singleKey = KeyEvent.KEYCODE_VOLUME_UP;
    public int continuousKey = KeyEvent.KEYCODE_VOLUME_DOWN;

    public static String newProfileId() {
        return "api_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 10000);
    }

    public static Config load(Context c) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Config cfg = new Config();
        cfg.mode = sp.getInt("mode", 0);
        cfg.autoClick = sp.getBoolean("auto_click", true);
        cfg.visionFallback = sp.getBoolean("vision_fallback", true);
        cfg.showExplanation = sp.getBoolean("show_explanation", true);
        cfg.hideShortcutPopup = sp.getBoolean("hide_shortcut_popup", true);
        cfg.shortcutsEnabled = sp.getBoolean("shortcuts_enabled", true);
        cfg.singleKey = sp.getInt("single_key", KeyEvent.KEYCODE_VOLUME_UP);
        cfg.continuousKey = sp.getInt("continuous_key", KeyEvent.KEYCODE_VOLUME_DOWN);

        String json = sp.getString("api_profiles", "");
        if (json != null && json.length() > 0) {
            try {
                JSONArray arr = new JSONArray(json);
                for (int i = 0; i < arr.length(); i++) {
                    if (arr.optJSONObject(i) != null) {
                        cfg.profiles.add(ApiProfile.fromJson(arr.optJSONObject(i)));
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (cfg.profiles.isEmpty()) {
            String oldUrl = sp.getString("api_url", "");
            String oldKey = sp.getString("api_key", "");
            String oldModel = sp.getString("model", "");
            if (oldUrl.length() > 0 || oldKey.length() > 0 || oldModel.length() > 0) {
                cfg.profiles.add(new ApiProfile(newProfileId(), "默认接口",
                        oldUrl.length() > 0 ? oldUrl : DEFAULT_URL,
                        oldKey,
                        oldModel.length() > 0 ? oldModel : DEFAULT_MODEL,
                        true));
            } else {
                cfg.profiles.add(new ApiProfile(newProfileId(), "OpenAI",
                        DEFAULT_URL, "", DEFAULT_MODEL, true));
            }
        }

        cfg.activeProfileIndex = sp.getInt("active_profile", 0);
        cfg.ensureValidActive();
        return cfg;
    }

    public void save(Context c) {
        ensureValidActive();
        JSONArray arr = new JSONArray();
        for (ApiProfile p : profiles) {
            try { arr.put(p.toJson()); } catch (Exception ignored) {}
        }
        SharedPreferences.Editor e = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        e.putString("api_profiles", arr.toString());
        e.putInt("active_profile", activeProfileIndex);
        ApiProfile active = getActiveProfile();
        if (active != null) {
            e.putString("api_url", active.apiUrl == null ? "" : active.apiUrl.trim());
            e.putString("api_key", active.apiKey == null ? "" : active.apiKey.trim());
            e.putString("model", active.model == null ? "" : active.model.trim());
        }
        e.putInt("mode", mode);
        e.putBoolean("auto_click", autoClick);
        e.putBoolean("vision_fallback", visionFallback);
        e.putBoolean("show_explanation", showExplanation);
        e.putBoolean("hide_shortcut_popup", hideShortcutPopup);
        e.putBoolean("shortcuts_enabled", shortcutsEnabled);
        e.putInt("single_key", singleKey);
        e.putInt("continuous_key", continuousKey);
        e.apply();
    }

    public static void refreshRuntimeFlags(Context c, Config cfg) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        cfg.autoClick = sp.getBoolean("auto_click", cfg.autoClick);
        cfg.visionFallback = sp.getBoolean("vision_fallback", cfg.visionFallback);
        cfg.showExplanation = sp.getBoolean("show_explanation", cfg.showExplanation);
        cfg.hideShortcutPopup = sp.getBoolean("hide_shortcut_popup", cfg.hideShortcutPopup);
    }

    public ApiProfile getActiveProfile() {
        if (profiles.isEmpty()) return null;
        if (activeProfileIndex < 0 || activeProfileIndex >= profiles.size()) activeProfileIndex = 0;
        return profiles.get(activeProfileIndex);
    }

    public List<ApiProfile> enabledProfiles() {
        List<ApiProfile> out = new ArrayList<ApiProfile>();
        for (ApiProfile p : profiles) {
            if (p.enabled) out.add(p);
        }
        return out;
    }

    public int indexOfId(String id) {
        if (id == null) return -1;
        for (int i = 0; i < profiles.size(); i++) {
            if (id.equals(profiles.get(i).id)) return i;
        }
        return -1;
    }

    public void ensureValidActive() {
        if (profiles.isEmpty()) {
            activeProfileIndex = 0;
            return;
        }
        if (activeProfileIndex < 0 || activeProfileIndex >= profiles.size()) activeProfileIndex = 0;
        if (!profiles.get(activeProfileIndex).enabled) {
            for (int i = 0; i < profiles.size(); i++) {
                if (profiles.get(i).enabled) {
                    activeProfileIndex = i;
                    return;
                }
            }
        }
    }
}
