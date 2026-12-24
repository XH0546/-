package com.gtq.autosolver;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.KeyEvent;
import android.util.Log;
import android.widget.Toast;

public class AutoAccessibilityService extends AccessibilityService {
    public static volatile AutoAccessibilityService instance;
    public static volatile boolean captureMode = false;
    private static final int MAX_NODES = 1200;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                        | AccessibilityEvent.TYPE_VIEW_CLICKED;
                info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
                info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                        | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                        | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
                        | AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
                setServiceInfo(info);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onDestroy() {
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // Polling is driven by SolverService; no event-specific work is required.
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        if (captureMode) return false;
        Config cfg = Config.load(this);
        if (event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_UP
                || event.getKeyCode() == KeyEvent.KEYCODE_VOLUME_DOWN) {
            Log.i("AutoSolver", "key_event code=" + event.getKeyCode()
                    + " action=" + event.getAction() + " enabled=" + cfg.shortcutsEnabled);
        }
        if (!cfg.shortcutsEnabled) return false;
        int code = event.getKeyCode();
        boolean single = code == cfg.singleKey;
        boolean continuous = code == cfg.continuousKey;
        if (!single && !continuous) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            sendShortcut(single ? SolverService.ACTION_SHORTCUT_SINGLE
                    : SolverService.ACTION_SHORTCUT_CONTINUOUS);
        }
        return true;
    }

    private void sendShortcut(String action) {
        try {
            Intent i = new Intent(this, SolverService.class);
            i.setAction(action);
            startForegroundService(i);
        } catch (Exception e) {
            ErrorLog.add(this, "快捷键", e);
            Toast.makeText(this, "快捷键启动失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    public UiDump dump() {
        UiDump dump = new UiDump();
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return dump;
            CharSequence pkg = root.getPackageName();
            dump.packageName = pkg == null ? "" : pkg.toString();
            collect(root, dump, 0);
        } catch (Exception ignored) {
        }
        return dump;
    }

    private void collect(AccessibilityNodeInfo node, UiDump dump, int depth) {
        if (node == null || depth > 40 || dump.nodes.size() >= MAX_NODES) return;
        try {
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            String t = text == null ? "" : text.toString().trim();
            if (t.length() == 0 && desc != null) t = desc.toString().trim();
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            boolean clickable = node.isClickable();
            boolean editable = node.isEditable();
            String cls = node.getClassName() == null ? "" : node.getClassName().toString();
            boolean editClass = cls.contains("EditText") || cls.contains("AutoCompleteTextView")
                    || cls.contains("TextInputEditText");
            if (t.length() > 0 || clickable || editable || editClass) {
                String pkg = node.getPackageName() == null ? "" : node.getPackageName().toString();
                UiNode un = new UiNode(t, r, clickable, cls, pkg);
                un.editable = editable || editClass;
                un.focused = node.isFocused();
                dump.nodes.add(un);
            }
            int count = node.getChildCount();
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    collect(child, dump, depth + 1);
                }
            }
        } catch (Exception ignored) {
        }
    }

    public boolean click(UiNode target) {
        if (target == null) return false;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            AccessibilityNodeInfo found = find(root, target, true, 0);
            if (found == null) found = find(root, target, false, 0);
            if (found != null) {
                AccessibilityNodeInfo cur = found;
                for (int i = 0; i < 7 && cur != null; i++) {
                    if (cur.isClickable() && cur.isEnabled()) {
                        if (cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                    }
                    AccessibilityNodeInfo parent = cur.getParent();
                    if (parent == null) break;
                    cur = parent;
                }
            }
        } catch (Exception ignored) {
        }
        return gestureClick(target.bounds.centerX(), target.bounds.centerY());
    }

    private AccessibilityNodeInfo find(AccessibilityNodeInfo node, UiNode target, boolean exact, int depth) {
        if (node == null || depth > 40) return null;
        try {
            CharSequence text = node.getText();
            CharSequence desc = node.getContentDescription();
            String t = text == null ? "" : text.toString().trim();
            if (t.length() == 0 && desc != null) t = desc.toString().trim();
            Rect r = new Rect();
            node.getBoundsInScreen(r);
            String want = target.text == null ? "" : target.text.trim();
            boolean textMatch = exact ? t.equals(want) : (t.length() > 0 && (t.contains(want) || want.contains(t)));
            boolean close = Math.abs(r.centerX() - target.bounds.centerX()) <= 40
                    && Math.abs(r.centerY() - target.bounds.centerY()) <= 40;
            if (want.length() > 0 && textMatch && (close || r.intersect(target.bounds))) {
                return node;
            }
            int count = node.getChildCount();
            for (int i = 0; i < count; i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    AccessibilityNodeInfo got = find(child, target, exact, depth + 1);
                    if (got != null) return got;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public boolean gestureClick(int x, int y) {
        try {
            Path path = new Path();
            path.moveTo(x, y);
            GestureDescription.StrokeDescription stroke =
                    new GestureDescription.StrokeDescription(path, 0, 80);
            GestureDescription gesture = new GestureDescription.Builder().addStroke(stroke).build();
            return dispatchGesture(gesture, null, null);
        } catch (Exception e) {
            ErrorLog.add(this, "手势点击", e);
            return false;
        }
    }

    public boolean pasteOrSetText(UiNode target, String text) {
        if (target == null || text == null) return false;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return false;
            AccessibilityNodeInfo found = findEditable(root, target, 0);
            if (found == null) return false;
            found.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            found.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            found.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            try { Thread.sleep(160); } catch (InterruptedException ignored) {}
            CharSequence now = found.getText();
            if (now != null && text.equals(now.toString().trim())) return true;
            android.os.Bundle b = new android.os.Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            return found.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b);
        } catch (Exception e) {
            ErrorLog.add(this, "填空粘贴", e);
            return false;
        }
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node, UiNode target, int depth) {
        if (node == null || depth > 40) return null;
        try {
            String cls = node.getClassName() == null ? "" : node.getClassName().toString();
            boolean editable = node.isEditable() || cls.contains("EditText") || cls.contains("AutoCompleteTextView");
            if (editable) {
                Rect r = new Rect();
                node.getBoundsInScreen(r);
                if (r.intersect(target.bounds) || (Math.abs(r.centerX() - target.bounds.centerX()) <= 30
                        && Math.abs(r.centerY() - target.bounds.centerY()) <= 30)) {
                    return node;
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) {
                    AccessibilityNodeInfo got = findEditable(child, target, depth + 1);
                    if (got != null) return got;
                }
            }
        } catch (Exception ignored) {}
        return null;
    }
}
