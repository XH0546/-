package com.gtq.autosolver;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.SSLException;

public class ApiClient {
    public static final String CAT_OK = "OK";
    public static final String CAT_KEY = "API_KEY_ERROR";
    public static final String CAT_URL = "URL_ERROR";
    public static final String CAT_MODEL = "MODEL_ERROR";
    public static final String CAT_RATE = "RATE_LIMIT";
    public static final String CAT_SERVER = "SERVER_ERROR";
    public static final String CAT_REQUEST = "REQUEST_ERROR";

    private static final String SYSTEM_PROMPT =
            "你是一个答题助手。阅读用户给出的题目、选项或截图，选出正确答案。"
            + "只输出一个 JSON 对象，不要输出 Markdown 代码块，不要输出额外解释。"
            + "格式：{\"answer\":\"A\",\"explanation\":\"不超过60字的简要理由\"}。"
            + "单选题 answer 为一个字母；多选题 answer 为连续字母如 \"AC\"；"
            + "判断题 answer 为 \"对\" 或 \"错\"；没有选项时 answer 直接给出简短答案；"
            + "填空题有多个空时，请按顺序用 | 分隔每个空的答案，例如 \"北京|上海\"。"
            + "如果无法完全确定，也给出最可能的答案。";
    private static final String SYSTEM_PROMPT_NO_EXPLANATION =
            "你是一个答题助手。阅读用户给出的题目、选项或截图，选出正确答案。"
            + "只输出一个 JSON 对象，不要输出 Markdown 代码块，不要输出额外解释。"
            + "格式：{\"answer\":\"A\"}。"
            + "单选题 answer 为一个字母；多选题 answer 为连续字母如 \"AC\"；"
            + "判断题 answer 为 \"对\" 或 \"错\"；没有选项时 answer 直接给出简短答案；"
            + "填空题有多个空时，请按顺序用 | 分隔每个空的答案，例如 \"北京|上海\"。"
            + "不要输出 explanation 字段。";

    public static class ApiException extends Exception {
        public final String category;
        public final int httpCode;

        public ApiException(String category, String message, int httpCode) {
            super(message);
            this.category = category;
            this.httpCode = httpCode;
        }
    }

    public static class CheckResult {
        public boolean ok = false;
        public String category = CAT_URL;
        public String message = "未检测";
        public int httpCode = 0;
    }

    public static class Answer {
        public String answer = "";
        public String explanation = "";
        public String raw = "";
        public String profileId = "";
        public String profileName = "";
        public String model = "";
    }

    public interface FailoverListener {
        void onProfileFailed(ApiProfile profile, ApiException error);
        void onSwitching(ApiProfile profile);
    }

