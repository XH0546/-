package com.gtq.autosolver;

import android.content.res.Resources;
import android.graphics.Rect;
import android.util.DisplayMetrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class UiDump {
    private static final Pattern OPTION = Pattern.compile(
            "^[\\(（\\[]?([A-Ha-h])(?:[\\)）\\]]\\s*|[\\.、．:：\\)]\\s*|\\s+)(.+)$");
    private static final Pattern OPTION_ALONE = Pattern.compile("^[\\(（\\[]?([A-Ha-h])[\\)）\\]]?[\\.、．:：]?$");
    private static final Pattern NOISE = Pattern.compile(
            "^\\s*(\\d+\\s*[/／]\\s*\\d+|\\d+\\s*分|单选题|多选题|判断题|填空题|简答题|[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?|剩余时间.*|已答.*|未答.*)\\s*$");
    private static final Pattern BLANK = Pattern.compile(
            "_{2,}|＿{2,}|[（(]\\s*[)）]|[【\\[]\\s*[】\\]]");

    public final List<UiNode> nodes = new ArrayList<UiNode>();
    public String packageName = "";
    public long timestamp = System.currentTimeMillis();

    public static class Option {
        public String letter;
        public String text;
        public UiNode node;
        public int lineIndex;
    }

    public static class QuestionInfo {
        public String question = "";
        public String rawText = "";
        public boolean hasOptions = false;
        public final List<Option> options = new ArrayList<Option>();
    }

    public List<UiNode> sortedNodes() {
        List<UiNode> list = new ArrayList<UiNode>();
        for (UiNode n : nodes) {
            if (isEditableNode(n)) continue;
            if (n.text != null && n.text.trim().length() > 0 && n.bounds.width() > 0 && n.bounds.height() > 0) {
                list.add(n);
            }
        }
        Collections.sort(list, new Comparator<UiNode>() {
            @Override
            public int compare(UiNode a, UiNode b) {
                if (a.bounds.top != b.bounds.top) return a.bounds.top - b.bounds.top;
                return a.bounds.left - b.bounds.left;
            }
        });
        return list;
    }

    private static boolean isEditableNode(UiNode n) {
        if (n == null) return false;
        if (n.editable) return true;
        String cls = n.cls == null ? "" : n.cls;
        return cls.contains("EditText") || cls.contains("AutoCompleteTextView")
                || cls.contains("TextInputEditText");
    }

    public List<UiNode> editableNodes() {
        List<UiNode> list = new ArrayList<UiNode>();
        for (UiNode n : nodes) {
            if (n == null || n.bounds.width() <= 0 || n.bounds.height() <= 0) continue;
            String cls = n.cls == null ? "" : n.cls;
            if (n.editable || cls.contains("EditText") || cls.contains("AutoCompleteTextView")
                    || cls.contains("TextInputEditText")) {
                list.add(n);
            }
        }
        Collections.sort(list, new Comparator<UiNode>() {
            @Override
            public int compare(UiNode a, UiNode b) {
                if (a.bounds.top != b.bounds.top) return a.bounds.top - b.bounds.top;
                return a.bounds.left - b.bounds.left;
            }
        });
        return list;
    }

    public static int countBlanks(String question) {
        if (question == null || question.length() == 0) return 0;
        Matcher m = BLANK.matcher(question);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    /** Merge texts on the same visual row into a single line. */
    public List<String> lines() {
        List<UiNode> sorted = sortedNodes();
        List<String> out = new ArrayList<String>();
        StringBuilder row = new StringBuilder();
        int rowTop = -100000;
        for (UiNode n : sorted) {
            String t = n.text.replace('\n', ' ').trim();
            if (t.length() == 0) continue;
            if (row.length() > 0 && Math.abs(n.bounds.top - rowTop) <= 16) {
                if (!row.toString().contains(t)) {
                    row.append(' ').append(t);
                }
            } else {
                if (row.length() > 0) out.add(row.toString().trim());
                row.setLength(0);
                row.append(t);
                rowTop = n.bounds.top;
            }
        }
        if (row.length() > 0) out.add(row.toString().trim());
        return out;
    }

    private static boolean isNoise(String line) {
        String s = line.trim();
        if (s.length() == 0) return true;
        if (NOISE.matcher(s).matches()) return true;
        String c = s.replace(" ", "");
        return c.equals("上一题") || c.equals("下一题") || c.equals("提交") || c.equals("交卷")
                || c.equals("返回") || c.toLowerCase(Locale.ROOT).equals("next");
    }

    public static boolean isForbiddenControl(String text) {
        if (text == null) return false;
        String s = text.replace(" ", "");
        String[] bad = {"提交", "交卷", "完成", "结束考试", "交作业", "保存并提交", "确认提交"};
        for (String b : bad) {
            if (s.contains(b)) return true;
        }
        return false;
    }

    public static boolean isNextControl(String text) {
        if (text == null) return false;
        if (isForbiddenControl(text)) return false;
        String s = text.replace(" ", "").toLowerCase(Locale.ROOT);
        if (s.contains("下一题") || s.contains("下一題")) return true;
        if (s.equals("next") || s.equals("nextquestion") || s.equals("下一题>")) return true;
        return false;
    }

    public QuestionInfo parse() {
        QuestionInfo info = new QuestionInfo();
        List<String> ls = lines();
        StringBuilder raw = new StringBuilder();
        for (String l : ls) raw.append(l).append('\n');
        info.rawText = raw.toString().trim();

        List<Integer> optionLineIdx = new ArrayList<Integer>();
        List<Option> opts = new ArrayList<Option>();
        Set<String> seen = new LinkedHashSet<String>();
        for (int i = 0; i < ls.size(); i++) {
            String line = ls.get(i).trim();
            Matcher m = OPTION.matcher(line);
            if (m.matches()) {
                String letter = m.group(1).toUpperCase(Locale.ROOT);
                String body = m.group(2).trim();
                if (!seen.add(letter)) continue;
                Option o = new Option();
                o.letter = letter;
                o.text = body;
                o.lineIndex = i;
                o.node = findNodeForLine(i);
                opts.add(o);
                optionLineIdx.add(i);
            } else {
                Matcher a = OPTION_ALONE.matcher(line);
                if (a.matches()) {
                    String letter = a.group(1).toUpperCase(Locale.ROOT);
                    if (seen.contains(letter)) continue;
                    String body = "";
                    int next = i + 1;
                    if (next < ls.size()) body = ls.get(next).trim();
                    if (OPTION.matcher(body).matches() || OPTION_ALONE.matcher(body).matches()) body = "";
                    if (body.length() == 0) continue;
                    Option o = new Option();
                    o.letter = letter;
                    o.text = body;
                    o.lineIndex = i;
                    o.node = findNodeForLine(i);
                    opts.add(o);
                    optionLineIdx.add(i);
                    seen.add(letter);
                }
            }
        }

        if (opts.size() >= 2) {
            info.hasOptions = true;
            info.options.addAll(opts);
            int firstOption = optionLineIdx.get(0);
            StringBuilder q = new StringBuilder();
            List<String> qLines = new ArrayList<String>();
            for (int i = 0; i < firstOption; i++) {
                String line = ls.get(i).trim();
                if (!isNoise(line) && line.length() > 0) qLines.add(line);
            }
            int start = Math.max(0, qLines.size() - 15);
            for (int i = start; i < qLines.size(); i++) {
                if (q.length() > 0) q.append('\n');
                q.append(qLines.get(i));
            }
            info.question = q.toString().trim();
            return info;
        }

        // Fallback: some apps render options as clickable cards without A/B/C letters.
        DisplayMetrics dm = Resources.getSystem().getDisplayMetrics();
        int sw = dm.widthPixels;
        int sh = dm.heightPixels;
        List<UiNode> candidates = new ArrayList<UiNode>();
        for (UiNode n : sortedNodes()) {
            String t = n.text.trim();
            if (isEditableNode(n)) continue;
            if (!n.clickable) continue;
            if (t.length() < 2 || t.length() > 160) continue;
            if (isNoise(t) || isNextControl(t) || isForbiddenControl(t)) continue;
            int cy = n.bounds.centerY();
            if (cy < sh * 0.18f || cy > sh * 0.92f) continue;
            if (n.bounds.width() < sw * 0.25f) continue;
            if (n.bounds.height() < 24) continue;
            candidates.add(n);
        }
        if (candidates.size() >= 2 && candidates.size() <= 6) {
            boolean vertical = true;
            int prevBottom = -1;
            for (UiNode n : candidates) {
                if (n.bounds.top < prevBottom) { vertical = false; break; }
                prevBottom = n.bounds.top;
            }
            if (vertical) {
                info.hasOptions = true;
                for (int i = 0; i < candidates.size(); i++) {
                    Option o = new Option();
                    o.letter = String.valueOf((char) ('A' + i));
                    o.text = candidates.get(i).text.trim();
                    o.node = candidates.get(i);
                    o.lineIndex = -1;
                    info.options.add(o);
                }
            }
        }

        // Question text: all useful non-noise lines.
        StringBuilder q = new StringBuilder();
        for (String line : ls) {
            if (isNoise(line)) continue;
            String s = line.trim();
            if (s.length() == 0) continue;
            if (q.length() > 0) q.append('\n');
            q.append(s);
        }
        info.question = q.toString().trim();
        return info;
    }

    private UiNode findNodeForLine(int lineIdx) {
        List<String> ls = lines();
        if (lineIdx < 0 || lineIdx >= ls.size()) return null;
        String target = ls.get(lineIdx);
        for (UiNode n : sortedNodes()) {
            if (target.contains(n.text.trim())) return n;
        }
        return null;
    }

    public UiNode findNextButton() {
        for (UiNode n : nodes) {
            if (n.text == null) continue;
            if (isNextControl(n.text)) return n;
        }
        return null;
    }

    public static String optionTextForAnswer(QuestionInfo info, String ans) {
        if (ans == null) return "";
        String a = ans.trim();
        for (Option o : info.options) {
            if (o.letter.equalsIgnoreCase(a) || o.text.equals(a)) return o.text;
        }
        return "";
    }
}
