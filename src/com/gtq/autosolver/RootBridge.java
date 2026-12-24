package com.gtq.autosolver;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RootBridge {
    public static class ShellResult {
        public int code = -1;
        public byte[] raw = new byte[0];
        public String text() {
            return new String(raw, java.nio.charset.Charset.forName("UTF-8"));
        }
    }

    private static final Pattern BOUNDS = Pattern.compile("\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]");

    private static ShellResult runSu(String command, long timeoutMs) {
        ShellResult res = new ShellResult();
        Process proc = null;
        Thread reader = null;
        try {
            proc = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
            final Process p = proc;
            final ByteArrayOutputStream bos = new ByteArrayOutputStream();
            reader = new Thread(new Runnable() {
                @Override
                public void run() {
                    InputStream in = null;
                    try {
                        in = p.getInputStream();
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    } catch (Exception ignored) {
                    } finally {
                        if (in != null) try { in.close(); } catch (Exception ignored) {}
                    }
                }
            });
            reader.start();
            boolean finished = proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!finished) {
                proc.destroy();
                res.code = -2;
            } else {
                res.code = proc.exitValue();
            }
            if (reader != null) reader.join(800);
            res.raw = bos.toByteArray();
        } catch (Exception e) {
            res.code = -3;
            res.raw = ("su error: " + e.getClass().getSimpleName() + ": " + e.getMessage())
                    .getBytes(java.nio.charset.Charset.forName("UTF-8"));
            if (proc != null) try { proc.destroy(); } catch (Exception ignored) {}
        }
        return res;
    }

    public static boolean isRootAvailable() {
        ShellResult r = runSu("id", 6000);
        return r.code == 0 && r.text().contains("uid=0");
    }

    public static Bitmap capture(Context ctx) {
        // Preferred: write PNG to the app cache directory, then read it directly.
        File f = new File(ctx.getCacheDir(), "root_cap.png");
        try {
            if (f.exists()) f.delete();
            ShellResult r = runSu("screencap -p " + f.getAbsolutePath(), 10000);
            if (r.code == 0 && f.exists() && f.length() > 100) {
                Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (b != null) return b;
            }
        } catch (Exception ignored) {
        } finally {
            try { if (f.exists()) f.delete(); } catch (Exception ignored) {}
        }
        // Fallback: read PNG bytes from stdout.
        try {
            ShellResult r = runSu("screencap -p", 10000);
            if (r.raw.length > 100 && (r.raw[0] & 0xFF) == 0x89) {
                return BitmapFactory.decodeByteArray(r.raw, 0, r.raw.length);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static UiDump dumpUi() {
        for (int attempt = 0; attempt < 2; attempt++) {
            ShellResult r = runSu(
                    "uiautomator dump /data/local/tmp/autosolver_ui.xml >/dev/null 2>&1; "
                            + "cat /data/local/tmp/autosolver_ui.xml", 14000);
            String xml = r.text();
            if (xml != null && xml.contains("<hierarchy")) {
                UiDump d = parseXml(xml);
                if (d != null && d.nodes.size() > 0) return d;
            }
            try { Thread.sleep(500); } catch (InterruptedException ignored) {}
        }
        return null;
    }

    public static UiDump parseXml(String xml) {
        UiDump dump = new UiDump();
        try {
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            XmlPullParser parser = factory.newPullParser();
            parser.setInput(new StringReader(xml));
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "node".equals(parser.getName())) {
                    String text = parser.getAttributeValue(null, "text");
                    String desc = parser.getAttributeValue(null, "content-desc");
                    String t = text != null && text.length() > 0 ? text : (desc == null ? "" : desc);
                    String bounds = parser.getAttributeValue(null, "bounds");
                    boolean clickable = "true".equals(parser.getAttributeValue(null, "clickable"));
                    String cls = parser.getAttributeValue(null, "class");
                    String pkg = parser.getAttributeValue(null, "package");
                    Rect rect = parseBounds(bounds);
                    if (t.length() > 0 || clickable || isEditableClass(cls)) {
                        hit(dump, t, rect, clickable, cls, pkg);
                    }
                }
                event = parser.next();
            }
            dump.packageName = dump.packageName == null ? "" : dump.packageName;
            return dump;
        } catch (Exception e) {
            return null;
        }
    }

    private static void hit(UiDump dump, String text, Rect rect, boolean clickable, String cls, String pkg) {
        if (dump.packageName.length() == 0 && pkg != null) dump.packageName = pkg;
        UiNode n = new UiNode(text, rect, clickable, cls, pkg);
        n.editable = isEditableClass(cls);
        dump.nodes.add(n);
    }

    private static boolean isEditableClass(String cls) {
        if (cls == null) return false;
        return cls.contains("EditText") || cls.contains("AutoCompleteTextView")
                || cls.contains("TextInputEditText");
    }

    private static Rect parseBounds(String s) {
        Rect r = new Rect();
        if (s == null) return r;
        Matcher m = BOUNDS.matcher(s);
        if (m.find()) {
            try {
                r.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                        Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4)));
            } catch (Exception ignored) {}
        }
        return r;
    }

    public static boolean tap(int x, int y) {
        ShellResult r = runSu("input tap " + x + " " + y, 5000);
        return r.code == 0;
    }

    public static boolean tapNode(UiNode node) {
        if (node == null || node.bounds.width() <= 0 || node.bounds.height() <= 0) return false;
        return tap(node.bounds.centerX(), node.bounds.centerY());
    }

    public static boolean keyevent(int keyCode) {
        ShellResult r = runSu("input keyevent " + keyCode, 4000);
        return r.code == 0;
    }

    public static String enableAccessibility(Context ctx) {
        String component = ctx.getPackageName() + "/" + AutoAccessibilityService.class.getName();
        ShellResult curRes = runSu("settings get secure enabled_accessibility_services", 5000);
        String cur = curRes.text().trim();
        if (cur.equals("null")) cur = "";
        if (!cur.contains(component)) {
            cur = cur.length() == 0 ? component : cur + ":" + component;
        }
        cur = cur.replace("'", "");
        StringBuilder sb = new StringBuilder();
        sb.append("settings put secure enabled_accessibility_services '").append(cur).append("'; ");
        sb.append("settings put secure accessibility_enabled 1; ");
        sb.append("appops set ").append(ctx.getPackageName()).append(" SYSTEM_ALERT_WINDOW allow; ");
        sb.append("pm grant ").append(ctx.getPackageName())
                .append(" android.permission.POST_NOTIFICATIONS 2>/dev/null; ");
        sb.append("echo OK");
        ShellResult r = runSu(sb.toString(), 10000);
        return r.text().trim();
    }

    public static void grantOverlay(Context ctx) {
        runSu("appops set " + ctx.getPackageName() + " SYSTEM_ALERT_WINDOW allow", 6000);
    }
}