    private static class HttpResult {
        int code;
        String body;
        HttpResult(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static void validateProfile(ApiProfile p) throws ApiException {
        if (p == null) throw new ApiException(CAT_URL, "接口地址错误：未配置接口", 0);
        if (p.apiKey == null || p.apiKey.trim().length() == 0) {
            throw new ApiException(CAT_KEY, "API Key 错误：未填写 API Key", 0);
        }
        if (p.apiUrl == null || p.apiUrl.trim().length() == 0) {
            throw new ApiException(CAT_URL, "接口地址错误：未填写接口地址", 0);
        }
        if (p.model == null || p.model.trim().length() == 0) {
            throw new ApiException(CAT_MODEL, "模型名称错误：未填写模型名称", 0);
        }
    }

    private static HttpResult postJson(ApiProfile p, JSONObject body, int connectTimeout, int readTimeout)
            throws ApiException {
        validateProfile(p);
        String endpoint = p.endpoint();
        if (endpoint.length() == 0) throw new ApiException(CAT_URL, "接口地址错误：未填写接口地址", 0);
        byte[] payload = body.toString().getBytes(Charset.forName("UTF-8"));
        HttpURLConnection conn = null;
        try {
            URL url = new URL(endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(connectTimeout);
            conn.setReadTimeout(readTimeout);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "AutoSolver/1.1");
            conn.setRequestProperty("Authorization", "Bearer " + p.apiKey.trim());
            conn.setFixedLengthStreamingMode(payload.length);
            OutputStream os = conn.getOutputStream();
            os.write(payload);
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String text = readAll(is);
            if (code < 200 || code >= 300) throw classifyHttpError(code, text);
            return new HttpResult(code, text);
        } catch (ApiException e) {
            throw e;
        } catch (MalformedURLException e) {
            throw new ApiException(CAT_URL, "接口地址错误：URL 格式无效", 0);
        } catch (UnknownHostException e) {
            throw new ApiException(CAT_URL, "接口地址错误：域名无法解析", 0);
        } catch (ConnectException e) {
            throw new ApiException(CAT_URL, "接口地址错误：无法连接接口", 0);
        } catch (SocketTimeoutException e) {
            throw new ApiException(CAT_URL, "接口地址错误：连接或读取超时", 0);
        } catch (SSLException e) {
            throw new ApiException(CAT_URL, "接口地址错误：TLS/证书错误", 0);
        } catch (IOException e) {
            throw new ApiException(CAT_URL, "接口地址错误或网络不可用：" + shortMsg(e), 0);
        } catch (Exception e) {
            throw new ApiException(CAT_URL, "接口请求失败：" + shortMsg(e), 0);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static ApiException classifyHttpError(int code, String body) {
        String low = body == null ? "" : body.toLowerCase(Locale.ROOT);
        String msg = extractErrorMessage(body);
        if (code == 401 || code == 403) {
            return new ApiException(CAT_KEY, "API Key 错误（HTTP " + code + "）：" + msg, code);
        }
        if (code == 404) {
            return new ApiException(CAT_URL, "接口地址错误（HTTP 404）：路径不存在或地址不完整", code);
        }
        if (code == 400 || code == 422) {
            if (low.contains("api key") || low.contains("unauthorized") || low.contains("authentication")) {
                return new ApiException(CAT_KEY, "API Key 错误（HTTP " + code + "）：" + msg, code);
            }
            if (low.contains("model") && (low.contains("not found") || low.contains("does not exist")
                    || low.contains("not exist") || low.contains("invalid") || low.contains("unknown")
                    || low.contains("not support") || low.contains("no such"))) {
                return new ApiException(CAT_MODEL, "模型名称错误（HTTP " + code + "）：" + msg, code);
            }
            return new ApiException(CAT_MODEL, "模型名称错误或请求参数不被接受（HTTP " + code + "）：" + msg, code);
        }
        if (code == 429) {
            return new ApiException(CAT_RATE, "接口限流或额度不足（HTTP 429）：" + msg, code);
        }
        if (code >= 500) {
            return new ApiException(CAT_SERVER, "接口服务异常（HTTP " + code + "）：" + msg, code);
        }
        return new ApiException(CAT_URL, "接口不可用（HTTP " + code + "）：" + msg, code);
    }

    private static ApiException classifyErrorPayload(String errMsg) {
        String low = errMsg == null ? "" : errMsg.toLowerCase(Locale.ROOT);
        if (low.contains("api key") || low.contains("unauthorized") || low.contains("authentication")
                || low.contains("invalid token")) {
            return new ApiException(CAT_KEY, "API Key 错误：" + snippet(errMsg, 180), 200);
        }
        if (low.contains("model") && (low.contains("not found") || low.contains("does not exist")
                || low.contains("not exist") || low.contains("invalid") || low.contains("unknown")
                || low.contains("not support") || low.contains("no such"))) {
            return new ApiException(CAT_MODEL, "模型名称错误：" + snippet(errMsg, 180), 200);
        }
        if (low.contains("not found") || low.contains("no such")) {
            return new ApiException(CAT_URL, "接口地址错误：" + snippet(errMsg, 180), 200);
        }
        return new ApiException(CAT_URL, "接口返回错误：" + snippet(errMsg, 180), 200);
    }

    private static String extractErrorMessage(String body) {
        if (body == null) return "";
        try {
            JSONObject o = new JSONObject(body);
            Object err = o.opt("error");
            if (err instanceof JSONObject) {
                String m = ((JSONObject) err).optString("message", "");
                if (m.length() == 0) m = ((JSONObject) err).optString("msg", "");
                if (m.length() > 0) return snippet(m, 180);
            } else if (err != null) {
                return snippet(String.valueOf(err), 180);
            }
            String m = o.optString("message", o.optString("msg", ""));
            if (m.length() > 0) return snippet(m, 180);
        } catch (Exception ignored) {
        }
        return snippet(body, 180);
    }

    public static Answer ask(Config cfg, String question, List<UiDump.Option> options, byte[] jpeg)
            throws ApiException {
        ApiProfile p = cfg == null ? null : cfg.getActiveProfile();
        if (p == null) throw new ApiException(CAT_URL, "接口地址错误：未配置接口", 0);
        return ask(p, question, options, jpeg, cfg == null || cfg.showExplanation);
    }

    public static Answer ask(ApiProfile p, String question, List<UiDump.Option> options, byte[] jpeg)
            throws ApiException {
        return ask(p, question, options, jpeg, true);
    }

    public static Answer ask(ApiProfile p, String question, List<UiDump.Option> options,
                             byte[] jpeg, boolean wantExplanation) throws ApiException {
        validateProfile(p);
        StringBuilder userText = new StringBuilder();
        if (question != null && question.trim().length() > 0) {
            userText.append("题目：\n").append(question.trim()).append("\n\n");
        }
        if (options != null && options.size() > 0) {
            userText.append("选项：\n");
            for (UiDump.Option o : options) {
                userText.append(o.letter).append(". ").append(o.text).append('\n');
            }
            userText.append('\n');
        }
        if (jpeg != null && jpeg.length > 0) {
            userText.append("截图是最终依据，请识别截图中的题目和选项后作答。\n");
        }
        if (userText.length() == 0 && (jpeg == null || jpeg.length == 0)) {
            throw new ApiException(CAT_REQUEST, "未识别到题目文本或截图", 0);
        }
        userText.append(wantExplanation
                ? "请只返回 JSON：{\"answer\":\"...\",\"explanation\":\"...\"}"
                : "请只返回 JSON：{\"answer\":\"...\"}");

        JSONObject body = new JSONObject();
        try {
            body.put("model", p.model.trim());
            body.put("temperature", 0.1);
            body.put("max_tokens", 400);
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system")
                    .put("content", wantExplanation ? SYSTEM_PROMPT : SYSTEM_PROMPT_NO_EXPLANATION));
            JSONObject user = new JSONObject();
            user.put("role", "user");
            if (jpeg != null && jpeg.length > 0) {
                JSONArray content = new JSONArray();
                content.put(new JSONObject().put("type", "text").put("text", userText.toString()));
                JSONObject imageUrl = new JSONObject();
                String b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP);
                imageUrl.put("url", "data:image/jpeg;base64," + b64);
                content.put(new JSONObject().put("type", "image_url").put("image_url", imageUrl));
                user.put("content", content);
            } else {
                user.put("content", userText.toString());
            }
            messages.put(user);
            body.put("messages", messages);
        } catch (Exception e) {
            throw new ApiException(CAT_REQUEST, "构造请求失败：" + shortMsg(e), 0);
        }

        HttpResult hr = postJson(p, body, 15000, 90000);
        return parseResponse(hr.body);
    }

    public static Answer askWithFailover(Config cfg, String question, List<UiDump.Option> options,
                                         byte[] jpeg, FailoverListener listener) throws Exception {
        List<ApiProfile> enabled = cfg.enabledProfiles();
        if (enabled.isEmpty()) throw new Exception("未启用任何 API 接口");
        int start = 0;
        ApiProfile active = cfg.getActiveProfile();
        if (active != null) {
            for (int i = 0; i < enabled.size(); i++) {
                if (enabled.get(i).id.equals(active.id)) {
                    start = i;
                    break;
                }
            }
        }
        StringBuilder errors = new StringBuilder();
        for (int n = 0; n < enabled.size(); n++) {
            ApiProfile p = enabled.get((start + n) % enabled.size());
            if (n > 0 && listener != null) listener.onSwitching(p);
            try {
                Answer a = ask(p, question, options, jpeg, cfg.showExplanation);
                a.profileId = p.id;
                a.profileName = p.displayName();
                a.model = p.model;
                return a;
            } catch (ApiException e) {
                if (listener != null) listener.onProfileFailed(p, e);
                errors.append(p.displayName()).append("(").append(p.model).append("): ")
                        .append(e.getMessage()).append("；");
            } catch (Exception e) {
                ApiException wrapped = new ApiException(CAT_URL, "接口调用失败：" + shortMsg(e), 0);
                if (listener != null) listener.onProfileFailed(p, wrapped);
                errors.append(p.displayName()).append(": ").append(shortMsg(e)).append("；");
            }
        }
        throw new Exception("全部 API 接口不可用：" + errors);
    }

    public static CheckResult checkProfile(ApiProfile p) {
        CheckResult r = new CheckResult();
        try {
            validateProfile(p);
            JSONObject body = new JSONObject();
            body.put("model", p.model.trim());
            body.put("temperature", 0);
            body.put("max_tokens", 5);
            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "user").put("content", "只回复 OK"));
            body.put("messages", messages);
            HttpResult hr = postJson(p, body, 10000, 30000);
            validateCheckResponse(hr.body);
            r.ok = true;
            r.category = CAT_OK;
            r.message = "可用";
            r.httpCode = hr.code;
        } catch (ApiException e) {
            r.ok = false;
            r.category = e.category;
            r.message = e.getMessage();
            r.httpCode = e.httpCode;
        } catch (Exception e) {
            r.ok = false;
            r.category = CAT_URL;
            r.message = "接口检测失败：" + shortMsg(e);
        }
        return r;
    }

