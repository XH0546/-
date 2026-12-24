package com.gtq.autosolver;

import org.json.JSONObject;

public class ApiProfile {
    public String id = "";
    public String name = "";
    public String apiUrl = "";
    public String apiKey = "";
    public String model = "";
    public boolean enabled = true;

    public ApiProfile() {}

    public ApiProfile(String id, String name, String apiUrl, String apiKey, String model, boolean enabled) {
        this.id = id;
        this.name = name;
        this.apiUrl = apiUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.enabled = enabled;
    }

    public String displayName() {
        if (name != null && name.trim().length() > 0) return name.trim();
        if (model != null && model.trim().length() > 0) return model.trim();
        return "未命名接口";
    }

    public String endpoint() {
        String u = apiUrl == null ? "" : apiUrl.trim();
        if (u.length() == 0) return "";
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        if (u.contains("/chat/completions")) return u;
        return u + "/chat/completions";
    }

    public JSONObject toJson() throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", id == null ? "" : id);
        o.put("name", name == null ? "" : name);
        o.put("api_url", apiUrl == null ? "" : apiUrl);
        o.put("api_key", apiKey == null ? "" : apiKey);
        o.put("model", model == null ? "" : model);
        o.put("enabled", enabled);
        return o;
    }

    public static ApiProfile fromJson(JSONObject o) {
        ApiProfile p = new ApiProfile();
        p.id = o.optString("id", "");
        p.name = o.optString("name", "");
        p.apiUrl = o.optString("api_url", "");
        p.apiKey = o.optString("api_key", "");
        p.model = o.optString("model", "");
        p.enabled = o.optBoolean("enabled", true);
        if (p.id.length() == 0) p.id = Config.newProfileId();
        return p;
    }
}
