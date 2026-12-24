package com.gtq.autosolver;

import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class OverlayController {
    public interface Listener {
        void onToggle();
        void onManual();
        void onClose();
    }

    private final Context ctx;
    private final Listener listener;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams params;
    private LinearLayout root;
    private TextView titleView;
    private TextView answerView;
    private TextView statusView;
    private Button toggleButton;
    private Button minButton;
    private LinearLayout btnRow;
    private TextView resizeHandle;
    private boolean minimized = false;
    private int expandedWidth = 0;
    private int expandedHeight = 0;
    private boolean attached = false;
    private boolean hidden = false;
    private boolean userHidden = false;
    private volatile String lastAnswerText = "等待识别题目";
    private volatile String lastCopyText = "";

    public OverlayController(Context ctx, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics());
    }

    public void show() {
        if (attached) return;
        try {
            root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(14), dp(12), dp(14), dp(12));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor("#F2182233"));
            bg.setCornerRadius(dp(18));
            bg.setStroke(dp(1), Color.parseColor("#3B4A63"));
            root.setBackground(bg);
            root.setElevation(dp(10));

            LinearLayout titleRow = new LinearLayout(ctx);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleView = new TextView(ctx);
            titleView.setText("≡ 自动答题");
            titleView.setTextColor(Color.WHITE);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            titleView.setTypeface(null, android.graphics.Typeface.BOLD);
            titleView.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            titleRow.addView(titleView, titleLp);
            minButton = makeButton("—");
            minButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            minButton.setPadding(dp(2), 0, dp(2), 0);
            minButton.setMinHeight(dp(30));
            minButton.setMinimumHeight(dp(30));
            minButton.setBackground(roundBg("#334155", 9));
            LinearLayout.LayoutParams minLp = new LinearLayout.LayoutParams(
                    dp(42), dp(30));
            titleRow.addView(minButton, minLp);
            root.addView(titleRow);

            statusView = new TextView(ctx);
            statusView.setText("准备中…");
            statusView.setTextColor(Color.parseColor("#A9BBD4"));
            statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            statusView.setPadding(dp(8), dp(4), dp(8), dp(4));
            statusView.setBackground(roundBg("#243247", 8));
            LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            statusLp.setMargins(0, dp(4), 0, dp(6));
            root.addView(statusView, statusLp);

            answerView = new TextView(ctx);
            answerView.setText("等待识别题目");
            answerView.setTextColor(Color.parseColor("#99F6E4"));
            answerView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            answerView.setLineSpacing(dp(3), 1f);
            answerView.setMaxLines(9);
            answerView.setMinHeight(dp(56));
            answerView.setPadding(dp(10), dp(10), dp(10), dp(10));
            answerView.setBackground(roundBg("#111A28", 12));
            answerView.setTextIsSelectable(true);
            LinearLayout.LayoutParams ansLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            ansLp.setMargins(0, 0, 0, dp(8));
            root.addView(answerView, ansLp);

            btnRow = new LinearLayout(ctx);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            toggleButton = makeButton("暂停");
            toggleButton.setBackground(roundBg("#0D9488", 10));
            Button copy = makeButton("复制");
            copy.setBackground(roundBg("#0F766E", 10));
            Button manual = makeButton("识别");
            manual.setBackground(roundBg("#475569", 10));
            Button close = makeButton("关闭");
            close.setBackground(roundBg("#7F1D1D", 10));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            blp.setMargins(dp(2), 0, dp(2), 0);
            btnRow.addView(toggleButton, blp);
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            blp2.setMargins(dp(2), 0, dp(2), 0);
            btnRow.addView(copy, blp2);
            LinearLayout.LayoutParams blp3 = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            blp3.setMargins(dp(2), 0, dp(2), 0);
            btnRow.addView(manual, blp3);
            LinearLayout.LayoutParams blp4 = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            blp4.setMargins(dp(2), 0, dp(2), 0);
            btnRow.addView(close, blp4);
            root.addView(btnRow);

            resizeHandle = new TextView(ctx);
            resizeHandle.setText("◢");
            resizeHandle.setTextColor(Color.parseColor("#94A3B8"));
            resizeHandle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            resizeHandle.setGravity(Gravity.END | Gravity.BOTTOM);
            resizeHandle.setPadding(0, 0, dp(2), 0);
            LinearLayout.LayoutParams resizeLp = new LinearLayout.LayoutParams(
                    dp(44), dp(32));
            resizeLp.gravity = Gravity.END;
            root.addView(resizeHandle, resizeLp);

            toggleButton.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { listener.onToggle(); }
            });
            copy.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        String text = lastCopyText;
                        if (text.length() == 0 || text.equals("等待识别题目")) {
                            if (statusView != null) statusView.setText("暂无答案可复制");
                            return;
                        }
                        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("答案", text));
                            if (statusView != null) statusView.setText("答案已复制到剪贴板");
                            Toast.makeText(ctx, "答案已复制", Toast.LENGTH_SHORT).show();
                            Log.i("AutoSolver", "answer_copied len=" + text.length());
                        }
                    } catch (Exception e) {
                        ErrorLog.add(ctx, "复制答案", e);
                        if (statusView != null) statusView.setText("复制失败");
                    }
                }
            });
            manual.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { listener.onManual(); }
            });
            close.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { listener.onClose(); }
            });
            minButton.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggleMinimized(); }
            });

            SharedPreferences op = ctx.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE);
            expandedWidth = Math.max(dp(200), op.getInt("width", dp(312)));
            expandedHeight = op.getInt("height", 0);
            params = new WindowManager.LayoutParams(
                    expandedWidth, expandedHeight > 0 ? expandedHeight : WindowManager.LayoutParams.WRAP_CONTENT,
                    Build.VERSION.SDK_INT >= 26
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            params.gravity = Gravity.TOP | Gravity.START;
            int sw = ctx.getResources().getDisplayMetrics().widthPixels;
            int sh = ctx.getResources().getDisplayMetrics().heightPixels;
            int startW = Math.max(dp(220), expandedWidth);
            int startH = expandedHeight > 0 ? Math.max(dp(140), expandedHeight) : dp(300);
            int ix = op.getInt("x", dp(16));
            int iy = op.getInt("y", dp(180));
            params.x = Math.max(-startW + dp(48), Math.min(sw - dp(48), ix));
            params.y = Math.max(-startH + dp(48), Math.min(sh - dp(48), iy));
            updateAnswerLayout();

            View.OnTouchListener dragListener = new View.OnTouchListener() {
                private int startX, startY;
                private float downX, downY;
                private boolean moved;
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            startX = params.x;
                            startY = params.y;
                            downX = event.getRawX();
                            downY = event.getRawY();
                            moved = false;
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dx = event.getRawX() - downX;
                            float dy = event.getRawY() - downY;
                            if (!moved && (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6))) {
                                moved = true;
                            }
                            if (minimized && !moved) return true;
                            int rw = root.getWidth() > 0 ? root.getWidth() : dp(220);
                            int rh = root.getHeight() > 0 ? root.getHeight() : dp(140);
                            int sw2 = ctx.getResources().getDisplayMetrics().widthPixels;
                            int sh2 = ctx.getResources().getDisplayMetrics().heightPixels;
                            params.x = Math.max(-rw + dp(48), Math.min(sw2 - dp(48),
                                    startX + (int) dx));
                            params.y = Math.max(-rh + dp(48), Math.min(sh2 - dp(48),
                                    startY + (int) dy));
                            try { wm.updateViewLayout(root, params); } catch (Exception ignored) {}
                            return true;
                        case MotionEvent.ACTION_UP:
                            if (minimized && !moved) {
                                toggleMinimized();
                            } else {
                                savePosition();
                            }
                            return true;
                        case MotionEvent.ACTION_CANCEL:
                            savePosition();
                            return true;
                        default:
                            return true;
                    }
                }
            };
            titleRow.setOnTouchListener(dragListener);
            statusView.setOnTouchListener(dragListener);
            root.setOnTouchListener(dragListener);

            resizeHandle.setOnTouchListener(new View.OnTouchListener() {
                private int startW, startH;
                private float downX, downY;
                @Override
                public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getAction()) {
                        case MotionEvent.ACTION_DOWN:
                            startW = params.width > 0 ? params.width : root.getWidth();
                            startH = params.height > 0 ? params.height : root.getHeight();
                            downX = event.getRawX();
                            downY = event.getRawY();
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            if (minimized) return true;
                            int maxW = ctx.getResources().getDisplayMetrics().widthPixels;
                            int maxH = ctx.getResources().getDisplayMetrics().heightPixels;
                            int nw = startW + (int) (event.getRawX() - downX);
                            int nh = startH + (int) (event.getRawY() - downY);
                            nw = Math.max(dp(220), Math.min(maxW, nw));
                            nh = Math.max(dp(140), Math.min(maxH, nh));
                            params.width = nw;
                            params.height = nh;
                            expandedWidth = nw;
                            expandedHeight = nh;
                            updateAnswerLayout();
                            try { wm.updateViewLayout(root, params); } catch (Exception ignored) {}
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            if (!minimized) saveSize();
                            return true;
                        default:
                            return false;
                    }
                }
            });

            wm.addView(root, params);
            attached = true;
            hidden = false;
            userHidden = false;
        } catch (Exception e) {
            ErrorLog.add(ctx, "悬浮窗", e);
            attached = false;
        }
    }

    private void saveSize() {
        try {
            SharedPreferences.Editor ed = ctx.getSharedPreferences(
                    "overlay_prefs", Context.MODE_PRIVATE).edit();
            if (expandedWidth > 0) ed.putInt("width", expandedWidth);
            if (expandedHeight > 0) ed.putInt("height", expandedHeight);
            else ed.remove("height");
            ed.apply();
        } catch (Exception ignored) {
        }
    }

    private void savePosition() {
        if (params == null) return;
        try {
            ctx.getSharedPreferences("overlay_prefs", Context.MODE_PRIVATE).edit()
                    .putInt("x", params.x)
                    .putInt("y", params.y)
                    .apply();
        } catch (Exception ignored) {
        }
    }

    private void updateAnswerLayout() {
        if (answerView == null) return;
        try {
            LinearLayout.LayoutParams lp =
                    (LinearLayout.LayoutParams) answerView.getLayoutParams();
            if (params != null && params.height > 0 && !minimized) {
                lp.height = 0;
                lp.weight = 1f;
                answerView.setMaxLines(Integer.MAX_VALUE);
            } else {
                lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                lp.weight = 0f;
                answerView.setMaxLines(8);
            }
            answerView.setLayoutParams(lp);
        } catch (Exception ignored) {
        }
    }

    private void toggleMinimized() {
        if (root == null || params == null) return;
        try {
            if (!minimized) {
                expandedWidth = params.width > 0 ? params.width : root.getWidth();
                expandedHeight = params.height > 0 ? params.height : 0;
                params.width = WindowManager.LayoutParams.WRAP_CONTENT;
                params.height = WindowManager.LayoutParams.WRAP_CONTENT;
                root.setPadding(dp(10), dp(6), dp(10), dp(6));
                statusView.setVisibility(View.GONE);
                answerView.setVisibility(View.GONE);
                btnRow.setVisibility(View.GONE);
                resizeHandle.setVisibility(View.GONE);
                minButton.setVisibility(View.GONE);
                titleView.setText("≡ 展开");
                LinearLayout.LayoutParams tlp =
                        (LinearLayout.LayoutParams) titleView.getLayoutParams();
                tlp.width = LinearLayout.LayoutParams.WRAP_CONTENT;
                tlp.weight = 0f;
                titleView.setLayoutParams(tlp);
                minimized = true;
            } else {
                params.width = Math.max(dp(220), expandedWidth > 0 ? expandedWidth : dp(312));
                params.height = expandedHeight > 0
                        ? Math.max(dp(140), expandedHeight)
                        : WindowManager.LayoutParams.WRAP_CONTENT;
                root.setPadding(dp(14), dp(12), dp(14), dp(12));
                statusView.setVisibility(View.VISIBLE);
                answerView.setVisibility(View.VISIBLE);
                btnRow.setVisibility(View.VISIBLE);
                resizeHandle.setVisibility(View.VISIBLE);
                minButton.setVisibility(View.VISIBLE);
                titleView.setText("≡ 自动答题");
                minButton.setText("—");
                LinearLayout.LayoutParams tlp =
                        (LinearLayout.LayoutParams) titleView.getLayoutParams();
                tlp.width = 0;
                tlp.weight = 1f;
                titleView.setLayoutParams(tlp);
                minimized = false;
            }
            updateAnswerLayout();
            wm.updateViewLayout(root, params);
        } catch (Exception e) {
            ErrorLog.add(ctx, "悬浮窗最小化", e);
        }
    }

    private Button makeButton(String text) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        b.setAllCaps(false);
        b.setPadding(dp(4), dp(2), dp(4), dp(2));
        b.setMinHeight(dp(34));
        b.setMinimumHeight(dp(34));
        b.setBackground(roundBg("#2B3A52", 10));
        return b;
    }

    private GradientDrawable roundBg(String color, int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(color));
        bg.setCornerRadius(dp(radiusDp));
        return bg;
    }

    public boolean isAttached() {
        return attached;
    }

    public void setStatus(String text) {
        final String value = text == null ? "" : text;
        runOnMain(new Runnable() {
            @Override public void run() {
                if (statusView != null) statusView.setText(value);
            }
        });
    }

    public void setAnswer(String text) {
        final String value = text == null ? "" : text;
        lastAnswerText = value;
        runOnMain(new Runnable() {
            @Override public void run() {
                if (answerView != null) answerView.setText(value);
            }
        });
    }

    public void setPaused(boolean paused) {
        final boolean p = paused;
        runOnMain(new Runnable() {
            @Override public void run() {
                if (toggleButton != null) toggleButton.setText(p ? "继续" : "暂停");
            }
        });
    }

    public void setVisible(boolean visible) {
        final boolean v = visible && !userHidden;
        runOnMain(new Runnable() {
            @Override public void run() {
                if (root == null) return;
                hidden = !v;
                try {
                    root.setVisibility(v ? View.VISIBLE : View.GONE);
                } catch (Exception ignored) {}
            }
        });
    }

    public void hideByUser() {
        userHidden = true;
        setVisible(false);
    }

    public void showByUser() {
        userHidden = false;
        setVisible(true);
    }

    public boolean isUserHidden() {
        return userHidden;
    }

    public String getAnswerText() {
        return lastAnswerText;
    }

    public void setCopyText(String text) {
        lastCopyText = text == null ? "" : text;
    }

    public String getCopyText() {
        return lastCopyText;
    }

    private void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) r.run();
        else main.post(r);
    }

    public void remove() {
        if (!attached || root == null) return;
        try { wm.removeView(root); } catch (Exception ignored) {}
        attached = false;
        root = null;
        titleView = null;
        answerView = null;
        statusView = null;
        toggleButton = null;
        minButton = null;
        btnRow = null;
        resizeHandle = null;
        minimized = false;
        userHidden = false;
        lastCopyText = "";
    }
}