    private static void validateCheckResponse(String responseText) throws ApiException {
        JSONObject root;
        try {
            root = new JSONObject(responseText);
        } catch (Exception e) {
            throw new ApiException(CAT_URL, "接口地址错误：返回内容不是 JSON", 200);
        }
        if (root.has("error")) {
            Object err = root.opt("error");
            String msg = err instanceof JSONObject
                    ? ((JSONObject) err).optString("message", String.valueOf(err))
                    : String.valueOf(err);
            throw classifyErrorPayload(msg);
        }
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new ApiException(CAT_URL, "接口地址错误：响应缺少 choices", 200);
        }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), Charset.forName("UTF-8"));
    }

    private static String snippet(String s, int n) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').replace('\r', ' ');
        return t.length() <= n ? t : t.substring(0, n) + "…";
    }

    private static String shortMsg(Throwable t) {
        if (t == null) return "未知错误";
        String m = t.getMessage();
        if (m == null) m = t.getClass().getSimpleName();
        return m.length() > 160 ? m.substring(0, 160) : m;
    }

    private static Answer parseResponse(String responseText) throws ApiException {
        JSONObject root;
        try {
            root = new JSONObject(responseText);
        } catch (Exception e) {
            throw new ApiException(CAT_URL, "接口地址错误：返回内容不是 JSON", 200);
        }
        if (root.has("error")) {
            Object err = root.opt("error");
            String msg = err instanceof JSONObject
                    ? ((JSONObject) err).optString("message", String.valueOf(err))
                    : String.valueOf(err);
            throw classifyErrorPayload(msg);
        }
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new ApiException(CAT_URL, "接口地址错误：响应缺少 choices", 200);
        }
        JSONObject choice = choices.optJSONObject(0);
        if (choice == null) throw new ApiException(CAT_URL, "接口地址错误：响应格式异常", 200);
        JSONObject msg = choice.optJSONObject("message");
        String content = "";
        if (msg != null) {
            Object c = msg.opt("content");
            if (c instanceof JSONArray) {
                JSONArray arr = (JSONArray) c;
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < arr.length(); i++) {
                    Object item = arr.opt(i);
                    if (item instanceof JSONObject) {
                        sb.append(((JSONObject) item).optString("text", ""));
                    } else {
                        sb.append(String.valueOf(item));
                    }
                }
                content = sb.toString();
            } else if (c != null) {
                content = String.valueOf(c);
            }
        }
        if (content.length() == 0) content = choice.optString("text", "");
        if (content.length() == 0) {
            throw new ApiException(CAT_MODEL, "模型名称错误或模型未返回内容", 200);
        }

        Answer ans = new Answer();
        ans.raw = content;
        String json = extractJson(content);
        if (json != null) {
            try {
                JSONObject obj = new JSONObject(json);
                Object a = obj.opt("answer");
                if (a == null) a = obj.opt("答案");
                if (a instanceof JSONArray) {
                    JSONArray arr = (JSONArray) a;
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < arr.length(); i++) sb.append(arr.optString(i));
                    ans.answer = sb.toString();
                } else if (a != null) {
                    ans.answer = String.valueOf(a);
                }
                ans.explanation = obj.optString("explanation", obj.optString("解析", ""));
            } catch (Exception ignored) {
            }
        }
        if (ans.answer == null || ans.answer.trim().length() == 0) {
            ans.answer = parseLoose(content);
        }
        ans.answer = normalizeAnswer(ans.answer);
        if (ans.answer.length() == 0) {
            throw new ApiException(CAT_MODEL, "模型返回内容无法解析：" + snippet(content, 160), 200);
        }
        if (ans.explanation == null) ans.explanation = "";
        return ans;
    }

    private static String extractJson(String content) {
        if (content == null) return null;
        String s = content.trim();
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) return s.substring(start, end + 1);
        return null;
    }

    private static String parseLoose(String content) {
        String s = content;
        Pattern p = Pattern.compile("(?i)(?:正确答案|答案|answer)\\s*[：:=]\\s*([A-Ha-h]{1,8}|对|错|正确|错误)");
        Matcher m = p.matcher(s);
        if (m.find()) return m.group(1);
        String t = s.trim();
        if (t.matches("(?i)^[A-Ha-h]{1,8}$")) return t;
        if (t.equals("对") || t.equals("错") || t.equals("正确") || t.equals("错误")) return t;
        m = Pattern.compile("(?i)(?:选择|选)\\s*([A-Ha-h]{1,8})").matcher(s);
        if (m.find()) return m.group(1);
        return t.length() <= 120 ? t : t.substring(0, 120);
    }

    private static String normalizeAnswer(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.length() == 0) return "";
        String upper = s.toUpperCase(Locale.ROOT);
        if (upper.equals("TRUE") || upper.equals("T") || upper.equals("YES")) return "对";
        if (upper.equals("FALSE") || upper.equals("F") || upper.equals("NO")) return "错";
        if (s.equals("正确")) return "对";
        if (s.equals("错误")) return "错";
        if (s.matches("^[1-8]$")) return String.valueOf((char) ('A' + Integer.parseInt(s) - 1));
        if (s.matches("^选项[1-8]$")) return String.valueOf((char) ('A' + Integer.parseInt(s.substring(2)) - 1));

        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            if (c >= 'A' && c <= 'H') {
                if (letters.length() == 0 || letters.charAt(letters.length() - 1) != c) {
                    letters.append(c);
                }
            }
        }
        if (letters.length() > 0 && letters.length() <= 8 && s.length() <= 24) {
            return letters.toString();
        }
        if (s.equals("对") || s.equals("错")) return s;
        return s.length() <= 200 ? s : s.substring(0, 200);
    }
}
