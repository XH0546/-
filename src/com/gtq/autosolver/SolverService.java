package com.gtq.autosolver;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SolverService extends Service {
    public static final String ACTION_START = "com.gtq.autosolver.action.START";
    public static final String ACTION_STOP = "com.gtq.autosolver.action.STOP";
    public static final String ACTION_TOGGLE_OVERLAY = "com.gtq.autosolver.action.TOGGLE_OVERLAY";
    public static final String ACTION_SHOW_OVERLAY = "com.gtq.autosolver.action.SHOW_OVERLAY";
    public static final String ACTION_HIDE_OVERLAY = "com.gtq.autosolver.action.HIDE_OVERLAY";
    public static final String ACTION_SHORTCUT_SINGLE = "com.gtq.autosolver.action.SHORTCUT_SINGLE";
    public static final String ACTION_SHORTCUT_CONTINUOUS = "com.gtq.autosolver.action.SHORTCUT_CONTINUOUS";
    public static final String ACTION_COPY_ANSWER = "com.gtq.autosolver.action.COPY_ANSWER";
    public static final int RUN_SINGLE = 1;
    public static final int RUN_CONTINUOUS = 2;
    private static final String CHANNEL_ID = "solver_channel";
    private static final int NOTIFICATION_ID = 1001;

    private static volatile boolean runningFlag = false;
    private Config cfg;
    private OverlayController overlay;
    private volatile MediaProjection projection;
    private volatile ScreenCapture screenCapture;
    private HandlerThread engineThread;
    private Handler engineHandler;
    private volatile boolean running = false;
    private volatile boolean paused = false;
    private volatile boolean manualRequested = false;
    private volatile boolean rootAvailable = false;
    private String lastSignature = "";
    private String lastAnswer = "";
    private String lastOptionLetters = "";
    private boolean lastNextClicked = false;
    private boolean lastClickFailed = false;
    private int stuckCount = 0;
    private int runMode = RUN_CONTINUOUS;
    private String lastCopyText = "";
    private String lastRecordedSig = "";
    private long lastRecordedAt = 0;

    public static boolean isRunning() {
        return runningFlag;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopEverything();
            return START_NOT_STICKY;
        }
        if (ACTION_TOGGLE_OVERLAY.equals(action)) {
            toggleOverlayByUser();
            return START_STICKY;
        }
        if (ACTION_SHOW_OVERLAY.equals(action)) {
            showOverlayByUser();
            return START_STICKY;
        }
        if (ACTION_HIDE_OVERLAY.equals(action)) {
            hideOverlayByUser();
            return START_STICKY;
        }
        if (ACTION_COPY_ANSWER.equals(action)) {
            copyAnswerToClipboard();
            return START_STICKY;
        }
        final boolean shortcutSingle = ACTION_SHORTCUT_SINGLE.equals(action);
        final boolean shortcutContinuous = ACTION_SHORTCUT_CONTINUOUS.equals(action);
        if (shortcutSingle || shortcutContinuous) {
            if (running) {
                if (shortcutContinuous && runMode == RUN_CONTINUOUS) {
                    if (cfg == null || !cfg.hideShortcutPopup) {
                        Toast.makeText(this, "连续答题已停止", Toast.LENGTH_SHORT).show();
                    }
                    stopEverything();
                    return START_NOT_STICKY;
                }
                runMode = shortcutSingle ? RUN_SINGLE : RUN_CONTINUOUS;
                paused = false;
                manualRequested = true;
                if (overlay != null) overlay.setPaused(false);
                setOverlayStatus(shortcutSingle ? "单页答题：处理当前页" : "连续答题已开始");
                updateNotification();
                Log.i("AutoSolver", "shortcut_mode=" + (shortcutSingle ? "single" : "continuous"));
                return START_STICKY;
            }
        }
        if (ACTION_START.equals(action) || intent == null || shortcutSingle || shortcutContinuous) {
            cfg = Config.load(this);
            startForegroundCompat();
            if (intent != null && intent.hasExtra("result_data")) {
                try {
                    int code = intent.getIntExtra("result_code", 0);
                    Intent data = intent.getParcelableExtra("result_data");
                if (data != null) setupProjection(code, data);
                } catch (Exception e) {
                    setOverlayStatus("录屏授权异常: " + shortMsg(e));
                    ErrorLog.add(this, "录屏授权", e);
                }
            }
            if (running) return START_STICKY;

            runMode = shortcutSingle ? RUN_SINGLE : RUN_CONTINUOUS;
            rootAvailable = cfg.mode == 2 ? false : RootBridge.isRootAvailable();
            boolean fromShortcut = shortcutSingle || shortcutContinuous;
            showOverlay();
            if (fromShortcut && cfg.hideShortcutPopup && overlay != null) {
                overlay.hideByUser();
                updateNotification();
                Log.i("AutoSolver", "shortcut_overlay_hidden");
            }
            running = true;
            runningFlag = true;
            startEngine();
            return START_STICKY;
        }
        return START_NOT_STICKY;
    }

    private boolean useRootMode() {
        if (cfg == null) return false;
        if (cfg.mode == 2) return false;
        return rootAvailable;
    }

    private void setupProjection(int resultCode, Intent data) {
        try {
            if (projection != null) {
                try { projection.stop(); } catch (Exception ignored) {}
                projection = null;
                screenCapture = null;
            }
            MediaProjectionManager mpm =
                    (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            MediaProjection mp = mpm.getMediaProjection(resultCode, data);
            if (mp == null) return;
            mp.registerCallback(new MediaProjection.Callback() {
                @Override
                public void onStop() {
                    projection = null;
                    screenCapture = null;
                    setOverlayStatus("录屏已结束，仅文字模式");
                }
            }, new Handler(Looper.getMainLooper()));
            projection = mp;
            screenCapture = new ScreenCapture(this, mp);
        } catch (Exception e) {
            setOverlayStatus("初始化录屏失败: " + shortMsg(e));
            ErrorLog.add(this, "录屏初始化", e);
        }
    }

    private void startForegroundCompat() {
        Notification n = buildNotification();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(NOTIFICATION_ID, n);
            }
        } catch (Exception e) {
            ErrorLog.add(this, "前台服务", e);
            try { startForeground(NOTIFICATION_ID, n); } catch (Exception ignored) {}
        }
    }

    private Notification buildNotification() {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        boolean hidden = overlay != null && overlay.isUserHidden();
        String stateText;
        if (hidden) stateText = "悬浮窗已关闭 · 自动答题继续";
        else if (runMode == RUN_SINGLE && paused) stateText = "单页答题完成 · 可再次按键";
        else if (runMode == RUN_SINGLE) stateText = "单页答题中 · 答完本页结束";
        else stateText = "连续答题中 · 悬浮窗运行中";
        Intent toggle = new Intent(this, SolverService.class).setAction(ACTION_TOGGLE_OVERLAY);
        PendingIntent togglePi = PendingIntent.getService(this, 11, toggle,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent stop = new Intent(this, SolverService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 12, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent copy = new Intent(this, SolverService.class).setAction(ACTION_COPY_ANSWER);
        PendingIntent copyPi = PendingIntent.getService(this, 13, copy,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL_ID);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(android.R.drawable.ic_menu_edit)
                .setContentTitle("自动答题助手")
                .setContentText(stateText)
                .setOngoing(true)
                .setContentIntent(pi);
        Notification.Action toggleAction = new Notification.Action.Builder(
                android.R.drawable.ic_menu_view, hidden ? "显示悬浮窗" : "隐藏悬浮窗", togglePi).build();
        Notification.Action stopAction = new Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel, "停止", stopPi).build();
        Notification.Action copyAction = new Notification.Action.Builder(
                android.R.drawable.ic_menu_edit, "复制答案", copyPi).build();
        b.addAction(toggleAction);
        b.addAction(copyAction);
        b.addAction(stopAction);
        return b.build();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "自动答题",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("自动答题悬浮窗运行状态");
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void showOverlay() {
        if (overlay != null && overlay.isAttached()) return;
        overlay = new OverlayController(this, new OverlayController.Listener() {
            @Override public void onToggle() {
                paused = !paused;
                if (overlay != null) {
                    overlay.setPaused(paused);
                    overlay.setStatus(paused ? "已暂停" : "已继续");
                }
            }
            @Override public void onManual() {
                paused = false;
                manualRequested = true;
                if (overlay != null) overlay.setPaused(false);
            }
            @Override public void onClose() {
                hideOverlayByUser();
            }
        });
        overlay.show();
        if (!overlay.isAttached()) {
            Toast.makeText(this, "悬浮窗授权失败，请先授权悬浮窗", Toast.LENGTH_LONG).show();
        } else {
            overlay.setStatus(useRootMode() ? "Root 模式 · 准备中" : "无 Root 模式 · 准备中");
        }
        updateNotification();
    }

    private void toggleOverlayByUser() {
        if (overlay == null) return;
        if (overlay.isUserHidden()) showOverlayByUser();
        else hideOverlayByUser();
    }

    private void hideOverlayByUser() {
        if (overlay == null) return;
        overlay.hideByUser();
        updateNotification();
        Log.i("AutoSolver", "overlay_hidden_by_user");
        Toast.makeText(this, "悬浮窗已关闭，自动答题继续", Toast.LENGTH_SHORT).show();
    }

    private void showOverlayByUser() {
        if (overlay == null) return;
        overlay.showByUser();
        updateNotification();
        Log.i("AutoSolver", "overlay_shown_by_user");
        overlay.setStatus("悬浮窗已打开");
    }

    private void copyAnswerToClipboard() {
        String text = overlay != null ? overlay.getCopyText() : lastCopyText;
        if (text == null || text.length() == 0) {
            Toast.makeText(this, "暂无答案可复制", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("答案", text));
                Log.i("AutoSolver", "answer_copied len=" + text.length());
                Toast.makeText(this, "答案已复制", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "复制失败", Toast.LENGTH_SHORT).show();
        }
    }

    private void updateNotification() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIFICATION_ID, buildNotification());
        } catch (Exception ignored) {
        }
    }

    private void setOverlayStatus(String s) {
        if (overlay != null) overlay.setStatus(s);
    }

    private void startEngine() {
        if (engineThread != null) return;
        engineThread = new HandlerThread("solver-engine");
        engineThread.start();
        engineHandler = new Handler(engineThread.getLooper());
        engineHandler.post(new Runnable() {
            @Override public void run() {
                engineLoop();
            }
        });
    }

    private void engineLoop() {
        while (running) {
            try {
                if (!paused || manualRequested) {
                    manualRequested = false;
                    doOneCycle();
                }
                Thread.sleep(650);
            } catch (InterruptedException e) {
                break;
            } catch (Throwable t) {
                setOverlayStatus("运行错误: " + shortMsg(t));
                ErrorLog.add(this, "答题循环", t);
                try { Thread.sleep(1600); } catch (InterruptedException ignored) { break; }
            }
        }
    }

    private String readError = "";

    private void doOneCycle() throws Exception {
        boolean autoBefore = cfg.autoClick;
        Config.refreshRuntimeFlags(this, cfg);
        if (cfg.autoClick != autoBefore) {
            lastSignature = "";
            lastClickFailed = false;
            lastNextClicked = false;
            stuckCount = 0;
            Log.i("AutoSolver", "auto_click_changed=" + cfg.autoClick);
        }
        boolean rootMode = useRootMode();
        UiDump dump = readUi(rootMode);
        if (dump == null || dump.nodes.isEmpty()) {
            setOverlayStatus(rootMode ? "等待界面（Root 抓取失败）" : "等待无障碍读取界面…");
            return;
        }
        if (getPackageName().equals(dump.packageName)) {
            setOverlayStatus("请切换到答题页面");
            return;
        }

        UiDump.QuestionInfo q = dump.parse();
        if (!q.hasOptions && isCompletionScreen(q.question)) {
            paused = true;
            if (overlay != null) {
                overlay.setPaused(true);
                overlay.setStatus("答题结束（未提交）");
            }
            return;
        }
        if (q.question.length() == 0 && !q.hasOptions) {
            // Vision may still recover the question from a screenshot.
            if (!cfg.visionFallback) {
                setOverlayStatus("未识别到题目文本");
                return;
            }
        }

        String sig = signature(q);
        if (sig.equals(lastSignature)) {
            handleSamePage(dump, q, rootMode);
            return;
        }

        boolean needVision = cfg.visionFallback && (!q.hasOptions || q.question.length() < 8);
        byte[] jpeg = null;
        if (needVision) {
            setOverlayStatus("截屏中…");
            jpeg = captureJpeg(rootMode);
        }
        if ((q.question.length() == 0 && !q.hasOptions) && (jpeg == null || jpeg.length == 0)) {
            setOverlayStatus(rootMode ? "无法识别界面，请检查 Root 权限" : "无法识别界面，请开启无障碍或录屏");
            return;
        }

        setOverlayStatus("请求模型中…");
        ApiClient.Answer ans;
        try {
            ans = ApiClient.askWithFailover(cfg, q.question, q.options, jpeg,
                    new ApiClient.FailoverListener() {
                        @Override public void onProfileFailed(ApiProfile profile, ApiClient.ApiException error) {
                            Log.i("AutoSolver", "failover profile=" + profile.model
                                    + " category=" + error.category);
                            ErrorLog.add(SolverService.this, "接口失败",
                                    profile.displayName() + " / " + profile.model + "：" + error.getMessage());
                            setOverlayStatus("接口不可用：" + profile.displayName() + " · " + error.getMessage());
                        }
                        @Override public void onSwitching(ApiProfile profile) {
                            setOverlayStatus("自动切换模型：" + profile.displayName() + " / " + profile.model);
                        }
                    });
        } catch (Exception e) {
            setOverlayStatus("全部接口不可用：" + shortMsg(e));
            ErrorLog.add(this, "模型请求", e);
            return;
        }
        int usedIndex = cfg.indexOfId(ans.profileId);
        if (usedIndex >= 0 && usedIndex != cfg.activeProfileIndex) {
            cfg.activeProfileIndex = usedIndex;
            cfg.save(this);
        }
        Log.i("AutoSolver", "answer_used profile=" + ans.profileName + " model=" + ans.model);
        lastAnswer = ans.answer;
        lastSignature = sig;
        stuckCount = 0;
        lastNextClicked = false;
        lastClickFailed = false;

        String optionText = UiDump.optionTextForAnswer(q, ans.answer);
        String copyText = buildCopyText(q, ans.answer);
        lastCopyText = copyText;
        String display = "答案：" + ans.answer;
        if (optionText.length() > 0) display += "\n" + optionText;
        if (cfg.showExplanation && ans.explanation.length() > 0) {
            display += "\n解析：" + ans.explanation;
        }
        if (overlay != null) {
            overlay.setCopyText(copyText);
            overlay.setAnswer(display);
        }
        recordAnswer(q, ans, copyText, sig);
        setOverlayStatus("由 " + ans.profileName + " / " + ans.model + " 作答");

        if (!cfg.autoClick) {
            setOverlayStatus("已显示答案（自动点击已关闭）");
            finishSingleIfNeeded();
            return;
        }
        if (!q.hasOptions || q.options.isEmpty()) {
            if (overlay != null && overlay.isUserHidden()) {
                autoPasteFillAnswer(dump, q, ans.answer, rootMode);
            } else {
                setOverlayStatus("无选项可点，仅显示答案");
            }
            finishSingleIfNeeded();
            return;
        }

        List<String> letters = resolveLetters(q, ans.answer);
        lastOptionLetters = join(letters);
        if (letters.isEmpty()) {
            lastClickFailed = true;
            setOverlayStatus("答案无法匹配选项，请手动选择");
            ErrorLog.add(this, "答案匹配", "答案无法匹配选项：" + ans.answer);
            finishSingleIfNeeded();
            return;
        }

        boolean allOk = true;
        for (String letter : letters) {
            UiDump.Option o = findOption(q, letter);
            if (o == null || o.node == null || !clickNode(o.node, rootMode)) {
                allOk = false;
                break;
            }
            Thread.sleep(350);
        }
        if (!allOk) {
            lastClickFailed = true;
            setOverlayStatus("选项点击失败，请手动选择");
            ErrorLog.add(this, "点击选项", "选项点击失败：" + ans.answer);
            finishSingleIfNeeded();
            return;
        }

        Thread.sleep(550);
        UiDump d2 = readUi(rootMode);
        UiNode next = d2 == null ? null : d2.findNextButton();
        if (next == null) {
            Thread.sleep(500);
            d2 = readUi(rootMode);
            next = d2 == null ? null : d2.findNextButton();
        }
        if (next != null && UiDump.isNextControl(next.text)) {
            if (clickNode(next, rootMode)) {
                lastNextClicked = true;
                setOverlayStatus("已点选并进入下一题（未提交）");
            } else {
                lastClickFailed = true;
                setOverlayStatus("已点选，但下一题点击失败");
                ErrorLog.add(this, "点击下一题", "下一题点击失败");
            }
        } else {
            setOverlayStatus("已点选答案，未找到下一题（不会提交）");
        }
        finishSingleIfNeeded();
    }

    private List<String> splitFillAnswers(String answer, int blanks) {
        List<String> out = new ArrayList<String>();
        String a = answer == null ? "" : answer.trim();
        if (blanks <= 1) {
            if (a.length() > 0) out.add(a);
            return out;
        }
        String[] arr = a.split("\\s*(?:\\n|\\||｜|;|；)\\s*");
        if (arr.length < blanks) arr = a.split("\\s*(?:,|，|、)\\s*");
        if (arr.length < blanks) arr = a.split("\\s+");
        for (String s : arr) {
            if (s != null && s.trim().length() > 0) out.add(s.trim());
        }
        if (out.size() > blanks) {
            StringBuilder merged = new StringBuilder(out.get(blanks - 1));
            for (int i = blanks; i < out.size(); i++) merged.append(' ').append(out.get(i));
            while (out.size() > blanks) out.remove(out.size() - 1);
            out.set(blanks - 1, merged.toString());
        }
        return out;
    }

    private void autoPasteFillAnswer(UiDump dump, UiDump.QuestionInfo q, String answer,
                                     boolean rootMode) {
        List<UiNode> fields = dump.editableNodes();
        int markers = UiDump.countBlanks(q.question);
        int blanks = Math.max(fields.size(), markers);
        if (blanks < 1) blanks = 1;
        Log.i("AutoSolver", "fill_detect pkg=" + dump.packageName
                + " fields=" + fields.size() + " markers=" + markers);
        if (fields.isEmpty()) {
            setOverlayStatus("未找到填空输入框，无法自动粘贴");
            ErrorLog.add(this, "填空粘贴", "未找到可编辑输入框");
            return;
        }
        List<String> parts = splitFillAnswers(answer, blanks);
        int ok = 0;
        int total = fields.size();
        for (int i = 0; i < fields.size() && i < parts.size(); i++) {
            if (pasteFillField(fields.get(i), parts.get(i), rootMode)) ok++;
            try { Thread.sleep(320); } catch (InterruptedException e) { break; }
        }
        if (ok == total && parts.size() >= total) {
            setOverlayStatus("已自动复制并粘贴 " + ok + " 个空");
        } else {
            setOverlayStatus("已粘贴 " + ok + "/" + total + " 个空，请检查");
            ErrorLog.add(this, "填空粘贴", "粘贴结果 " + ok + "/" + total
                    + "，答案分段=" + parts.size() + "，空位数=" + blanks);
        }
        Log.i("AutoSolver", "fill_paste ok=" + ok + " total=" + total
                + " blanks=" + blanks + " parts=" + parts.size());
    }

    private boolean pasteFillField(UiNode field, String part, boolean rootMode) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("填空答案", part));
            }
            AutoAccessibilityService acc = AutoAccessibilityService.instance;
            if (acc != null && acc.pasteOrSetText(field, part)) return true;
            if (rootMode || rootAvailable) {
                if (!RootBridge.tapNode(field)) return false;
                Thread.sleep(220);
                return RootBridge.keyevent(android.view.KeyEvent.KEYCODE_PASTE);
            }
            return false;
        } catch (Exception e) {
            ErrorLog.add(this, "填空粘贴", e);
            return false;
        }
    }

    private void finishSingleIfNeeded() {
        if (runMode != RUN_SINGLE || paused) return;
        paused = true;
        if (overlay != null) {
            overlay.setPaused(true);
            overlay.setStatus("本页答题完成，已结束自动答题（未提交）");
        }
        updateNotification();
        Log.i("AutoSolver", "single_page_finished");
    }

    private static boolean isCompletionScreen(String question) {
        if (question == null) return false;
        String s = question.replace("\n", "").trim();
        return s.equals("测试完成") || s.contains("已到最后一题") || s.contains("考试结束")
                || s.contains("答题结束") || s.contains("已完成全部") || s.contains("没有更多题目");
    }

    private static String buildCopyText(UiDump.QuestionInfo q, String ans) {
        if (ans == null) return "";
        List<String> letters = resolveLetters(q, ans);
        if (!letters.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String letter : letters) {
                UiDump.Option o = findOption(q, letter);
                if (o != null) {
                    if (sb.length() > 0) sb.append('\n');
                    sb.append(o.text);
                }
            }
            if (sb.length() > 0) return sb.toString();
        }
        return ans.trim();
    }

    private void recordAnswer(UiDump.QuestionInfo q, ApiClient.Answer ans, String copyText, String sig) {
        long now = System.currentTimeMillis();
        if (sig != null && sig.equals(lastRecordedSig) && now - lastRecordedAt < 30000) return;
        lastRecordedSig = sig == null ? "" : sig;
        lastRecordedAt = now;
        AnswerStore.Record r = new AnswerStore.Record();
        r.time = AnswerStore.now();
        r.question = q.question == null ? "" : q.question;
        StringBuilder opts = new StringBuilder();
        for (UiDump.Option o : q.options) {
            if (opts.length() > 0) opts.append(" | ");
            opts.append(o.letter).append(". ").append(o.text);
        }
        r.options = opts.toString();
        r.answer = ans.answer == null ? "" : ans.answer;
        r.answerText = copyText == null ? "" : copyText;
        r.explanation = ans.explanation == null ? "" : ans.explanation;
        r.model = ans.model == null ? "" : ans.model;
        r.profile = ans.profileName == null ? "" : ans.profileName;
        AnswerStore.add(this, r);
        Log.i("AutoSolver", "answer_recorded count=" + AnswerStore.count(this));
    }

    private void handleSamePage(UiDump dump, UiDump.QuestionInfo q, boolean rootMode) {
        stuckCount++;
        if (lastNextClicked) {
            if (stuckCount >= 10) {
                paused = true;
                if (overlay != null) {
                    overlay.setPaused(true);
                    overlay.setStatus("页面未变化，已暂停（未提交）");
                }
                ErrorLog.add(this, "页面未变化", "连续 10 次检测到同一页面，已暂停");
            } else {
                setOverlayStatus("等待下一题加载…");
            }
            return;
        }
        if (lastClickFailed) {
            if (stuckCount == 2 && cfg.autoClick && q.hasOptions && !lastOptionLetters.isEmpty()) {
                // Retry once, then stop if still stuck.
                boolean ok = true;
                for (int i = 0; i < lastOptionLetters.length(); i++) {
                    UiDump.Option o = findOption(q, String.valueOf(lastOptionLetters.charAt(i)));
                    if (o == null || o.node == null || !clickNode(o.node, rootMode)) {
                        ok = false;
                        break;
                    }
                    try { Thread.sleep(300); } catch (InterruptedException ignored) {}
                }
                if (!ok) {
                    setOverlayStatus("再次点击失败，已暂停");
                    ErrorLog.add(this, "点击选项", "再次点击失败，已暂停");
                    paused = true;
                    if (overlay != null) overlay.setPaused(true);
                }
            } else if (stuckCount >= 5) {
                paused = true;
                if (overlay != null) {
                    overlay.setPaused(true);
                    overlay.setStatus("无法前进，已暂停（未提交）");
                }
                ErrorLog.add(this, "页面未变化", "多次点击后无法前进，已暂停");
            }
            return;
        }
        if (stuckCount >= 8) {
            paused = true;
            if (overlay != null) {
                overlay.setPaused(true);
                overlay.setStatus("题目未变化，已暂停（未提交）");
            }
            ErrorLog.add(this, "页面未变化", "连续 8 次检测到同一题目，已暂停");
        }
    }

    private UiDump readUi(boolean rootMode) {
        UiDump dump = null;
        if (rootMode) {
            dump = RootBridge.dumpUi();
        }
        if (dump == null || dump.nodes.isEmpty()) {
            AutoAccessibilityService acc = AutoAccessibilityService.instance;
            if (acc != null) dump = acc.dump();
        }
        return dump;
    }

    private boolean clickNode(UiNode node, boolean rootMode) {
        if (node == null) return false;
        if (rootMode) {
            if (RootBridge.tapNode(node)) return true;
        }
        AutoAccessibilityService acc = AutoAccessibilityService.instance;
        if (acc != null) {
            if (acc.click(node)) return true;
        }
        if (!rootMode && rootAvailable) {
            return RootBridge.tapNode(node);
        }
        return false;
    }

    private byte[] captureJpeg(boolean rootMode) {
        Bitmap bmp = null;
        if (overlay != null) overlay.setVisible(false);
        try {
            Thread.sleep(180);
            if (rootMode) {
                bmp = RootBridge.capture(this);
            } else if (screenCapture != null) {
                bmp = screenCapture.capture();
            }
        } catch (Exception e) {
            readError = shortMsg(e);
            ErrorLog.add(this, "截屏", e);
        } finally {
            if (overlay != null) overlay.setVisible(true);
        }
        if (bmp == null) {
            if (readError.length() > 0) setOverlayStatus("截屏失败: " + readError);
            return null;
        }
        byte[] jpeg = ScreenCapture.toJpeg(bmp, 1280);
        bmp.recycle();
        return jpeg;
    }

    private static String signature(UiDump.QuestionInfo q) {
        StringBuilder sb = new StringBuilder();
        sb.append(q.question).append('|');
        for (UiDump.Option o : q.options) sb.append(o.letter).append(':').append(o.text).append(';');
        return Integer.toHexString(sb.toString().hashCode()) + ":" + sb.length();
    }

    private static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) sb.append(s);
        return sb.toString();
    }

    private static UiDump.Option findOption(UiDump.QuestionInfo q, String letter) {
        if (letter == null) return null;
        for (UiDump.Option o : q.options) {
            if (o.letter.equalsIgnoreCase(letter)) return o;
        }
        return null;
    }

    private static List<String> resolveLetters(UiDump.QuestionInfo q, String ans) {
        List<String> out = new ArrayList<String>();
        if (ans == null) return out;
        String a = ans.trim();
        String upper = a.toUpperCase(Locale.ROOT);

        // Direct letter answer, e.g. "A" or "AC".
        String letters = "";
        for (int i = 0; i < upper.length(); i++) {
            char c = upper.charAt(i);
            if (c >= 'A' && c <= 'H') letters += c;
        }
        if (letters.length() > 0 && letters.length() <= 8 && a.length() <= 24) {
            for (int i = 0; i < letters.length(); i++) {
                String l = String.valueOf(letters.charAt(i));
                if (findOption(q, l) != null) out.add(l);
            }
            if (!out.isEmpty()) return out;
        }

        // True/false wording.
        if (a.equals("对") || a.equals("正确") || upper.equals("TRUE")) {
            for (UiDump.Option o : q.options) {
                if (o.text.contains("正确") || o.text.contains("对") || o.text.equalsIgnoreCase("true")) {
                    out.add(o.letter);
                    return out;
                }
            }
        }
        if (a.equals("错") || a.equals("错误") || upper.equals("FALSE")) {
            for (UiDump.Option o : q.options) {
                if (o.text.contains("错误") || o.text.contains("错") || o.text.equalsIgnoreCase("false")) {
                    out.add(o.letter);
                    return out;
                }
            }
        }

        // Answer equals or contains an option's text.
        for (UiDump.Option o : q.options) {
            if (o.text.equals(a) || a.contains(o.text) || o.text.contains(a)) {
                if (a.length() >= 1) {
                    out.add(o.letter);
                    return out;
                }
            }
        }
        return out;
    }

    private void stopEverything() {
        running = false;
        runningFlag = false;
        if (overlay != null) {
            overlay.remove();
            overlay = null;
        }
        if (projection != null) {
            try { projection.stop(); } catch (Exception ignored) {}
            projection = null;
            screenCapture = null;
        }
        if (engineThread != null) {
            try { engineThread.quitSafely(); } catch (Exception ignored) {}
            engineThread = null;
            engineHandler = null;
        }
        try { stopForeground(STOP_FOREGROUND_REMOVE); } catch (Exception ignored) {}
        stopSelf();
    }

    @Override
    public void onDestroy() {
        running = false;
        runningFlag = false;
        if (engineThread != null) {
            try { engineThread.quitSafely(); } catch (Exception ignored) {}
            engineThread = null;
        }
        if (overlay != null) {
            overlay.remove();
            overlay = null;
        }
        if (projection != null) {
            try { projection.stop(); } catch (Exception ignored) {}
            projection = null;
            screenCapture = null;
        }
        super.onDestroy();
    }

    private static String shortMsg(Throwable t) {
        if (t == null) return "未知错误";
        String m = t.getMessage();
        if (m == null) m = t.getClass().getSimpleName();
        return m.length() > 120 ? m.substring(0, 120) : m;
    }
}
