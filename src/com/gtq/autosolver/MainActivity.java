package com.gtq.autosolver;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.KeyEvent;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    private static final int REQ_PROJECTION = 1001;
    private static final int REQ_NOTIFICATION = 1002;
    private static final String[] MODES = {"自动", "root", "免root"};

    private class ProfileCard {
        ApiProfile profile;
        LinearLayout root;
        LinearLayout body;
        TextView titleView;
        TextView statusView;
        Button toggleButton;
        EditText nameEdit;
        EditText urlEdit;
        EditText keyEdit;
        EditText modelEdit;
        Switch enabledBox;
        ApiClient.CheckResult result;
        boolean checking = false;
        boolean expanded = false;
    }

    private Config cfg;
    private final Button[] modeButtons = new Button[3];
    private int selectedMode = 0;
    private Switch autoClickBox;
    private Switch explanationBox;
    private Switch visionBox;
    private Switch shortcutsBox;
    private Switch shortcutPopupBox;
    private TextView modeHintView;
    private boolean dark = true;
    private Button singleKeyButton;
    private Button continuousKeyButton;
    private Button recordsButton;
    private Button errorLogButton;
    private Button startRunButton;
    private Button stopRunButton;
    private int runButtonState = 0;
    private int capturingAction = 0;
    private TextView statusView;
    private TextView summaryView;
    private LinearLayout apiContainer;
    private final List<ProfileCard> cards = new ArrayList<ProfileCard>();
    private volatile boolean rootAvailable = false;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private int bgC() {
        return Color.parseColor(dark ? "#0B0F14" : "#F5F7FA");
    }

    private int cardC() {
        return Color.parseColor(dark ? "#151B23" : "#FFFFFF");
    }

    private int card2C() {
        return Color.parseColor(dark ? "#1B222C" : "#F8FAFC");
    }

    private int borderC() {
        return Color.parseColor(dark ? "#2A3441" : "#E2E8F0");
    }

    private int textC() {
        return Color.parseColor(dark ? "#E6EDF3" : "#0F172A");
    }

    private int mutedC() {
        return Color.parseColor(dark ? "#8B949E" : "#64748B");
    }

    private String primaryColor() {
        return dark ? "#0D9488" : "#2563EB";
    }

    private String primaryDarkColor() {
        return dark ? "#0F766E" : "#1D4ED8";
    }

    private int accentTextC() {
        return Color.parseColor(dark ? "#5EEAD4" : "#1E3A8A");
    }

    private String outlineAccent() {
        return dark ? "#38BDF8" : "#0369A1";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cfg = Config.load(this);
        dark = true;
        setContentView(buildUi());
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController ic = getWindow().getInsetsController();
            if (ic != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ic.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        loadFields();
        rebuildApiCards();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATION);
        }
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (!cards.isEmpty() && cfg.activeProfileIndex >= 0
                        && cfg.activeProfileIndex < cards.size()) {
                    checkProfile(cards.get(cfg.activeProfileIndex), false);
                }
            }
        }, 700);
    }

    protected boolean apiScreen() {
        return false;
    }

    protected boolean settingsScreen() {
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateRecordsButton();
        updateErrorLogButton();
        if (SolverService.isRunning()) {
            runButtonState = 1;
        }
        updateRunButtons();
        refreshPermissions();
    }

    private View buildUi() {
        if (apiScreen()) return buildApiScreen();
        if (settingsScreen()) return buildSettingsScreen();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgC());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(box);
        final LinearLayout insetBox = box;
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    top = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                insetBox.setPadding(dp(18), top + dp(12), dp(18), bottom + dp(24));
                return insets;
            }
        });

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));
        GradientDrawable heroBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{Color.parseColor("#151B23"), Color.parseColor("#0F3D3A")}
                        : new int[]{Color.parseColor("#0F172A"), Color.parseColor("#1E40AF")});
        heroBg.setCornerRadius(dp(22));
        heroBg.setStroke(dp(1), borderC());
        hero.setBackground(heroBg);
        hero.setElevation(dp(3));
        box.addView(hero);

        TextView title = new TextView(this);
        title.setText("自动答题助手");
        title.setTextColor(Color.WHITE);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        heroTop.addView(title, titleLp);
        hero.addView(heroTop);

        TextView desc = new TextView(this);
        desc.setText("多接口自动切换 · 悬浮窗答题 · 自动/root/免root\n"
                + "隐藏后继续答题 · 自动粘贴 · 不点击提交/交卷");
        desc.setTextColor(dark ? Color.parseColor("#9FB3C8") : Color.parseColor("#DBEAFE"));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        desc.setLineSpacing(dp(3), 1f);
        desc.setPadding(0, dp(8), 0, 0);
        hero.addView(desc);

        LinearLayout apiCard = sectionCard();
        box.addView(apiCard, sectionLp());
        TextView apiTitle = new TextView(this);
        apiTitle.setText("API 接口");
        apiTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        apiTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        apiTitle.setTextColor(textC());
        apiCard.addView(apiTitle);

        summaryView = new TextView(this);
        summaryView.setText("已启用模型：加载中…");
        summaryView.setTextColor(accentTextC());
        summaryView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summaryView.setLineSpacing(dp(2), 1f);
        summaryView.setPadding(dp(10), dp(9), dp(10), dp(9));
        GradientDrawable sumBg = new GradientDrawable();
        sumBg.setColor(dark ? Color.parseColor("#122A2A") : Color.parseColor("#E0EAFF"));
        sumBg.setStroke(dp(1), dark ? Color.parseColor("#1F4A45") : Color.parseColor("#BFDBFE"));
        sumBg.setCornerRadius(dp(12));
        summaryView.setBackground(sumBg);
        LinearLayout.LayoutParams sumLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sumLp.setMargins(0, dp(10), 0, 0);
        apiCard.addView(summaryView, sumLp);

        Button manageApi = makeButton("管理 API 接口", primaryColor());
        LinearLayout.LayoutParams mapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mapLp.setMargins(0, dp(10), 0, 0);
        apiCard.addView(manageApi, mapLp);
        manageApi.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, ApiConfigActivity.class));
            }
        });

        LinearLayout modeCard = sectionCard();
        box.addView(modeCard, sectionLp());
        TextView modeTitle = new TextView(this);
        modeTitle.setText("运行方式");
        modeTitle.setTextColor(textC());
        modeTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        modeTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        modeCard.addView(modeTitle);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < MODES.length; i++) {
            final int idx = i;
            Button b = makeButton(MODES[i], dark ? "#1B222C" : "#E2E8F0");
            b.setTextColor(mutedC());
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            b.setPadding(dp(4), dp(11), dp(4), dp(11));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(i == 0 ? 0 : dp(4), 0, i == MODES.length - 1 ? 0 : dp(4), 0);
            modeRow.addView(b, lp);
            modeButtons[i] = b;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedMode = idx;
                    cfg.mode = idx;
                    cfg.save(MainActivity.this);
                    updateModeButtons();
                }
            });
        }
        LinearLayout.LayoutParams modeRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        modeRowLp.setMargins(0, dp(10), 0, 0);
        modeCard.addView(modeRow, modeRowLp);
        modeHintView = new TextView(this);
        modeHintView.setTextColor(mutedC());
        modeHintView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        modeHintView.setPadding(0, dp(8), 0, 0);
        modeCard.addView(modeHintView);

        LinearLayout runCard = sectionCard();
        box.addView(runCard, sectionLp());
        Button start = makeButton("开始运行", "#1B222C");
        Button stop = makeButton("停止运行", "#1B222C");
        startRunButton = start;
        stopRunButton = stop;
        start.setTextColor(mutedC());
        stop.setTextColor(mutedC());
        addActionRow(runCard, start, stop);
        start.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                runButtonState = 1;
                updateRunButtons();
                onStartClicked();
            }
        });
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                runButtonState = 2;
                updateRunButtons();
                startService(new Intent(MainActivity.this, SolverService.class)
                        .setAction(SolverService.ACTION_STOP));
                Toast.makeText(MainActivity.this, "已停止", Toast.LENGTH_SHORT).show();
                refreshPermissions();
            }
        });

        LinearLayout settingsCard = sectionCard();
        box.addView(settingsCard, sectionLp());
        Button settingsButton = makeButton("设置", primaryColor());
        LinearLayout.LayoutParams settingsLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        settingsLp.setMargins(0, 0, 0, 0);
        settingsCard.addView(settingsButton, settingsLp);
        settingsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        Button saveMain = makeOutlineButton("保存配置", "#9FB3C8");
        LinearLayout.LayoutParams saveMainLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveMainLp.setMargins(0, dp(8), 0, 0);
        settingsCard.addView(saveMain, saveMainLp);
        saveMain.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveConfig(); }
        });

        TextView tip = new TextView(this);
        tip.setText("提示：免root模式需开启无障碍；视觉模型需授权录屏。root 模式会调用 su。"
                + "折叠某个接口卡片时会自动检测该模型；点“检测全部”可检查所有已启用接口并自动切换到可用模型。");
        tip.setTextColor(mutedC());
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tip.setPadding(0, dp(6), 0, dp(8));
        box.addView(tip);

        statusView = new TextView(this);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusView.setTextColor(mutedC());
        statusView.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(cardC());
        stBg.setStroke(dp(1), borderC());
        stBg.setCornerRadius(dp(12));
        statusView.setBackground(stBg);
        statusView.setText("状态检查中…");
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.setMargins(0, dp(14), 0, 0);
        box.addView(statusView, stLp);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(bgC());
        frame.addView(scroll);
        View scrim = new View(this);
        scrim.setBackgroundColor(bgC());
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, statusBarHeight());
        scrimLp.gravity = Gravity.TOP;
        frame.addView(scrim, scrimLp);
        return frame;
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private View buildApiScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgC());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(box);
        final LinearLayout insetBox = box;
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    top = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                insetBox.setPadding(dp(18), top + dp(12), dp(18), bottom + dp(24));
                return insets;
            }
        });

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("API 接口配置");
        title.setTextColor(textC());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        topRow.addView(title, tlp);
        Button back = makeOutlineButton("返回", outlineAccent());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(8), 0, 0, 0);
        topRow.addView(back, blp);
        box.addView(topRow);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        addLabel(box, "模型配置");
        summaryView = new TextView(this);
        summaryView.setText("已启用模型：加载中…");
        summaryView.setTextColor(accentTextC());
        summaryView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        summaryView.setLineSpacing(dp(2), 1f);
        summaryView.setPadding(dp(10), dp(9), dp(10), dp(9));
        GradientDrawable sumBg = new GradientDrawable();
        sumBg.setColor(dark ? Color.parseColor("#122A2A") : Color.parseColor("#E0EAFF"));
        sumBg.setStroke(dp(1), dark ? Color.parseColor("#1F4A45") : Color.parseColor("#BFDBFE"));
        sumBg.setCornerRadius(dp(12));
        summaryView.setBackground(sumBg);
        box.addView(summaryView);

        LinearLayout apiBtns = new LinearLayout(this);
        apiBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button addApi = makeButton("添加 API", primaryColor());
        Button checkAll = makeButton("检测全部", primaryDarkColor());
        LinearLayout.LayoutParams alb = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        alb.setMargins(0, dp(10), dp(4), 0);
        apiBtns.addView(addApi, alb);
        LinearLayout.LayoutParams alb2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        alb2.setMargins(dp(4), dp(10), 0, 0);
        apiBtns.addView(checkAll, alb2);
        box.addView(apiBtns);
        addApi.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { addProfile(); }
        });
        checkAll.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { checkAllProfiles(); }
        });

        apiContainer = new LinearLayout(this);
        apiContainer.setOrientation(LinearLayout.VERTICAL);
        apiContainer.setPadding(0, dp(4), 0, dp(4));
        box.addView(apiContainer);

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(bgC());
        frame.addView(scroll);
        View scrim = new View(this);
        scrim.setBackgroundColor(bgC());
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, statusBarHeight());
        scrimLp.gravity = Gravity.TOP;
        frame.addView(scrim, scrimLp);
        return frame;
    }

    private View buildSettingsScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgC());
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(18), dp(18), dp(28));
        scroll.addView(box);
        final LinearLayout insetBox = box;
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top;
                int bottom;
                if (Build.VERSION.SDK_INT >= 30) {
                    top = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                insetBox.setPadding(dp(18), top + dp(12), dp(18), bottom + dp(24));
                return insets;
            }
        });

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextColor(textC());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        topRow.addView(title, tlp);
        Button back = makeOutlineButton("返回", outlineAccent());
        topRow.addView(back);
        box.addView(topRow);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        LinearLayout behaviorCard = sectionCard();
        box.addView(behaviorCard, sectionLp());
        autoClickBox = darkSwitch();
        autoClickBox.setText("自动答题（关闭后只显示答案，不点选项/下一题）");
        autoClickBox.setTextColor(textC());
        autoClickBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        behaviorCard.addView(autoClickBox);

        explanationBox = darkSwitch();
        explanationBox.setText("显示答案解析（关闭后只返回答案）");
        explanationBox.setTextColor(textC());
        explanationBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        behaviorCard.addView(explanationBox);

        visionBox = darkSwitch();
        visionBox.setText("文字识别失败时截图发给视觉模型");
        visionBox.setTextColor(textC());
        visionBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        behaviorCard.addView(visionBox);

        LinearLayout shortcutCard = sectionCard();
        box.addView(shortcutCard, sectionLp());
        TextView shortcutTitle = new TextView(this);
        shortcutTitle.setText("快捷键（需开启无障碍服务）");
        shortcutTitle.setTextColor(textC());
        shortcutTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        shortcutTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        shortcutCard.addView(shortcutTitle);

        shortcutsBox = darkSwitch();
        shortcutsBox.setText("启用快捷键（关闭后按键恢复正常功能）");
        shortcutsBox.setTextColor(textC());
        shortcutsBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        shortcutsBox.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                cfg.shortcutsEnabled = isChecked;
                cfg.save(MainActivity.this);
            }
        });
        shortcutCard.addView(shortcutsBox);

        shortcutPopupBox = darkSwitch();
        shortcutPopupBox.setText("快捷键隐藏弹窗（启动/停止时静默）");
        shortcutPopupBox.setTextColor(textC());
        shortcutPopupBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        shortcutCard.addView(shortcutPopupBox);

        LinearLayout keyRow = new LinearLayout(this);
        keyRow.setOrientation(LinearLayout.HORIZONTAL);
        singleKeyButton = makeSmallButton("单页答题键：" + keyName(cfg.singleKey), "#334155");
        continuousKeyButton = makeSmallButton("连续/停止键：" + keyName(cfg.continuousKey), "#334155");
        LinearLayout.LayoutParams klp1 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        klp1.setMargins(0, dp(8), dp(4), 0);
        keyRow.addView(singleKeyButton, klp1);
        LinearLayout.LayoutParams klp2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        klp2.setMargins(dp(4), dp(8), 0, 0);
        keyRow.addView(continuousKeyButton, klp2);
        shortcutCard.addView(keyRow);
        singleKeyButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startCapture(1); }
        });
        continuousKeyButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startCapture(2); }
        });

        TextView keyTip = new TextView(this);
        keyTip.setText("点上面的按键按钮后按下任意键即可自定义（返回键取消）。单页答题：处理当前页后停止；连续答题：从当前题连续作答，再按一次停止。");
        keyTip.setTextColor(mutedC());
        keyTip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        keyTip.setPadding(0, dp(8), 0, 0);
        shortcutCard.addView(keyTip);

        statusView = new TextView(this);
        statusView.setTextColor(mutedC());
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusView.setPadding(0, dp(8), 0, 0);
        shortcutCard.addView(statusView);

        LinearLayout otherCard = sectionCard();
        box.addView(otherCard, sectionLp());
        TextView otherTitle = new TextView(this);
        otherTitle.setText("其他设置");
        otherTitle.setTextColor(textC());
        otherTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        otherTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        otherCard.addView(otherTitle);

        Button overlay = makeOutlineButton("悬浮窗权限", "#38BDF8");
        addFullAction(otherCard, overlay);
        overlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            }
        });

        Button acc = makeOutlineButton("无障碍权限", "#38BDF8");
        addFullAction(otherCard, acc);
        acc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        Button rootGrant = makeOutlineButton("Root 一键授权", "#A78BFA");
        addFullAction(otherCard, rootGrant);
        rootGrant.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { rootGrant(); }
        });

        recordsButton = makeOutlineButton("答案记录", "#5EEAD4");
        addFullAction(otherCard, recordsButton);
        recordsButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showRecords(); }
        });

        errorLogButton = makeOutlineButton("报错日志", "#F87171");
        addFullAction(otherCard, errorLogButton);
        errorLogButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showErrorLogs(); }
        });

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(bgC());
        frame.addView(scroll);
        View scrim = new View(this);
        scrim.setBackgroundColor(bgC());
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, statusBarHeight());
        scrimLp.gravity = Gravity.TOP;
        frame.addView(scrim, scrimLp);
        return frame;
    }

    private void addLabel(LinearLayout box, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(textC());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(0, dp(18), 0, dp(6));
        box.addView(tv);
    }

    private LinearLayout sectionCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardC());
        bg.setCornerRadius(dp(20));
        bg.setStroke(dp(1), borderC());
        card.setBackground(bg);
        card.setElevation(dp(1));
        return card;
    }

    private Switch darkSwitch() {
        Switch sw = new Switch(this);
        int[][] states = new int[][]{{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{
                Color.parseColor("#2DD4BF"), Color.parseColor("#94A3B8")}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{
                Color.parseColor("#0F766E"), Color.parseColor("#374151")}));
        return sw;
    }

    private LinearLayout.LayoutParams sectionLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(16), 0, 0);
        return lp;
    }

    private void addActionRow(LinearLayout parent, Button left, Button right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l1.setMargins(0, dp(8), dp(4), 0);
        row.addView(left, l1);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        l2.setMargins(dp(4), dp(8), 0, 0);
        row.addView(right, l2);
        parent.addView(row);
    }

    private void addFullAction(LinearLayout parent, Button button) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        parent.addView(button, lp);
    }

    private Button makeButton(String text, String color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        b.setPadding(dp(8), dp(9), dp(8), dp(9));
        b.setMinHeight(dp(42));
        b.setMinimumHeight(dp(42));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(color));
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        return b;
    }

    private Button makeOutlineButton(String text, String color) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(color));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        b.setPadding(dp(8), dp(9), dp(8), dp(9));
        b.setMinHeight(dp(42));
        b.setMinimumHeight(dp(42));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardC());
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.parseColor(color));
        b.setBackground(bg);
        return b;
    }

    private void updateModeButtons() {
        for (int i = 0; i < modeButtons.length; i++) {
            Button b = modeButtons[i];
            if (b == null) continue;
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(12));
            if (i == selectedMode) {
                bg.setColor(Color.parseColor(primaryColor()));
                b.setTextColor(Color.WHITE);
            } else {
                bg.setColor(card2C());
                b.setTextColor(mutedC());
            }
            b.setBackground(bg);
        }
        if (modeHintView != null) modeHintView.setText(modeHintText(selectedMode));
    }

    private String modeHintText(int mode) {
        if (mode == 1) return "root：始终调用 su 执行点击与输入";
        if (mode == 2) return "免root：仅使用无障碍服务";
        return "自动：有 Root 时用 root，否则自动切换免root";
    }

    private Button makeSmallButton(String text, String color) {
        Button b = makeButton(text, color);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        b.setMinHeight(dp(34));
        b.setMinimumHeight(dp(34));
        return b;
    }

    private void addFullButton(LinearLayout box, Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, 0);
        box.addView(b, lp);
    }

    private EditText addEdit(LinearLayout box, String hint, String value, int inputType) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value == null ? "" : value);
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        e.setTextColor(textC());
        e.setHintTextColor(mutedC());
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(dark ? Color.parseColor("#0F141A") : Color.WHITE);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), borderC());
        e.setBackground(bg);
        e.setPadding(dp(8), dp(7), dp(8), dp(7));
        box.addView(e, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return e;
    }

    private void addCardLabel(LinearLayout box, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(mutedC());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setPadding(0, dp(4), 0, dp(1));
        box.addView(tv);
    }

    private String keyName(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_VOLUME_UP: return "音量+";
            case KeyEvent.KEYCODE_VOLUME_DOWN: return "音量-";
            case KeyEvent.KEYCODE_CAMERA: return "相机键";
            case KeyEvent.KEYCODE_HEADSETHOOK: return "耳机键";
            case KeyEvent.KEYCODE_MEDIA_NEXT: return "媒体下一首";
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: return "媒体上一首";
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: return "媒体播放/暂停";
            case KeyEvent.KEYCODE_VOLUME_MUTE: return "静音键";
            default:
                String s = KeyEvent.keyCodeToString(keyCode);
                return s == null ? ("键码 " + keyCode) : s.replace("KEYCODE_", "");
        }
    }

    private void updateKeyButtons() {
        if (singleKeyButton == null || continuousKeyButton == null) return;
        if (capturingAction == 1) {
            singleKeyButton.setText("单页答题键：按下按键…");
            continuousKeyButton.setText("连续/停止键：" + keyName(cfg.continuousKey));
        } else if (capturingAction == 2) {
            singleKeyButton.setText("单页答题键：" + keyName(cfg.singleKey));
            continuousKeyButton.setText("连续/停止键：按下按键…");
        } else {
            singleKeyButton.setText("单页答题键：" + keyName(cfg.singleKey));
            continuousKeyButton.setText("连续/停止键：" + keyName(cfg.continuousKey));
        }
    }

    private void updateRunButtons() {
        if (startRunButton == null || stopRunButton == null) return;
        styleRunButton(startRunButton, runButtonState == 1);
        styleRunButton(stopRunButton, runButtonState == 2);
    }

    private void styleRunButton(Button button, boolean active) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? Color.parseColor(primaryColor()) : card2C());
        bg.setCornerRadius(dp(14));
        button.setBackground(bg);
        button.setTextColor(active ? Color.WHITE : mutedC());
        button.setAllCaps(false);
    }

    private void startCapture(int action) {
        capturingAction = action;
        AutoAccessibilityService.captureMode = true;
        statusView.setText("请按下要设置的按键…（返回键取消）");
        updateKeyButtons();
    }

    private void cancelCapture() {
        capturingAction = 0;
        AutoAccessibilityService.captureMode = false;
        updateKeyButtons();
        statusView.setText("已取消按键设置");
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (capturingAction != 0) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                cancelCapture();
                return true;
            }
            if (capturingAction == 1) {
                if (keyCode == cfg.continuousKey) {
                    Toast.makeText(this, "该键已用于连续/停止，请换一个键", Toast.LENGTH_SHORT).show();
                    return true;
                }
                cfg.singleKey = keyCode;
            } else {
                if (keyCode == cfg.singleKey) {
                    Toast.makeText(this, "该键已用于单页答题，请换一个键", Toast.LENGTH_SHORT).show();
                    return true;
                }
                cfg.continuousKey = keyCode;
            }
            cfg.save(this);
            capturingAction = 0;
            AutoAccessibilityService.captureMode = false;
            updateKeyButtons();
            statusView.setText("快捷键已更新：单页 " + keyName(cfg.singleKey)
                    + " / 连续 " + keyName(cfg.continuousKey));
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (capturingAction != 0) return true;
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onPause() {
        if (capturingAction != 0) {
            capturingAction = 0;
            AutoAccessibilityService.captureMode = false;
        }
        if (settingsScreen() && autoClickBox != null) {
            syncUiToConfig();
        }
        super.onPause();
    }

    private void loadFields() {
        if (autoClickBox == null) return;
        selectedMode = Math.max(0, Math.min(2, cfg.mode));
        updateModeButtons();
        autoClickBox.setChecked(cfg.autoClick);
        explanationBox.setChecked(cfg.showExplanation);
        visionBox.setChecked(cfg.visionFallback);
        shortcutsBox.setChecked(cfg.shortcutsEnabled);
        shortcutPopupBox.setChecked(cfg.hideShortcutPopup);
        updateKeyButtons();
    }

    private void rebuildApiCards() {
        if (apiContainer == null) {
            updateSummary();
            return;
        }
        apiContainer.removeAllViews();
        cards.clear();
        for (int i = 0; i < cfg.profiles.size(); i++) {
            ProfileCard c = createCard(cfg.profiles.get(i));
            cards.add(c);
            apiContainer.addView(c.root);
        }
        updateSummary();
    }

    private ProfileCard createCard(final ApiProfile p) {
        final ProfileCard c = new ProfileCard();
        c.profile = p;
        c.root = new LinearLayout(this);
        c.root.setOrientation(LinearLayout.VERTICAL);
        c.root.setPadding(dp(10), dp(8), dp(10), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(cardC());
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), borderC());
        c.root.setBackground(bg);
        LinearLayout.LayoutParams rootLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rootLp.setMargins(0, dp(6), 0, dp(4));
        c.root.setLayoutParams(rootLp);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        c.titleView = new TextView(this);
        c.titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        c.titleView.setTypeface(null, android.graphics.Typeface.BOLD);
        c.titleView.setTextColor(textC());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(c.titleView, tlp);
        c.toggleButton = makeSmallButton("展开", dark ? "#2A3441" : "#64748B");
        LinearLayout.LayoutParams tglp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tglp.setMargins(dp(6), 0, 0, 0);
        header.addView(c.toggleButton, tglp);
        c.root.addView(header);

        c.statusView = new TextView(this);
        c.statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        c.statusView.setPadding(0, dp(2), 0, dp(4));
        c.root.addView(c.statusView);

        c.body = new LinearLayout(this);
        c.body.setOrientation(LinearLayout.VERTICAL);
        c.body.setVisibility(View.GONE);
        addCardLabel(c.body, "名称");
        c.nameEdit = addEdit(c.body, "例如：OpenAI / DeepSeek", p.name, InputType.TYPE_CLASS_TEXT);
        addCardLabel(c.body, "API 地址（OpenAI 兼容 /chat/completions）");
        c.urlEdit = addEdit(c.body, Config.DEFAULT_URL, p.apiUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addCardLabel(c.body, "API Key");
        c.keyEdit = addEdit(c.body, "sk-...", p.apiKey,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addCardLabel(c.body, "模型名称");
        c.modelEdit = addEdit(c.body, Config.DEFAULT_MODEL, p.model, InputType.TYPE_CLASS_TEXT);
        c.enabledBox = darkSwitch();
        c.enabledBox.setText("启用此接口");
        c.enabledBox.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        c.enabledBox.setTextColor(textC());
        c.enabledBox.setChecked(p.enabled);
        c.enabledBox.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton buttonView, boolean isChecked) {
                c.profile.enabled = isChecked;
                updateSummary();
            }
        });
        c.body.addView(c.enabledBox);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button setCurrent = makeSmallButton("设为当前", primaryColor());
        Button delete = makeSmallButton("删除", dark ? "#B91C1C" : "#DC2626");
        LinearLayout.LayoutParams r1 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        r1.setMargins(0, dp(6), dp(4), 0);
        row.addView(setCurrent, r1);
        LinearLayout.LayoutParams r2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        r2.setMargins(dp(4), dp(6), 0, 0);
        row.addView(delete, r2);
        c.body.addView(row);
        c.root.addView(c.body);

        c.toggleButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (c.expanded) collapseCard(c, true);
                else expandCard(c);
            }
        });
        setCurrent.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                syncAllCards();
                int idx = cfg.profiles.indexOf(c.profile);
                if (idx >= 0) cfg.activeProfileIndex = idx;
                cfg.ensureValidActive();
                cfg.save(MainActivity.this);
                refreshCardVisuals();
                updateSummary();
                Toast.makeText(MainActivity.this, "当前模型：" + c.profile.displayName(),
                        Toast.LENGTH_SHORT).show();
            }
        });
        delete.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                syncAllCards();
                if (cfg.profiles.size() <= 1) {
                    Toast.makeText(MainActivity.this, "至少保留一个接口", Toast.LENGTH_SHORT).show();
                    return;
                }
                int idx = cfg.profiles.indexOf(c.profile);
                if (idx >= 0) {
                    cfg.profiles.remove(idx);
                    if (cfg.activeProfileIndex >= cfg.profiles.size()) {
                        cfg.activeProfileIndex = cfg.profiles.size() - 1;
                    }
                    cfg.ensureValidActive();
                    cfg.save(MainActivity.this);
                    rebuildApiCards();
                }
            }
        });

        updateCardVisual(c);
        return c;
    }

    private void expandCard(ProfileCard c) {
        c.expanded = true;
        c.body.setVisibility(View.VISIBLE);
        c.toggleButton.setText("折叠");
    }

    private void collapseCard(ProfileCard c, boolean detect) {
        syncCard(c);
        c.expanded = false;
        c.body.setVisibility(View.GONE);
        c.toggleButton.setText("展开");
        if (detect) checkProfile(c, true);
    }

    private void syncCard(ProfileCard c) {
        c.profile.name = c.nameEdit.getText().toString().trim();
        c.profile.apiUrl = c.urlEdit.getText().toString().trim();
        c.profile.apiKey = c.keyEdit.getText().toString().trim();
        c.profile.model = c.modelEdit.getText().toString().trim();
        c.profile.enabled = c.enabledBox.isChecked();
    }

    private void syncAllCards() {
        for (ProfileCard c : cards) syncCard(c);
    }

    private void refreshCardVisuals() {
        for (ProfileCard c : cards) updateCardVisual(c);
    }

    private void updateCardVisual(ProfileCard c) {
        int idx = cfg.profiles.indexOf(c.profile);
        boolean active = idx == cfg.activeProfileIndex;
        String model = c.profile.model == null ? "" : c.profile.model.trim();
        c.titleView.setText((active ? "★ " : "") + c.profile.displayName()
                + " · " + (model.length() == 0 ? "未填模型" : model));
        String status;
        int color;
        if (c.checking) {
            status = "检测中…";
            color = Color.parseColor("#8B949E");
        } else if (!c.profile.enabled) {
            status = "未启用";
            color = Color.parseColor("#8B949E");
        } else if (c.result == null) {
            status = "未检测";
            color = Color.parseColor("#8B949E");
        } else if (c.result.ok) {
            status = "可用";
            color = Color.parseColor("#34D399");
        } else {
            status = "不可用：" + c.result.message;
            color = Color.parseColor("#F87171");
        }
        c.statusView.setText((active ? "当前模型｜" : "状态｜") + status);
        c.statusView.setTextColor(color);
        c.toggleButton.setText(c.expanded ? "折叠" : "展开");
    }

    private void updateSummary() {
        if (summaryView == null) return;
        StringBuilder sb = new StringBuilder("已启用模型：");
        int count = 0;
        if (cards.isEmpty()) {
            for (int i = 0; i < cfg.profiles.size(); i++) {
                ApiProfile p = cfg.profiles.get(i);
                if (!p.enabled) continue;
                count++;
                sb.append('\n').append('·').append(' ')
                        .append(p.displayName())
                        .append(" / ").append(p.model == null ? "" : p.model)
                        .append(i == cfg.activeProfileIndex ? "（当前）" : "")
                        .append(" — 未检测");
            }
        } else {
        for (ProfileCard c : cards) {
            if (!c.profile.enabled) continue;
            count++;
            boolean active = cfg.profiles.indexOf(c.profile) == cfg.activeProfileIndex;
            String st;
            if (c.checking) st = "检测中…";
            else if (c.result == null) st = "未检测";
            else st = c.result.ok ? "可用" : ("不可用：" + c.result.message);
            sb.append('\n').append('·').append(' ')
                    .append(c.profile.displayName())
                    .append(" / ").append(c.profile.model == null ? "" : c.profile.model)
                    .append(active ? "（当前）" : "")
                    .append(" — ").append(st);
        }
        }
        if (count == 0) sb.append("无");
        summaryView.setText(sb.toString());
    }

    private void checkProfile(final ProfileCard c, final boolean save) {
        syncAllCards();
        if (save) cfg.save(this);
        if (!c.profile.enabled) {
            c.checking = false;
            c.result = null;
            updateCardVisual(c);
            updateSummary();
            return;
        }
        c.checking = true;
        c.result = null;
        updateCardVisual(c);
        updateSummary();
        final ApiProfile p = c.profile;
        new Thread(new Runnable() {
            @Override public void run() {
                final ApiClient.CheckResult r = ApiClient.checkProfile(p);
                ui.post(new Runnable() {
                    @Override public void run() {
                        c.checking = false;
                        c.result = r;
                        if (!r.ok) {
                            ErrorLog.add(MainActivity.this, "接口检测",
                                    p.displayName() + " / " + p.model + "：" + r.message);
                        }
                        updateCardVisual(c);
                        updateSummary();
                        if (save) {
                            statusView.setText("检测完成：" + p.displayName()
                                    + (r.ok ? " 可用" : " 不可用：" + r.message));
                        }
                    }
                });
            }
        }).start();
    }

    private void checkAllProfiles() {
        saveConfig();
        final List<ApiProfile> enabled = cfg.enabledProfiles();
        if (enabled.isEmpty()) {
            Toast.makeText(this, "请至少启用一个 API 接口", Toast.LENGTH_SHORT).show();
            return;
        }
        statusView.setText("正在检测 " + enabled.size() + " 个已启用接口…");
        for (ProfileCard c : cards) {
            if (c.profile.enabled) {
                c.checking = true;
                c.result = null;
            } else {
                c.checking = false;
                c.result = null;
            }
            updateCardVisual(c);
        }
        updateSummary();
        new Thread(new Runnable() {
            @Override public void run() {
                final Map<String, ApiClient.CheckResult> results =
                        new LinkedHashMap<String, ApiClient.CheckResult>();
                for (ApiProfile p : enabled) {
                    ApiClient.CheckResult r = ApiClient.checkProfile(p);
                    results.put(p.id, r);
                    if (!r.ok) {
                        ErrorLog.add(MainActivity.this, "接口检测",
                                p.displayName() + " / " + p.model + "：" + r.message);
                    }
                }
                ui.post(new Runnable() {
                    @Override public void run() {
                        for (ProfileCard c : cards) {
                            c.checking = false;
                            c.result = results.get(c.profile.id);
                            updateCardVisual(c);
                        }
                        ApiProfile active = cfg.getActiveProfile();
                        ApiClient.CheckResult ar = active == null ? null : results.get(active.id);
                        if (active != null && (ar == null || !ar.ok)) {
                            for (ApiProfile p : enabled) {
                                ApiClient.CheckResult rr = results.get(p.id);
                                if (rr != null && rr.ok) {
                                    int idx = cfg.indexOfId(p.id);
                                    if (idx >= 0) {
                                        cfg.activeProfileIndex = idx;
                                        cfg.save(MainActivity.this);
                                    }
                                    break;
                                }
                            }
                        }
                        refreshCardVisuals();
                        updateSummary();
                        statusView.setText("检测完成，已启用模型见上方列表");
                        Toast.makeText(MainActivity.this, "检测完成", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }).start();
    }

    private void addProfile() {
        syncAllCards();
        int n = cfg.profiles.size() + 1;
        ApiProfile p = new ApiProfile(Config.newProfileId(), "接口 " + n,
                Config.DEFAULT_URL, "", Config.DEFAULT_MODEL, true);
        cfg.profiles.add(p);
        cfg.save(this);
        rebuildApiCards();
        if (!cards.isEmpty()) expandCard(cards.get(cards.size() - 1));
    }

    private void syncUiToConfig() {
        syncAllCards();
        if (autoClickBox != null) {
            cfg.mode = selectedMode;
            cfg.autoClick = autoClickBox.isChecked();
            cfg.showExplanation = explanationBox.isChecked();
            cfg.visionFallback = visionBox.isChecked();
            cfg.shortcutsEnabled = shortcutsBox.isChecked();
            cfg.hideShortcutPopup = shortcutPopupBox.isChecked();
        }
        cfg.ensureValidActive();
        cfg.save(this);
    }

    private boolean saveConfig() {
        syncUiToConfig();
        refreshCardVisuals();
        updateSummary();
        Toast.makeText(this, "配置已保存", Toast.LENGTH_SHORT).show();
        return true;
    }

    private void onStartClicked() {
        saveConfig();
        if (cfg.enabledProfiles().isEmpty()) {
            runButtonState = 0;
            updateRunButtons();
            Toast.makeText(this, "请至少启用一个 API 接口", Toast.LENGTH_LONG).show();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            runButtonState = 0;
            updateRunButtons();
            Toast.makeText(this, "请先授权悬浮窗", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        final int mode = cfg.mode;
        new Thread(new Runnable() {
            @Override public void run() {
                final boolean root = mode != 2 && RootBridge.isRootAvailable();
                ui.post(new Runnable() {
                    @Override public void run() {
                        rootAvailable = root;
                        boolean requestProjection = cfg.visionFallback && !(mode == 1 && root);
                        if (mode == 1 && !root) {
                            Toast.makeText(MainActivity.this, "未检测到 Root，已按免root模式运行",
                                    Toast.LENGTH_LONG).show();
                        }
                        if (requestProjection) {
                            MediaProjectionManager mpm =
                                    (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
                            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION);
                        } else {
                            startSolver(-1, null);
                        }
                    }
                });
            }
        }).start();
    }

    private void startSolver(int resultCode, Intent data) {
        Intent i = new Intent(this, SolverService.class);
        i.setAction(SolverService.ACTION_START);
        if (data != null && resultCode >= 0) {
            i.putExtra("result_code", resultCode);
            i.putExtra("result_data", data);
        }
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        Toast.makeText(this, "已启动，请切换到答题页面", Toast.LENGTH_SHORT).show();
        ui.postDelayed(new Runnable() {
            @Override public void run() { refreshPermissions(); }
        }, 600);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PROJECTION) {
            if (resultCode == RESULT_OK && data != null) {
                startSolver(resultCode, data);
            } else {
                Toast.makeText(this, "未授权录屏，将以文字模式运行", Toast.LENGTH_LONG).show();
                startSolver(-1, null);
            }
        }
    }

    private void rootGrant() {
        statusView.setText("正在申请 Root…");
        new Thread(new Runnable() {
            @Override public void run() {
                final boolean root = RootBridge.isRootAvailable();
                final String out = root ? RootBridge.enableAccessibility(MainActivity.this) : "未检测到 Root";
                ui.post(new Runnable() {
                    @Override public void run() {
                        rootAvailable = root;
                        statusView.setText(root ? ("Root 授权结果：" + out) : out);
                        refreshPermissions();
                    }
                });
            }
        }).start();
    }

    private void updateRecordsButton() {
        if (recordsButton == null) return;
        recordsButton.setText("答案记录");
    }

    private void updateErrorLogButton() {
        if (errorLogButton == null) return;
        errorLogButton.setText("报错日志");
    }

    private void showErrorLogs() {
        List<ErrorLog.Entry> list = ErrorLog.load(this);
        if (list.isEmpty()) {
            Toast.makeText(this, "暂无报错日志", Toast.LENGTH_SHORT).show();
            return;
        }
        int start = Math.max(0, list.size() - 100);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < list.size(); i++) {
            sb.append(ErrorLog.format(list.get(i)));
        }
        final String text = sb.toString();
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("报错日志（共 " + list.size() + " 条，显示最近 " + (list.size() - start) + " 条）");
        b.setMessage(text);
        b.setPositiveButton("关闭", null);
        b.setNegativeButton("清空", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface dialog, int which) {
                confirmClearErrorLogs();
            }
        });
        b.setNeutralButton("复制全部", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface dialog, int which) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("报错日志", text));
                        Toast.makeText(MainActivity.this, "报错日志已复制", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    ErrorLog.add(MainActivity.this, "复制报错日志", e);
                    Toast.makeText(MainActivity.this, "复制失败", Toast.LENGTH_SHORT).show();
                }
            }
        });
        b.show();
    }

    private void confirmClearErrorLogs() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("清空报错日志");
        b.setMessage("确定清空所有报错日志？");
        b.setPositiveButton("清空", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface dialog, int which) {
                ErrorLog.clear(MainActivity.this);
                updateErrorLogButton();
                Toast.makeText(MainActivity.this, "报错日志已清空", Toast.LENGTH_SHORT).show();
            }
        });
        b.setNegativeButton("取消", null);
        b.show();
    }

    private void showRecords() {
        List<AnswerStore.Record> list = AnswerStore.load(this);
        if (list.isEmpty()) {
            Toast.makeText(this, "暂无答案记录", Toast.LENGTH_SHORT).show();
            return;
        }
        int start = Math.max(0, list.size() - 50);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < list.size(); i++) {
            AnswerStore.Record r = list.get(i);
            sb.append('[').append(r.time).append("] ")
                    .append(r.profile).append(" / ").append(r.model).append('\n');
            sb.append("题目：").append(r.question).append('\n');
            if (r.options.length() > 0) sb.append("选项：").append(r.options).append('\n');
            sb.append("答案：").append(r.answer);
            if (r.answerText.length() > 0 && !r.answerText.equals(r.answer)) {
                sb.append("（").append(r.answerText).append("）");
            }
            sb.append('\n');
            if (cfg.showExplanation && r.explanation.length() > 0) {
                sb.append("解析：").append(r.explanation).append('\n');
            }
            sb.append('\n');
        }
        final String text = sb.toString();
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("答案记录（共 " + list.size() + " 条，显示最近 " + (list.size() - start) + " 条）");
        b.setMessage(text);
        b.setPositiveButton("关闭", null);
        b.setNegativeButton("清空", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface dialog, int which) {
                confirmClearRecords();
            }
        });
        b.setNeutralButton("复制全部", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface dialog, int which) {
                try {
                    ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("答案记录", text));
                        Toast.makeText(MainActivity.this, "记录已复制", Toast.LENGTH_SHORT).show();
                    }
                } catch (Exception e) {
                    ErrorLog.add(MainActivity.this, "复制答案记录", e);
                    Toast.makeText(MainActivity.this, "复制失败", Toast.LENGTH_SHORT).show();
                }
            }
        });
        b.show();
    }

    private void confirmClearRecords() {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle("清空答案记录");
        b.setMessage("确定清空所有答案记录？");
        b.setPositiveButton("清空", new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface dialog, int which) {
                AnswerStore.clear(MainActivity.this);
                updateRecordsButton();
                Toast.makeText(MainActivity.this, "答案记录已清空", Toast.LENGTH_SHORT).show();
            }
        });
        b.setNegativeButton("取消", null);
        b.show();
    }

    private void testApi() {
        saveConfig();
        statusView.setText("测试当前 API（失败自动切换）…");
        final Config testCfg = Config.load(this);
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    ApiClient.Answer a = ApiClient.askWithFailover(testCfg, "1+1等于几？", null, null, null);
                    final String msg = "API 正常，模型 " + a.profileName + " / " + a.model
                            + "，回答：" + a.answer;
                    ui.post(new Runnable() {
                        @Override public void run() { statusView.setText(msg); }
                    });
                } catch (final Exception e) {
                    ErrorLog.add(MainActivity.this, "API 测试", e);
                    ui.post(new Runnable() {
                        @Override public void run() {
                            statusView.setText("API 失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private boolean isAccessibilityEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        String full = getPackageName() + "/" + AutoAccessibilityService.class.getName();
        String shortName = getPackageName() + "/" + AutoAccessibilityService.class.getSimpleName();
        return enabled.contains(full) || enabled.contains(shortName);
    }

    private void refreshPermissions() {
        if (statusView == null || settingsScreen()) return;
        final boolean overlay = Settings.canDrawOverlays(this);
        final boolean acc = isAccessibilityEnabled();
        final boolean running = SolverService.isRunning();
        final boolean root = rootAvailable;
        statusView.setText("悬浮窗：" + (overlay ? "✓" : "✗")
                + "　无障碍：" + (acc ? "✓" : "✗")
                + "　Root：" + (root ? "✓" : "✗")
                + "　服务：" + (running ? "运行中" : "已停止"));
        if (cfg.mode != 2) {
            new Thread(new Runnable() {
                @Override public void run() {
                    final boolean r = RootBridge.isRootAvailable();
                    ui.post(new Runnable() {
                        @Override public void run() {
                            rootAvailable = r;
                            boolean ov = Settings.canDrawOverlays(MainActivity.this);
                            boolean ac = isAccessibilityEnabled();
                            boolean run = SolverService.isRunning();
                            statusView.setText("悬浮窗：" + (ov ? "✓" : "✗")
                                    + "　无障碍：" + (ac ? "✓" : "✗")
                                    + "　Root：" + (r ? "✓" : "✗")
                                    + "　服务：" + (run ? "运行中" : "已停止"));
                        }
                    });
                }
            }).start();
        }
    }
}
