package org.dshprobe.webview;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.text.method.ScrollingMovementMethod;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.FileReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int MODE_OFFLINE_BG = 0;
    private static final int MODE_PUBLIC_BG = 1;
    private static final int MODE_LOCKSCREEN = 2;
    private static final int MODE_PUBLIC_FG = 3;

    private static final int DECISION_ALLOW = 0;
    private static final int DECISION_SUPPRESS_APP_SCHEME = 1;
    private static final int DECISION_ACCESS_GATE = 2;
    private static final int DECISION_PROMO_OR_CDN_REDIRECT = 3;
    private static final int DECISION_BLOCK = 4;

    private static final int OFFLINE_ROUNDS = 4;
    private static final int PUBLIC_ROUNDS = 8;

    private int maxRounds() { return isPublicMode() ? PUBLIC_ROUNDS : OFFLINE_ROUNDS; }
    private static final int MAX_NAV_TRAIL = 18;
    private static final int MAX_PROMO_LOGS = 8;
    private static final int MAX_BLOCKED_HOSTS = 5;
    private static final int MAX_LOCK_POLLS = 20;
    private static final int MAX_BREADCRUMBS = 18;

    private static final String PREFS_NAME = "dshprobe_state";
    private static final String KEY_RESULT = "result";
    private static final String KEY_RUN_STATE = "pref_run_state";
    private static final String KEY_LAST_STAGE = "pref_last_stage";
    private static final String KEY_INTENTIONAL_BG = "pref_intentional_bg";
    private static final String KEY_CRASH_SUMMARY = "pref_crash_summary";
    private static final String KEY_PREV_PID = "pref_prev_pid";
    private static final String KEY_PREV_STOPPED = "pref_prev_stopped";
    private static final String KEY_PREV_MAX_TRIM = "pref_prev_max_trim";
    private static final String KEY_PREV_LOW_MEM = "pref_prev_low_mem";
    private static final String KEY_PREV_IMPORTANCE = "pref_prev_importance";
    private static final String KEY_PREV_AVAIL_MB = "pref_prev_avail_mb";
    private static final String KEY_PREV_THRESH_MB = "pref_prev_thresh_mb";
    private static final String KEY_PREV_RENDERER_CRASH = "pref_prev_renderer_crash";
    private static final String KEY_LAST_MEM = "pref_last_mem";
    private static final String KEY_BREADCRUMBS = "pref_breadcrumbs";
    private static final String KEY_LAST_NAV_TRAIL = "pref_last_nav_trail";


    private static boolean crashHandlerInstalled = false;

    private static final Set<String> PUBLIC_PAGE_HOSTS = new HashSet<String>(Arrays.asList(
        "www.xiaohongshu.com", "xiaohongshu.com", "m.xiaohongshu.com", "oia.xiaohongshu.com",
        "www.rednote.com", "rednote.com", "m.rednote.com",
        "xhslink.com", "www.xhslink.com", "xhslink.cn", "www.xhslink.cn",
        "xhs.cn", "www.xhs.cn", "app.xhs.cn"
    ));

    private static final Set<String> HANDOFF_BRIDGE_HOSTS = new HashSet<String>(Arrays.asList(
        "oia.xiaohongshu.com", "xhslink.com", "www.xhslink.com",
        "xhslink.cn", "www.xhslink.cn", "xhs.cn", "www.xhs.cn", "app.xhs.cn"
    ));

    private static final Set<String> RESOURCE_HOSTS = new HashSet<String>(Arrays.asList(
        "www.xiaohongshu.com", "xiaohongshu.com", "m.xiaohongshu.com", "oia.xiaohongshu.com",
        "www.rednote.com", "rednote.com", "m.rednote.com",
        "xhslink.com", "www.xhslink.com", "xhslink.cn", "www.xhslink.cn",
        "xhs.cn", "www.xhs.cn", "app.xhs.cn",
        "webapi.rednote.com", "as.rednote.com", "edith.rednote.com",
        "fe-platform-s10.rednotecdn.com", "fe-picasso-s10.rednotecdn.com", "sns-i11.rednotecdn.com",
        "sns-img-qc.xhscdn.com", "edith.xiaohongshu.com", "webapi.xiaohongshu.com",
        "as.xiaohongshu.com", "so.xiaohongshu.com"
    ));

    private static final Set<String> APP_SCHEMES = new HashSet<String>(Arrays.asList(
        "xhsdiscover", "xiaohongshu", "xhs", "rednote", "intent", "market"
    ));

    private static final String[] GATE_HOST_PREFIXES = {
        "login.", "passport.", "account.", "captcha.", "verify.", "sec."
    };

    private static final String[] GATE_PATH_MARKERS = {
        "/login", "/web-login", "/website-login", "/account/login",
        "/captcha", "/verify", "/security", "/shield", "/404/sec_"
    };

    private static final String FIXTURE =
        "<!doctype html><html><head>" +
        "<meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'\">" +
        "<meta name='viewport' content='width=device-width,initial-scale=1'>" +
        "<style>body{margin:8px;font-family:sans-serif}#comments{height:240px;overflow:auto;border:1px solid #ccc;padding:4px}" +
        ".row{height:95px;padding:8px;box-sizing:border-box;border-bottom:1px solid #eee}.reply-item{padding:6px 12px}</style>" +
        "</head><body><h3>本地模拟评论区</h3>" +
        "<div id='comments'><button id='expand'>展开 2 条回复</button><div id='reply'></div>" +
        "<div class='row comment-item'>评论1</div><div class='row comment-item'>评论2</div>" +
        "<div class='row comment-item'>评论3</div><div class='row comment-item'>评论4</div>" +
        "<div class='row comment-item'>评论5</div><div class='row comment-item'>评论6</div>" +
        "</div><script>" +
        "window.count=6;window.batches=0;window.handlerRuns=0;window.pendingMicro=false;" +
        "document.getElementById('expand').onclick=function(){" +
        "if(this.disabled)return;" +
        "var r=document.getElementById('reply');" +
        "for(var i=1;i<=2;i++){var d=document.createElement('div');d.className='reply-item comment-item';d.textContent='回复'+i;r.appendChild(d);}" +
        "this.disabled=true;this.textContent='已展开回复';window.count+=2;};" +
        "document.getElementById('comments').addEventListener('scroll',function(){" +
        "window.handlerRuns++;var box=this;" +
        "if(!window.pendingMicro&&box.scrollTop+box.clientHeight>=box.scrollHeight-220&&window.batches<4){" +
        "window.pendingMicro=true;" +
        "Promise.resolve().then(function(){" +
        "window.pendingMicro=false;" +
        "if(window.batches<4&&box.scrollTop+box.clientHeight>=box.scrollHeight-220){" +
        "window.batches++;var base=(window.batches*4)+3;" +
        "for(var i=0;i<4;i++){var d=document.createElement('div');d.className='row comment-item';d.textContent='评论'+(base+i);box.appendChild(d);}" +
        "window.count+=4;}" +
        "});}});" +
        "</script></body></html>";

    private static final String INIT_PROBE_COUNTERS_JS =
        "if(!window.__pInit){window.__pInit=true;window.__nativeScrolls=0;window.__synthScrolls=0;window.__timers=0;window.__rafs=0;window.__maxTimerLagMs=0;" +
        "window.addEventListener('scroll',function(e){if(e&&e.isTrusted)window.__nativeScrolls++;else window.__synthScrolls++;},true);}";

    private static final String PICK_CONTAINER_JS =
        "var d=document.scrollingElement||document.documentElement;" +
        "var cSelectors='#comments .comment-item,.comment-item,[class*=\"comment-item\"],[class*=\"commentItem\"],.parent-comment';" +
        "var els=Array.prototype.slice.call(document.querySelectorAll('div,section,main')).filter(function(e){" +
        "var s=getComputedStyle(e);return /auto|scroll/.test(s.overflowY)&&e.scrollHeight-e.clientHeight>80&&e.clientHeight>100&&e.getBoundingClientRect().width>100;" +
        "});" +
        "var withComments=els.filter(function(e){return e.querySelector(cSelectors)!==null;});" +
        "var pool=withComments.length?withComments:els;" +
        "pool.sort(function(a,b){return b.clientHeight-a.clientHeight;});" +
        "var c=document.getElementById('comments')||pool[0]||d;";

    private static final String OBSERVE =
        "(function(){" +
        INIT_PROBE_COUNTERS_JS +
        PICK_CONTAINER_JS +
        "var items=document.querySelectorAll(cSelectors);" +
        "var cCount=items.length;" +
        "if(cCount===0){" +
        "var list=document.querySelector('.comments-container,.comment-list,[class*=\"comment-list\"]');" +
        "if(list&&list.children){for(var i=0;i<list.children.length;i++){if(list.children[i].getBoundingClientRect().height>=36)cCount++;}}" +
        "}" +
        "var labels=(document.body?document.body.innerText:'').slice(0,60000);" +
        "var tm=labels.match(/(?:共|查看全部)\\s*(\\d+)\\s*条评论/);" +
        "var gateModal=Array.prototype.slice.call(document.querySelectorAll('.login-container,[class*=\"login-modal\"],[class*=\"captcha\"]')).some(function(el){return el.offsetWidth>60&&el.offsetHeight>60;});" +
        "var gateText=/请先登录|登录后查看|登录即可查看|登录后查看更多|请在小红书App内查看|安全验证|访问受限|滑动验证|图形验证码|异常访问|sign in to view|verify you are human/i.test(labels);" +
        "var appWall=/打开\\s*(?:小红书(?:\\s*App)?|App)\\s*[,，:：]?\\s*查看\\s*(?:全部|更多)?\\s*(?:精彩\\s*)?(?:\\d+\\s*条\\s*)?评论/i.test(labels);" +
        "var sTag=c&&c.tagName?c.tagName:'unknown';" +
        "var docMax=Math.max(0,Math.round(d.scrollHeight-d.clientHeight));" +
        "var visibleNodes=0;for(var j=0;j<items.length;j++){var rect=items[j].getBoundingClientRect();if(rect.width>0&&rect.height>0&&rect.bottom>0&&rect.top<innerHeight&&rect.right>0&&rect.left<innerWidth)visibleNodes++;}" +
        "return {" +
        "ready:document.readyState," +
        "visibility:document.visibilityState," +
        "width:innerWidth,height:innerHeight," +
        "scrollTop:Math.round(c.scrollTop)," +
        "scrollMax:Math.max(0,Math.round(c.scrollHeight-c.clientHeight))," +
        "docScrollTop:Math.round(d.scrollTop)," +
        "docScrollMax:docMax," +
        "bothAtBottom:(c.scrollHeight-c.clientHeight-c.scrollTop<=8)&&(docMax-d.scrollTop<=8)," +
        "viewportCommentNodes:visibleNodes," +
        "commentCount:cCount," +
        "declaredTotal:tm?parseInt(tm[1],10):-1," +
        "expandLabels:(labels.match(/展开\\s*(?:\\d+\\s*条|更多)(?:回复|评论)/g)||[]).length," +
        "fixtureCount:typeof window.count==='number'?window.count:null," +
        "fixtureHandlerRuns:typeof window.handlerRuns==='number'?window.handlerRuns:-1," +
        "nativeScrolls:window.__nativeScrolls||0," +
        "synthScrolls:window.__synthScrolls||0," +
        "timers:window.__timers||0," +
        "rafs:window.__rafs||0," +
        "maxTimerLagMs:window.__maxTimerLagMs||0," +
        "appOnlyCommentWall:appWall," +
        "scrollerTag:sTag," +
        "possibleGate:gateText||gateModal||appWall" +
        "};})()";

    private static final String SCROLL_TEMPLATE =
        "(function(){" +
        INIT_PROBE_COUNTERS_JS +
        "%s" + PICK_CONTAINER_JS +
        "var prevNative=window.__nativeScrolls||0;" +
        "var target=c;var before=c.scrollTop;" +
        "if(c!==d&&(c.scrollTop+c.clientHeight>=c.scrollHeight-8)&&(d.scrollHeight-d.clientHeight>d.scrollTop+8)){target=d;before=d.scrollTop;d.scrollBy(0,%d);}" +
        "else{c.scrollBy(0,%d);if(c!==d&&Math.abs(c.scrollTop-before)<2&&(d.scrollHeight-d.clientHeight>d.scrollTop+8)){target=d;before=d.scrollTop;d.scrollBy(0,%d);}}" +
        "if(typeof requestAnimationFrame==='function'){requestAnimationFrame(function(){window.__rafs=(window.__rafs||0)+1;});}" +
        "var t0=Date.now();" +
        "setTimeout(function(){" +
        "var lag=Math.max(0,Date.now()-t0);" +
        "window.__timers=(window.__timers||0)+1;" +
        "if(lag>(window.__maxTimerLagMs||0))window.__maxTimerLagMs=lag;" +
        "if(%s&&(window.__nativeScrolls||0)===prevNative&&target.scrollTop!==before){" +
        "if(target===d){document.dispatchEvent(new Event('scroll',{bubbles:true}));}else{target.dispatchEvent(new Event('scroll'));}" +
        "}" +
        "},80);" +
        "return true;})()";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final int ink = Color.rgb(47, 76, 60);
    private final int paper = Color.rgb(249, 249, 239);
    private final int sage = Color.rgb(224, 236, 214);

    private LinearLayout root;
    private TextView status;
    private EditText input;
    private WebView view;

    private boolean active;
    private boolean paused;
    private boolean stopped;
    private boolean loaded;
    private boolean intentionalBg;
    private boolean sawLowMemory;
    private int maxTrimLevel;
    private int mode;
    private int generation;
    private int round;
    private int pausedRounds;
    private int lockedRounds;
    private int foregroundRounds;
    private int suppressedAppSchemes;
    private int suppressedPromoRedirects;
    private int blockedSubCount;
    private int lockPollCount;
    private int declaredTotal = -1;
    private boolean appOnlyCommentWall;
    private String lastScrollerTag = "unknown";
    private String currentRunState = "IDLE";
    private String memStartDiag = "none";
    private MemSnap lastMemSample;
    private long lastMemSampleAt;
    private long started;

    private String lastLandingDiag = "none";
    private String lastBlockDiag = "none";
    private String prevCrashDiag = "none";

    private final List<Integer> scrollTrack = new ArrayList<Integer>();
    private final List<Integer> scrollMaxTrack = new ArrayList<Integer>();
    private final List<Integer> docScrollTrack = new ArrayList<Integer>();
    private final List<Integer> docMaxTrack = new ArrayList<Integer>();
    private final List<Integer> viewportNodeTrack = new ArrayList<Integer>();
    private final List<String> bottomTrack = new ArrayList<String>();
    private String lastEvents = "eventCounts=none";
    private final List<Integer> commentTrack = new ArrayList<Integer>();
    private final List<Integer> expandTrack = new ArrayList<Integer>();
    private final List<String> visibilityTrack = new ArrayList<String>();
    private final List<String> navTrail = new ArrayList<String>();
    private final List<String> promoRedirectLogs = new ArrayList<String>();
    private final List<String> breadcrumbs = new ArrayList<String>();
    private final Set<String> blockedSubHosts = new LinkedHashSet<String>();
    private final List<Runnable> pendingTasks = new ArrayList<Runnable>();

    private Runnable pendingLandingCheck;

    private static final class NavDecision {
        final int action;
        final String reason;
        NavDecision(int action, String reason) {
            this.action = action;
            this.reason = reason;
        }
    }

    private static final class MemSnap {
        int pid;
        long rssMB = -1;
        long peakMB = -1;
        long swapMB = -1;
        long nativeMB = -1;
        long javaMB = -1;
        long sysAvailMB = -1;
        long sysThreshMB = -1;
        boolean sysLow;
        int imp = -1;
        int trim = 0;

        String format() {
            return "pid=" + pid +
                ",rssMB=" + rssMB + "(peak=" + peakMB + ",swap=" + swapMB + ")" +
                ",nativeMB=" + nativeMB +
                ",javaMB=" + javaMB +
                ",sysAvailMB=" + sysAvailMB + "(low=" + sysLow + ",thr=" + sysThreshMB + ")" +
                ",imp=" + imp +
                ",trim=" + trim;
        }
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        installCrashHandlerOnce(getApplicationContext());

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(10));
        root.setBackgroundColor(paper);
        getWindow().setStatusBarColor(paper);
        getWindow().setNavigationBarColor(paper);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );

        TextView title = new TextView(this);
        title.setText("小G · 网页实验室");
        title.setTextSize(22);
        title.setTextColor(ink);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("独立验证 v0.6.1 · 不影响 DSH");
        sub.setTextColor(ink);
        sub.setTextSize(12.5f);
        sub.setPadding(0, 0, 0, dp(8));
        root.addView(sub);

        status = new TextView(this);
        status.setTextSize(12f);
        status.setTextColor(ink);
        status.setPadding(dp(12), dp(10), dp(12), dp(10));
        status.setBackground(rounded(Color.WHITE, 14));
        status.setMaxLines(8);
        status.setMovementMethod(new ScrollingMovementMethod());
        root.addView(status);

        input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(13f);
        input.setHint("公开分享链接（无需登录，支持粘贴含链接文本）");
        input.setTextColor(ink);
        input.setHintTextColor(Color.rgb(105, 120, 105));
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setBackground(rounded(Color.WHITE, 12));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, dp(40));
        ip.topMargin = dp(8);
        root.addView(input, ip);

        addPairedButtonRow(
            "1. 本地后台多轮",
            new Runnable() { @Override public void run() { start(MODE_OFFLINE_BG, ""); } },
            "2. 本地锁屏多轮",
            new Runnable() { @Override public void run() { start(MODE_LOCKSCREEN, ""); } },
            40,
            7
        );
        addPairedButtonRow(
            "3. 公开页前台对照",
            new Runnable() { @Override public void run() { start(MODE_PUBLIC_FG, input.getText().toString().trim()); } },
            "4. 公开页后台多轮",
            new Runnable() { @Override public void run() { start(MODE_PUBLIC_BG, input.getText().toString().trim()); } },
            40,
            7
        );
        addPairedButtonRow(
            "停止测试",
            new Runnable() { @Override public void run() { if (active) finishRun("cancelled", "reason=user_cancelled"); } },
            "复制最近结果",
            new Runnable() {
                @Override public void run() {
                    ClipboardManager c = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (c != null) c.setPrimaryClip(ClipData.newPlainText("WebView probe v0.6.1", status.getText()));
                }
            },
            38,
            7
        );

        setContentView(root);
        status.setText(buildStartupStatusText());
    }

    private static synchronized void installCrashHandlerOnce(Context appCtx) {
        if (crashHandlerInstalled || appCtx == null) return;
        crashHandlerInstalled = true;
        final Context ctx = appCtx.getApplicationContext();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    String summary = formatCrashSummary(t, e);
                    ctx.getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit()
                        .putString(KEY_RUN_STATE, "CRASHED_JAVA")
                        .putString(KEY_CRASH_SUMMARY, summary)
                        .putInt(KEY_PREV_PID, Process.myPid())
                        .commit();
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    private static String formatCrashSummary(Thread t, Throwable e) {
        if (e == null) return "unknown_throwable";
        StringBuilder sb = new StringBuilder();
        sb.append(e.getClass().getSimpleName());
        if (t != null && t.getName() != null) sb.append("@").append(sanitizeToken(t.getName(), 24));
        StackTraceElement[] stack = e.getStackTrace();
        int added = 0;
        if (stack != null) {
            for (int i = 0; i < stack.length && added < 4; i++) {
                StackTraceElement el = stack[i];
                String cn = el.getClassName();
                if (cn != null && (cn.startsWith("org.dshprobe.") || cn.startsWith("android.webkit.") || i == 0)) {
                    int dot = cn.lastIndexOf('.');
                    String simple = dot >= 0 ? cn.substring(dot + 1) : cn;
                    sb.append(added == 0 ? " [" : ";")
                        .append(sanitizeToken(simple, 28)).append(".")
                        .append(sanitizeToken(el.getMethodName(), 24)).append(":")
                        .append(el.getLineNumber());
                    added++;
                }
            }
            if (added > 0) sb.append("]");
        }
        return sb.toString();
    }

    private static String sanitizeToken(String s, int maxLen) {
        if (s == null) return "none";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length() && sb.length() < maxLen; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.' || c == '$') {
                sb.append(c);
            }
        }
        return sb.length() == 0 ? "none" : sb.toString();
    }

    private SharedPreferences prefs() {
        return getApplicationContext().getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
    }

    private MemSnap captureMemSnap() {
        MemSnap m = new MemSnap();
        m.pid = Process.myPid();
        m.trim = maxTrimLevel;
        try {
            Runtime rt = Runtime.getRuntime();
            m.javaMB = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
            m.nativeMB = Debug.getNativeHeapAllocatedSize() / (1024L * 1024L);
        } catch (Throwable ignored) { }

        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/status"));
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("VmRSS:")) m.rssMB = parseProcKbToMb(line);
                else if (line.startsWith("VmPeak:")) m.peakMB = parseProcKbToMb(line);
                else if (line.startsWith("VmSwap:")) m.swapMB = parseProcKbToMb(line);
            }
        } catch (Throwable ignored) {
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) { }
            }
        }

        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                m.sysAvailMB = mi.availMem / (1024L * 1024L);
                m.sysThreshMB = mi.threshold / (1024L * 1024L);
                m.sysLow = mi.lowMemory;
            }
            ActivityManager.RunningAppProcessInfo proc = new ActivityManager.RunningAppProcessInfo();
            ActivityManager.getMyMemoryState(proc);
            m.imp = proc.importance;
            if (proc.lastTrimLevel > m.trim) m.trim = proc.lastTrimLevel;
        } catch (Throwable ignored) { }
        return m;
    }

    private static long parseProcKbToMb(String line) {
        int len = line.length();
        long kb = 0;
        boolean found = false;
        for (int i = 0; i < len; i++) {
            char c = line.charAt(i);
            if (c >= '0' && c <= '9') {
                kb = kb * 10L + (c - '0');
                found = true;
            } else if (found) {
                break;
            }
        }
        return found ? (kb / 1024L) : -1L;
    }

    private String buildStartupStatusText() {
        SharedPreferences sp = prefs();
        String savedResult = sp.getString(KEY_RESULT, "尚未测试。Android " + Build.VERSION.RELEASE + "。本程序与 DSH 独立。");
        String runState = sp.getString(KEY_RUN_STATE, "IDLE");
        String lastStage = sp.getString(KEY_LAST_STAGE, "none");
        boolean wasIntentionalBg = sp.getBoolean(KEY_INTENTIONAL_BG, false);
        String crashInfo = sp.getString(KEY_CRASH_SUMMARY, "none");
        boolean prevStopped = sp.getBoolean(KEY_PREV_STOPPED, false);
        int prevTrim = sp.getInt(KEY_PREV_MAX_TRIM, 0);
        boolean prevLowMem = sp.getBoolean(KEY_PREV_LOW_MEM, false);
        int prevImp = sp.getInt(KEY_PREV_IMPORTANCE, -1);
        long prevAvailMB = sp.getLong(KEY_PREV_AVAIL_MB, -1L);
        long prevThreshMB = sp.getLong(KEY_PREV_THRESH_MB, -1L);
        boolean prevRendererCrash = sp.getBoolean(KEY_PREV_RENDERER_CRASH, false);
        String lastMem = sp.getString(KEY_LAST_MEM, "none");
        String lastCrumbs = sp.getString(KEY_BREADCRUMBS, "none");
        String lastTrail = sp.getString(KEY_LAST_NAV_TRAIL, "none");

        String banner = "";
        if ("CRASHED_JAVA".equals(runState)) {
            prevCrashDiag = "JAVA_UNCAUGHT_CRASH:" + crashInfo + " stage=" + lastStage;
            banner = "[上次异常诊断: JAVA_UNCAUGHT_CRASH]\ncrash=" + crashInfo +
                "\nlastStage=" + lastStage + " intentionalBg=" + wasIntentionalBg +
                "\nlastMem=" + lastMem +
                "\nbreadcrumbs=" + lastCrumbs +
                "\nlastNavTrail=" + lastTrail + "\n---\n";
            sp.edit().putString(KEY_RUN_STATE, "IDLE").commit();
        } else if ("RENDERER_GONE".equals(runState)) {
            String cat = prevRendererCrash ? "WEBVIEW_RENDERER_CRASH_REPORTED" : "WEBVIEW_RENDERER_EXIT_NO_CRASH_REPORTED";
            prevCrashDiag = cat + " stage=" + lastStage;
            banner = "[上次异常诊断: " + cat + "]\nlastStage=" + lastStage + " intentionalBg=" + wasIntentionalBg +
                "\nlastMem=" + lastMem +
                "\nbreadcrumbs=" + lastCrumbs + "\n---\n";
            sp.edit().putString(KEY_RUN_STATE, "IDLE").commit();
        } else if ("FOREGROUND_LOADING".equals(runState) || "INTENTIONAL_BG_SWITCH".equals(runState) || "BG_ROUND_RUNNING".equals(runState)) {
            // Android 10 has no authoritative historical process-exit API.
            // Background/trim callbacks are context, never proof of the cause.
            String category = "ABRUPT_EXIT_CAUSE_UNKNOWN";
            boolean memorySignal = prevLowMem || prevTrim == 5 || prevTrim == 10 || prevTrim == 15 ||
                prevTrim >= 40 || (prevAvailMB > 0 && prevThreshMB > 0 && prevAvailMB <= prevThreshMB);
            String evidence = "memoryPressureHint=" + memorySignal + ",lastTrim=" + prevTrim + ",importance=" + prevImp;
            prevCrashDiag = category + "(" + evidence + ",stage=" + lastStage + ")";
            banner = "[上次异常诊断: " + category + "]\n" + evidence +
                "\nlastState=" + runState + " lastStage=" + lastStage +
                "\nintentionalBg=" + wasIntentionalBg + " activityStopped=" + prevStopped +
                "\nlastMem=" + lastMem +
                "\nbreadcrumbs=" + lastCrumbs +
                "\nlastNavTrail=" + lastTrail + "\n---\n";
            sp.edit().putString(KEY_RUN_STATE, "IDLE").commit();
        } else {
            prevCrashDiag = "none";
        }
        return banner + savedResult;
    }

    private void commitCheckpoint(String state, String subStage) {
        currentRunState = state;
        long elapsed = started > 0 ? (SystemClock.elapsedRealtime() - started) : 0L;
        String crumb = "+" + elapsed + "ms:" + subStage;
        if (breadcrumbs.isEmpty() || !crumb.equals(breadcrumbs.get(breadcrumbs.size() - 1))) {
            if (breadcrumbs.size() >= MAX_BREADCRUMBS) breadcrumbs.remove(0);
            breadcrumbs.add(crumb);
        }
        long now = SystemClock.elapsedRealtime();
        if (lastMemSample == null || now - lastMemSampleAt >= 2000L ||
                subStage.startsWith("finish_") || subStage.equals("onLowMemory")) {
            lastMemSample = captureMemSnap();
            lastMemSampleAt = now;
        }
        MemSnap snap = lastMemSample;
        boolean lowFlag = sawLowMemory || snap.sysLow;
        int effTrim = Math.max(maxTrimLevel, snap.trim);
        prefs().edit()
            .putString(KEY_RUN_STATE, state)
            .putString(KEY_LAST_STAGE, "mode=" + modeName() + ",r=" + round + "," + subStage)
            .putBoolean(KEY_INTENTIONAL_BG, intentionalBg)
            .putInt(KEY_PREV_PID, snap.pid)
            .putBoolean(KEY_PREV_STOPPED, stopped)
            .putInt(KEY_PREV_MAX_TRIM, effTrim)
            .putBoolean(KEY_PREV_LOW_MEM, lowFlag)
            .putInt(KEY_PREV_IMPORTANCE, snap.imp)
            .putLong(KEY_PREV_AVAIL_MB, snap.sysAvailMB)
            .putLong(KEY_PREV_THRESH_MB, snap.sysThreshMB)
            .putString(KEY_LAST_MEM, snap.format() + ",sampleAgeMs=" + (now - lastMemSampleAt))
            .putString(KEY_BREADCRUMBS, joinStrings(breadcrumbs, " -> "))
            .putString(KEY_LAST_NAV_TRAIL, joinStrings(navTrail, " | "))
            .commit();
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private android.graphics.drawable.GradientDrawable rounded(int color, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private Button makeActionButton(String name, final Runnable r) {
        Button b = new Button(this);
        b.setText(name);
        b.setAllCaps(false);
        b.setTextColor(ink);
        b.setTextSize(13f);
        b.setBackground(rounded(sage, 12));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { r.run(); }
        });
        return b;
    }

    private void addPairedButtonRow(String leftName, Runnable leftAction, String rightName, Runnable rightAction, int heightDp, int topMarginDp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(heightDp));
        rp.topMargin = dp(topMarginDp);
        row.addView(makeActionButton(leftName, leftAction), new LinearLayout.LayoutParams(0, -1, 1f));
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(dp(8), -1));
        row.addView(makeActionButton(rightName, rightAction), new LinearLayout.LayoutParams(0, -1, 1f));
        root.addView(row, rp);
    }

    @Override
    protected void onStart() {
        super.onStart();
        stopped = false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        paused = false;
        stopped = false;
    }

    @Override
    protected void onPause() {
        super.onPause();
        paused = true;
        if (active) commitCheckpoint(currentRunState, "onPause");
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopped = true;
        if (active) commitCheckpoint(currentRunState, "onStop");
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level > maxTrimLevel) maxTrimLevel = level;
        if (active) commitCheckpoint(currentRunState, "trim_" + level);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        sawLowMemory = true;
        if (active) commitCheckpoint(currentRunState, "onLowMemory");
    }

    private boolean isOfflineMode() {
        return mode == MODE_OFFLINE_BG || mode == MODE_LOCKSCREEN;
    }

    private boolean isPublicMode() {
        return mode == MODE_PUBLIC_BG || mode == MODE_PUBLIC_FG;
    }

    private String modeName() {
        if (mode == MODE_LOCKSCREEN) return "lockscreen";
        if (mode == MODE_PUBLIC_BG) return "public_bg";
        if (mode == MODE_PUBLIC_FG) return "public_fg";
        return "offline";
    }

    private boolean isDeviceLockedOrScreenOff() {
        boolean screenOff = false;
        boolean keyguard = false;
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) screenOff = !pm.isInteractive();
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (km != null) keyguard = km.isKeyguardLocked();
        } catch (Exception ignored) { }
        return screenOff || keyguard;
    }

    private static String extractUrlToken(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        int idx = -1;
        String lower = trimmed.toLowerCase(Locale.US);
        int httpsIdx = lower.indexOf("https://");
        int httpIdx = lower.indexOf("http://");
        if (httpsIdx >= 0 && httpIdx >= 0) idx = Math.min(httpsIdx, httpIdx);
        else idx = Math.max(httpsIdx, httpIdx);
        if (idx < 0) return trimmed;
        int end = idx;
        while (end < trimmed.length()) {
            char ch = trimmed.charAt(end);
            if (ch <= 0x20 || ch >= 0x7f || ch == '"' || ch == '\'' || ch == '<' || ch == '>') break;
            end++;
        }
        String token = trimmed.substring(idx, end);
        while (token.length() > 0) {
            char last = token.charAt(token.length() - 1);
            if (last == ')' || last == ']' || last == ',' || last == ';' || last == '.' || last == '!' || last == '?') {
                token = token.substring(0, token.length() - 1);
            } else {
                break;
            }
        }
        return token;
    }

    private static String safeScheme(Uri u) {
        if (u == null || u.getScheme() == null) return "none";
        String raw = u.getScheme().toLowerCase(Locale.US);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '+' || c == '.' || c == '-') sb.append(c);
        }
        return sb.length() == 0 ? "none" : sb.toString();
    }

    private static String safeHost(Uri u) {
        if (u == null) return "none";
        String h = u.getHost();
        if (h == null || h.length() == 0) return "none";
        return h.toLowerCase(Locale.US);
    }

    private static String safePath(Uri u) {
        if (u == null) return "/";
        String p = u.getPath();
        if (p == null || p.length() == 0) return "/";
        int cut = p.length();
        int s = p.indexOf(';'); if (s >= 0 && s < cut) cut = s;
        int q = p.indexOf('?'); if (q >= 0 && q < cut) cut = q;
        int f = p.indexOf('#'); if (f >= 0 && f < cut) cut = f;
        String clean = p.substring(0, cut);
        if (clean.length() == 0) clean = "/";
        if (clean.length() > 96) clean = clean.substring(0, 96) + "...";
        return clean;
    }

    private static String diagnosticPath(Uri u) {
        String p = safePath(u);
        for (String prefix : new String[]{"/discovery/item/", "/explore/", "/note/", "/o/", "/user/profile/"}) {
            if (p.startsWith(prefix)) return prefix + "[redacted]";
        }
        if ("/".equals(p) || "/explore".equals(p)) return p;
        return "/[redacted]";
    }

    private static String sanitizeUri(Uri u) {
        if (u == null) return "<null>";
        String scheme = safeScheme(u);
        if ("data".equals(scheme)) return "data:text/html";
        String host = safeHost(u);
        int port = u.getPort();
        String portPart = (port != -1 && port != 443 && port != 80) ? (":" + port) : "";
        return scheme + "://" + host + portPart + diagnosticPath(u);
    }

    private static String formatTargetDiag(Uri u, String reason) {
        if (u == null) return "scheme=none host=none path=/ reason=" + reason;
        String scheme = safeScheme(u);
        if ("data".equals(scheme)) return "scheme=data host=none path=text/html reason=" + reason;
        int port = u.getPort();
        String portField = (port != -1 && port != 443 && port != 80) ? (" port=" + port) : "";
        return "scheme=" + scheme + " host=" + safeHost(u) + portField + " path=" + diagnosticPath(u) + " reason=" + reason;
    }

    private static String formatNavRequestDiag(Uri u, WebResourceRequest req, String reason, boolean afterLoaded, int curRound) {
        String base = formatTargetDiag(u, reason);
        if (req == null) return base + " loaded=" + afterLoaded + " round=" + curRound;
        return base + " redir=" + req.isRedirect() + " gest=" + req.hasGesture() + " loaded=" + afterLoaded + " round=" + curRound;
    }

    private static boolean isGateTarget(String host, String cleanPath) {
        for (String prefix : GATE_HOST_PREFIXES) {
            if (host.startsWith(prefix)) return true;
        }
        String lowerPath = cleanPath.toLowerCase(Locale.US);
        for (String marker : GATE_PATH_MARKERS) {
            if (lowerPath.contains(marker)) return true;
        }
        return false;
    }

    private static NavDecision classifyNavigation(Uri u, boolean offlineMode) {
        if (offlineMode) {
            if (u != null && "data".equalsIgnoreCase(u.getScheme())) {
                return new NavDecision(DECISION_ALLOW, "offline_data_doc");
            }
            return new NavDecision(DECISION_BLOCK, "local_mode_disallow_external");
        }
        if (u == null || u.getScheme() == null) {
            return new NavDecision(DECISION_BLOCK, "empty_or_invalid_uri");
        }
        String scheme = safeScheme(u);
        if (APP_SCHEMES.contains(scheme)) {
            return new NavDecision(DECISION_SUPPRESS_APP_SCHEME, "app_wakeup_scheme_suppressed");
        }
        if (!"https".equals(scheme)) {
            return new NavDecision(DECISION_BLOCK, "non_https_scheme:" + scheme);
        }
        if (u.getUserInfo() != null) {
            return new NavDecision(DECISION_BLOCK, "userinfo_forbidden");
        }
        int port = u.getPort();
        if (port != -1 && port != 443) {
            return new NavDecision(DECISION_BLOCK, "non_443_port:" + port);
        }
        String host = safeHost(u);
        String path = safePath(u);
        if (isGateTarget(host, path)) {
            return new NavDecision(DECISION_ACCESS_GATE, "login_or_verify_redirect");
        }
        if ("sem.xhscdn.com".equals(host) || "dl.xiaohongshu.com".equals(host)) {
            return new NavDecision(DECISION_PROMO_OR_CDN_REDIRECT, "sem_or_app_download_host");
        }
        if (host.endsWith(".xhscdn.com") || host.endsWith(".rednotecdn.com")) {
            return new NavDecision(DECISION_PROMO_OR_CDN_REDIRECT, "cdn_host_mainframe_redirect");
        }
        if (path.toLowerCase(Locale.US).endsWith(".apk")) {
            return new NavDecision(DECISION_PROMO_OR_CDN_REDIRECT, "apk_download_path");
        }
        if (PUBLIC_PAGE_HOSTS.contains(host)) {
            return new NavDecision(DECISION_ALLOW, "allowed_public_web_host");
        }
        if (host.endsWith(".xiaohongshu.com") || host.endsWith(".rednote.com")) {
            return new NavDecision(DECISION_BLOCK, "unlisted_xhs_subdomain");
        }
        return new NavDecision(DECISION_BLOCK, "untrusted_external_host");
    }

    private static boolean isAllowedResource(Uri u) {
        if (u == null || !"https".equalsIgnoreCase(u.getScheme()) || u.getUserInfo() != null) return false;
        int port = u.getPort();
        if (port != -1 && port != 443) return false;
        String h = safeHost(u);
        return RESOURCE_HOSTS.contains(h) || h.endsWith(".xhscdn.com") || h.endsWith(".rednotecdn.com");
    }

    private static boolean isNoteDetailPath(Uri u) {
        if (u == null || !"https".equalsIgnoreCase(u.getScheme())) return false;
        if (!PUBLIC_PAGE_HOSTS.contains(safeHost(u))) return false;
        String p = safePath(u);
        if (p.startsWith("/explore/") && p.length() >= "/explore/".length() + 4) return true;
        if (p.startsWith("/discovery/item/") && p.length() >= "/discovery/item/".length() + 4) return true;
        if (p.startsWith("/note/") && p.length() >= "/note/".length() + 4) return true;
        if (p.startsWith("/user/profile/")) {
            String rest = p.substring("/user/profile/".length());
            int slash = rest.indexOf('/');
            return slash > 0 && slash + 5 <= rest.length();
        }
        return false;
    }

    private static boolean isGateLandingPath(Uri u) {
        String p = safePath(u).toLowerCase(Locale.US);
        return "/explore".equals(p) || "/explore/".equals(p) || p.startsWith("/404") || isGateTarget(safeHost(u), p);
    }

    private WebResourceResponse blockedResponse() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private void recordTrail(String stage, Uri u, String reason) {
        String entry = stage + "(" + sanitizeUri(u) + " -> " + reason + ")";
        if (!navTrail.isEmpty() && entry.equals(navTrail.get(navTrail.size() - 1))) return;
        if (navTrail.size() >= MAX_NAV_TRAIL) navTrail.remove(0);
        navTrail.add(entry);
        if (active && (stage.endsWith("Main") || "pageStart".equals(stage) || "pageDone".equals(stage))) {
            prefs().edit().putString(KEY_LAST_NAV_TRAIL, joinStrings(navTrail, " | ")).commit();
        }
    }

    private void recordPromoDiag(String diag) {
        if (promoRedirectLogs.size() < MAX_PROMO_LOGS) promoRedirectLogs.add(diag);
    }

    private void postDelayedTracked(Runnable r, long delayMs) {
        pendingTasks.add(r);
        main.postDelayed(r, delayMs);
    }

    private void cancelPendingLandingCheck() {
        if (pendingLandingCheck != null) {
            main.removeCallbacks(pendingLandingCheck);
            pendingTasks.remove(pendingLandingCheck);
            pendingLandingCheck = null;
        }
    }

    private void cancelAllPendingTasks() {
        cancelPendingLandingCheck();
        for (int i = 0; i < pendingTasks.size(); i++) {
            main.removeCallbacks(pendingTasks.get(i));
        }
        pendingTasks.clear();
    }

    private void scheduleFinish(final int g, final String code, final String details) {
        main.post(new Runnable() {
            @Override public void run() {
                if (active && g == generation) finishRun(code, details);
            }
        });
    }

    private void start(int targetMode, String rawInput) {
        if (active) {
            status.setText("测试正在运行，等待完成或点击“停止测试”。");
            return;
        }
        final boolean targetPublic = (targetMode == MODE_PUBLIC_BG || targetMode == MODE_PUBLIC_FG);
        String url = targetPublic ? extractUrlToken(rawInput) : "";
        Uri parsed = targetPublic ? Uri.parse(url) : null;
        if (targetPublic) {
            NavDecision initDecision = classifyNavigation(parsed, false);
            if (initDecision.action != DECISION_ALLOW) {
                status.setText("输入链接被拦截（未发起请求）：\n" + formatTargetDiag(parsed, initDecision.reason));
                return;
            }
        }

        mode = targetMode;
        final boolean offlineRun = isOfflineMode();
        active = true;
        loaded = false;
        intentionalBg = false;
        sawLowMemory = false;
        maxTrimLevel = 0;
        round = 0;
        pausedRounds = 0;
        lockedRounds = 0;
        foregroundRounds = 0;
        suppressedAppSchemes = 0;
        suppressedPromoRedirects = 0;
        blockedSubCount = 0;
        lockPollCount = 0;
        declaredTotal = -1;
        appOnlyCommentWall = false;
        lastScrollerTag = "unknown";
        lastLandingDiag = "none";
        lastBlockDiag = "none";
        scrollTrack.clear();
        scrollMaxTrack.clear();
        docScrollTrack.clear();
        docMaxTrack.clear();
        viewportNodeTrack.clear();
        bottomTrack.clear();
        lastEvents = "eventCounts=none";
        commentTrack.clear();
        expandTrack.clear();
        visibilityTrack.clear();
        navTrail.clear();
        promoRedirectLogs.clear();
        breadcrumbs.clear();
        blockedSubHosts.clear();
        cancelAllPendingTasks();

        started = SystemClock.elapsedRealtime();
        final int g = ++generation;
        lastMemSample = captureMemSnap();
        lastMemSampleAt = SystemClock.elapsedRealtime();
        memStartDiag = lastMemSample.format();
        if (targetPublic) recordTrail("init", parsed, "input_accepted");

        String initMsg;
        if (targetMode == MODE_LOCKSCREEN) {
            initMsg = "锁屏测试启动中：即将加载本地页面...";
        } else if (targetMode == MODE_PUBLIC_FG) {
            initMsg = "公开页前台对照测试运行中：请保持当前界面在前台亮屏，等待 8 轮自动滚动完成...";
        } else {
            initMsg = "测试启动；切后台执行多轮验证后回本应用查看结果。";
        }
        status.setText(initMsg);
        prefs().edit().putBoolean(KEY_PREV_RENDERER_CRASH, false).commit();
        commitCheckpoint("FOREGROUND_LOADING", "init");
        prefs().edit().putString(KEY_RESULT, "测试尚未完成（若进程被系统回收或异常终止，重启后将显示已记录的状态与微阶段诊断）").apply();

        try {
            view = new WebView(this);
            if (targetMode == MODE_PUBLIC_FG) view.setKeepScreenOn(true);
            root.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            WebSettings s = view.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(!offlineRun);
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSafeBrowsingEnabled(true);
            s.setGeolocationEnabled(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setSupportMultipleWindows(false);
            s.setBlockNetworkLoads(offlineRun);
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);

            view.setDownloadListener(new DownloadListener() {
                @Override public void onDownloadStart(String u, String ua, String cd, String mime, long len) {
                    if (!active || g != generation) return;
                    Uri dlUri = u != null ? Uri.parse(u) : null;
                    String diag = formatTargetDiag(dlUri, "download_blocked mime=" + (mime == null ? "none" : sanitizeToken(mime, 32)));
                    suppressedPromoRedirects++;
                    recordTrail("downloadBlocked", dlUri, mime == null ? "download" : sanitizeToken(mime, 32));
                    recordPromoDiag(diag);
                }
            });

            view.setWebChromeClient(new WebChromeClient() {
                @Override public void onPermissionRequest(PermissionRequest p) { p.deny(); }
            });

            view.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                    if (!active || g != generation) return true;
                    Uri u = req.getUrl();
                    boolean isMain = req.isForMainFrame();
                    NavDecision d = classifyNavigation(u, offlineRun);
                    recordTrail(isMain ? "overrideMain" : "overrideSub", u, d.reason);

                    if (d.action == DECISION_ALLOW) {
                        if (isMain && loaded) {
                            if (isGateLandingPath(u)) {
                                String gateDiag = formatNavRequestDiag(u, req, "post_note_gate_landing", true, round);
                                lastBlockDiag = gateDiag;
                                scheduleFinish(g, "access_gate", gateDiag);
                                return true;
                            }
                            if (!req.hasGesture() && HANDOFF_BRIDGE_HOSTS.contains(safeHost(u))) {
                                suppressedPromoRedirects++;
                                String diag = formatNavRequestDiag(u, req, "post_note_handoff_bridge_blocked", true, round);
                                recordPromoDiag(diag);
                                scheduleFinish(g, "handoff_redirect_blocked", diag);
                                return true;
                            }
                        }
                        return false;
                    }
                    if (d.action == DECISION_SUPPRESS_APP_SCHEME) {
                        suppressedAppSchemes++;
                        return true;
                    }
                    if (!isMain) return true;

                    String diag = formatNavRequestDiag(u, req, d.reason, loaded, round);
                    if (d.action == DECISION_ACCESS_GATE) {
                        lastBlockDiag = diag;
                        scheduleFinish(g, "access_gate", diag);
                        return true;
                    }
                    if (d.action == DECISION_PROMO_OR_CDN_REDIRECT) {
                        suppressedPromoRedirects++;
                        recordPromoDiag(diag);
                        lastBlockDiag = diag;
                        scheduleFinish(g, "promo_redirect_blocked", diag);
                        return true;
                    }
                    lastBlockDiag = diag;
                    scheduleFinish(g, "navigation_blocked", diag);
                    return true;
                }

                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                    final Uri u = req.getUrl();
                    final boolean isMain = req.isForMainFrame();
                    if (offlineRun) {
                        if (u != null && "data".equalsIgnoreCase(u.getScheme()) && isMain) return null;
                        if (isMain) {
                            final String diag = formatTargetDiag(u, "local_mode_disallow_external");
                            main.post(new Runnable() {
                                @Override public void run() {
                                    if (active && g == generation) lastBlockDiag = diag;
                                }
                            });
                        }
                        return blockedResponse();
                    }
                    if (isMain) {
                        final NavDecision d = classifyNavigation(u, false);
                        if (d.action != DECISION_ALLOW) {
                            final String diag = formatNavRequestDiag(u, req, d.reason, false, 0);
                            main.post(new Runnable() {
                                @Override public void run() {
                                    if (!active || g != generation) return;
                                    recordTrail("fetchMain", u, d.reason);
                                    if (d.action == DECISION_SUPPRESS_APP_SCHEME) {
                                        suppressedAppSchemes++;
                                        return;
                                    }
                                    if (d.action == DECISION_ACCESS_GATE) {
                                        lastBlockDiag = diag;
                                        finishRun("access_gate", diag);
                                        return;
                                    }
                                    if (d.action == DECISION_PROMO_OR_CDN_REDIRECT) {
                                        suppressedPromoRedirects++;
                                        recordPromoDiag(diag);
                                        lastBlockDiag = diag;
                                        finishRun("promo_redirect_blocked", diag);
                                        return;
                                    }
                                    lastBlockDiag = diag;
                                    finishRun("local_policy_block", diag);
                                }
                            });
                            return blockedResponse();
                        }
                        return null;
                    }
                    if (!isAllowedResource(u)) {
                        final String subHost = safeHost(u);
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (!active || g != generation) return;
                                blockedSubCount++;
                                if (blockedSubHosts.size() < MAX_BLOCKED_HOSTS) blockedSubHosts.add(subHost);
                            }
                        });
                        return blockedResponse();
                    }
                    return null;
                }

                @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap favicon) {
                    if (!active || g != generation || offlineRun) return;
                    Uri addr = Uri.parse(u);
                    cancelPendingLandingCheck();
                    NavDecision d = classifyNavigation(addr, false);
                    recordTrail("pageStart", addr, d.reason);
                    commitCheckpoint(currentRunState, "pageStart_" + safeHost(addr));
                    if (d.action == DECISION_ACCESS_GATE) {
                        scheduleFinish(g, "access_gate", formatTargetDiag(addr, d.reason));
                    } else if (d.action == DECISION_PROMO_OR_CDN_REDIRECT) {
                        String diag = formatTargetDiag(addr, d.reason);
                        suppressedPromoRedirects++;
                        recordPromoDiag(diag);
                        scheduleFinish(g, "promo_redirect_blocked", diag);
                    } else if (d.action == DECISION_BLOCK) {
                        scheduleFinish(g, "navigation_blocked", formatTargetDiag(addr, d.reason));
                    }
                }

                @Override public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
                    h.cancel();
                    if (active && g == generation) {
                        Uri u = e != null && e.getUrl() != null ? Uri.parse(e.getUrl()) : null;
                        scheduleFinish(g, "ssl_error", formatTargetDiag(u, "tls_validation_failed"));
                    }
                }

                @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError e) {
                    if (req.isForMainFrame() && active && g == generation) {
                        scheduleFinish(g, "load_error", formatTargetDiag(req.getUrl(), "webview_error_" + e.getErrorCode()));
                    }
                }

                @Override public void onReceivedHttpError(WebView v, WebResourceRequest req, WebResourceResponse e) {
                    if (req.isForMainFrame() && active && g == generation && e.getStatusCode() >= 400) {
                        Uri u = req.getUrl();
                        recordTrail("httpErr", u, "status_" + e.getStatusCode());
                        String code = offlineRun ? "offline_http_error" : "http_error";
                        scheduleFinish(g, code, formatTargetDiag(u, "http_status_" + e.getStatusCode()));
                    }
                }

                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                    boolean didCrash = d != null && d.didCrash();
                    int prio = d != null ? d.rendererPriorityAtExit() : -1;
                    try {
                        if (v != null) {
                            if (v.getParent() instanceof ViewGroup) {
                                ((ViewGroup) v.getParent()).removeView(v);
                            }
                        }
                    } catch (Throwable ignored) { }
                    if (view == v) view = null;
                    if (active && g == generation) {
                        String detail = "reason=webview_renderer_exited didCrash=" + didCrash + " priority=" + prio;
                        prefs().edit().putBoolean(KEY_PREV_RENDERER_CRASH, didCrash).commit();
                        commitCheckpoint("RENDERER_GONE", "renderer_gone_crash_" + didCrash);
                        finishRun("renderer_gone", detail);
                    }
                    final WebView dead = v;
                    if (dead != null) {
                        main.post(new Runnable() {
                            @Override public void run() {
                                try { dead.destroy(); } catch (Throwable ignored) { }
                            }
                        });
                    }
                    return true;
                }

                @Override public void onPageFinished(WebView v, String u) {
                    if (!active || g != generation || loaded) return;
                    if (offlineRun) {
                        loaded = true;
                        commitCheckpoint("FOREGROUND_LOADING", "offline_page_done");
                        postDelayedTracked(new Runnable() {
                            @Override public void run() { observeInitial(g); }
                        }, 600);
                        return;
                    }
                    final Uri address = Uri.parse(u);
                    NavDecision d = classifyNavigation(address, false);
                    lastLandingDiag = formatTargetDiag(address, d.reason);
                    recordTrail("pageDone", address, d.reason);
                    commitCheckpoint(currentRunState, "pageDone_" + safeHost(address));
                    if (d.action == DECISION_ACCESS_GATE) {
                        scheduleFinish(g, "access_gate", lastLandingDiag);
                        return;
                    }
                    if (d.action == DECISION_PROMO_OR_CDN_REDIRECT) {
                        suppressedPromoRedirects++;
                        recordPromoDiag(lastLandingDiag);
                        scheduleFinish(g, "promo_redirect_blocked", lastLandingDiag);
                        return;
                    }
                    if (d.action != DECISION_ALLOW) {
                        scheduleFinish(g, "navigation_blocked", lastLandingDiag);
                        return;
                    }
                    if (isNoteDetailPath(address)) {
                        cancelPendingLandingCheck();
                        loaded = true;
                        commitCheckpoint("FOREGROUND_LOADING", "note_detail_loaded");
                        postDelayedTracked(new Runnable() {
                            @Override public void run() { observeInitial(g); }
                        }, 800);
                        return;
                    }
                    scheduleLandingFallback(g, address);
                }
            });

            final long timeoutMs = targetMode == MODE_LOCKSCREEN ? 60000L : 50000L;
            postDelayedTracked(new Runnable() {
                @Override public void run() {
                    if (active && g == generation) finishRun("timeout", "reason=timed_out_after_" + (timeoutMs / 1000) + "s");
                }
            }, timeoutMs);

            if (offlineRun) {
                view.loadData(Base64.encodeToString(FIXTURE.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP), "text/html", "base64");
            } else {
                view.loadUrl(url);
            }
        } catch (Throwable e) {
            scheduleFinish(g, "startup_error", "reason=" + e.getClass().getSimpleName());
        }
    }

    private void evalJsSafe(final int g, String js, final android.webkit.ValueCallback<String> cb) {
        final WebView w = this.view;
        if (!active || g != generation || w == null) return;
        try {
            w.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
                @Override public void onReceiveValue(String value) {
                    if (!active || g != generation) return;
                    cb.onReceiveValue(value);
                }
            });
        } catch (Throwable t) {
            scheduleFinish(g, "js_eval_error", "err=" + t.getClass().getSimpleName());
        }
    }

    private void scheduleLandingFallback(final int g, final Uri landingUri) {
        cancelPendingLandingCheck();
        pendingLandingCheck = new Runnable() {
            @Override public void run() {
                if (!active || g != generation || loaded) return;
                evalJsSafe(g, OBSERVE, new android.webkit.ValueCallback<String>() {
                    @Override public void onReceiveValue(String r) {
                        if (!active || g != generation || loaded) return;
                        boolean domGate = false;
                        try {
                            domGate = new JSONObject(r).optBoolean("possibleGate");
                        } catch (Exception ignored) { }
                        if (domGate || isGateLandingPath(landingUri)) {
                            finishRun("access_gate", formatTargetDiag(landingUri, "landing_redirected_to_gate_or_explore"));
                        } else if (suppressedAppSchemes > 0) {
                            finishRun("app_scheme_only_landing", formatTargetDiag(landingUri, "only_app_wakeup_after_landing"));
                        } else {
                            finishRun("non_note_landing", formatTargetDiag(landingUri, "did_not_reach_note_detail"));
                        }
                    }
                });
            }
        };
        postDelayedTracked(pendingLandingCheck, 4500);
    }

    private void observeInitial(final int g) {
        if (!active || g != generation) return;
        commitCheckpoint("FOREGROUND_LOADING", "r0_obs_call");
        evalJsSafe(g, OBSERVE, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String result) {
                if (!active || g != generation) return;
                try {
                    JSONObject o = new JSONObject(result);
                    if (o.optBoolean("appOnlyCommentWall")) appOnlyCommentWall = true;
                    if (isPublicMode() && o.optBoolean("possibleGate")) {
                        finishRun("access_gate", "gateAtRound=0\n" + formatTargetDiag(safeCurrentUri(), "dom_login_or_verify_gate"));
                        return;
                    }
                    scrollTrack.add(o.optInt("scrollTop"));
                    scrollMaxTrack.add(o.optInt("scrollMax"));
                    recordScrollDiagnostics(o);
                    commentTrack.add(effectiveCommentCount(o));
                    expandTrack.add(o.optInt("expandLabels"));
                    visibilityTrack.add(o.optString("visibility", "unknown"));
                    lastScrollerTag = o.optString("scrollerTag", "unknown");
                    if (o.optInt("declaredTotal", -1) >= 0) declaredTotal = o.optInt("declaredTotal");
                    commitCheckpoint("FOREGROUND_LOADING", "r0_obs_ok");
                } catch (Exception e) {
                    finishRun("no_dom", "reason=initial_observe_failed");
                    return;
                }

                if (mode == MODE_LOCKSCREEN) {
                    String tip = "锁屏测试已就绪：请在 10 秒内按电源键锁屏，保持约 20 秒后再解锁查看报告。";
                    status.setText(tip);
                    commitCheckpoint("BG_ROUND_RUNNING", "lockscreen_waiting");
                    prefs().edit().putString(KEY_RESULT, tip).apply();
                    pollForLockscreen(g);
                } else if (mode == MODE_PUBLIC_FG) {
                    intentionalBg = false;
                    commitCheckpoint("FOREGROUND_LOADING", "fg_control_stay_visible");
                    postDelayedTracked(new Runnable() {
                        @Override public void run() { runNextRound(g); }
                    }, 1500);
                } else {
                    intentionalBg = true;
                    commitCheckpoint("INTENTIONAL_BG_SWITCH", "bg_pre_moveToBack");
                    try {
                        Toast.makeText(MainActivity.this, "小G实验室：已正常切至后台测试（非闪退），完成后回应用查看报告", Toast.LENGTH_SHORT).show();
                    } catch (Throwable ignored) { }
                    if (!moveTaskToBack(true)) {
                        intentionalBg = false;
                        finishRun("background_failed", "reason=move_task_to_back_returned_false");
                        return;
                    }
                    commitCheckpoint("BG_ROUND_RUNNING", "bg_post_moveToBack");
                    postDelayedTracked(new Runnable() {
                        @Override public void run() {
                            if (active && g == generation) commitCheckpoint("BG_ROUND_RUNNING", "bg_hb_1100ms");
                        }
                    }, 1100);
                    postDelayedTracked(new Runnable() {
                        @Override public void run() { runNextRound(g); }
                    }, 2200);
                }
            }
        });
    }

    private void pollForLockscreen(final int g) {
        if (!active || g != generation) return;
        if (isDeviceLockedOrScreenOff()) {
            commitCheckpoint("BG_ROUND_RUNNING", "lockscreen_detected");
            postDelayedTracked(new Runnable() {
                @Override public void run() { runNextRound(g); }
            }, 1500);
            return;
        }
        lockPollCount++;
        if (lockPollCount >= MAX_LOCK_POLLS) {
            finishRun("lockscreen_not_detected", "reason=no_screen_off_or_keyguard_within_10s");
            return;
        }
        postDelayedTracked(new Runnable() {
            @Override public void run() { pollForLockscreen(g); }
        }, 500);
    }

    private void runNextRound(final int g) {
        if (!active || g != generation) return;
        if (round >= maxRounds()) {
            concludeRounds(null);
            return;
        }
        final int nextR = round + 1;
        String activeState = mode == MODE_PUBLIC_FG ? "FOREGROUND_LOADING" : "BG_ROUND_RUNNING";
        commitCheckpoint(activeState, "r" + nextR + "_wakeup");

        if (isPublicMode()) {
            Uri cur = safeCurrentUri();
            NavDecision d = classifyNavigation(cur, false);
            if (d.action != DECISION_ALLOW || !isNoteDetailPath(cur)) {
                finishRun(d.action == DECISION_ACCESS_GATE ? "access_gate" : "navigation_blocked", formatTargetDiag(cur, "pre_scroll_navigation_check"));
                return;
            }
            commitCheckpoint(activeState, "r" + nextR + "_pre_obs_call");
            evalJsSafe(g, OBSERVE, new android.webkit.ValueCallback<String>() {
                @Override public void onReceiveValue(String result) {
                    if (!active || g != generation) return;
                    try {
                        JSONObject o = new JSONObject(result);
                        commitCheckpoint(mode == MODE_PUBLIC_FG ? "FOREGROUND_LOADING" : "BG_ROUND_RUNNING", "r" + nextR + "_pre_obs_ok");
                        if (o.optBoolean("appOnlyCommentWall")) appOnlyCommentWall = true;
                        if (o.optBoolean("possibleGate")) {
                            finishRun("access_gate", "gateAtRound=" + nextR + "\nreason=dom_gate_before_scroll");
                            return;
                        }
                        performRound(g);
                    } catch (Exception e) {
                        finishRun("no_dom", "reason=pre_scroll_observe_failed");
                    }
                }
            });
            return;
        }
        performRound(g);
    }

    private void performRound(final int g) {
        if (!active || g != generation) return;
        round++;
        final boolean stepPaused = paused;
        final boolean stepLocked = isDeviceLockedOrScreenOff();
        final String activeState = mode == MODE_PUBLIC_FG ? "FOREGROUND_LOADING" : "BG_ROUND_RUNNING";

        String preAction = "";
        int px = isOfflineMode() ? 360 : 520;
        if (isOfflineMode() && round == 1) {
            preAction = "var b=document.getElementById('expand');if(b&&!b.disabled)b.click();";
        }
        String scrollJs = String.format(Locale.US, SCROLL_TEMPLATE, preAction, px, px, px, isOfflineMode() ? "true" : "false");
        final long waitMs = 2400L;

        commitCheckpoint(activeState, "r" + round + "_scroll_call");
        evalJsSafe(g, scrollJs, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String r) {
                if (!active || g != generation) return;
                commitCheckpoint(activeState, "r" + round + "_scroll_ok");
                postDelayedTracked(new Runnable() {
                    @Override public void run() { observeRound(g, stepPaused, stepLocked); }
                }, waitMs);
            }
        });
    }

    private void observeRound(final int g, final boolean stepPaused, final boolean stepLocked) {
        if (!active || g != generation) return;
        final String activeState = mode == MODE_PUBLIC_FG ? "FOREGROUND_LOADING" : "BG_ROUND_RUNNING";
        commitCheckpoint(activeState, "r" + round + "_post_obs_call");
        evalJsSafe(g, OBSERVE, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String r) {
                if (!active || g != generation) return;
                JSONObject lastObs;
                try {
                    lastObs = new JSONObject(r);
                    String vis = lastObs.optString("visibility", "unknown");
                    scrollTrack.add(lastObs.optInt("scrollTop"));
                    scrollMaxTrack.add(lastObs.optInt("scrollMax"));
                    recordScrollDiagnostics(lastObs);
                    commentTrack.add(effectiveCommentCount(lastObs));
                    expandTrack.add(lastObs.optInt("expandLabels"));
                    visibilityTrack.add(vis);
                    lastScrollerTag = lastObs.optString("scrollerTag", lastScrollerTag);
                    if (lastObs.optBoolean("appOnlyCommentWall")) appOnlyCommentWall = true;
                    if (lastObs.optInt("declaredTotal", -1) >= 0) declaredTotal = lastObs.optInt("declaredTotal");

                    if (stepPaused && paused && "hidden".equals(vis)) pausedRounds++;
                    if (stepLocked && isDeviceLockedOrScreenOff() && "hidden".equals(vis)) lockedRounds++;
                    if (!stepPaused && !paused && "visible".equals(vis)) foregroundRounds++;

                    commitCheckpoint(activeState, "r" + round + "_post_obs_ok");
                    String progress = "进行中 mode=" + modeName() + " round=" + round + "/" + maxRounds() +
                        " scrollTrack=" + joinInts(scrollTrack) +
                        " commentTrack=" + joinInts(commentTrack);
                    if (mode == MODE_PUBLIC_FG) status.setText(progress);
                    prefs().edit().putString(KEY_RESULT, progress).apply();

                    if (isPublicMode()) {
                        Uri cur = safeCurrentUri();
                        NavDecision d = classifyNavigation(cur, false);
                        if (d.action == DECISION_ACCESS_GATE || lastObs.optBoolean("possibleGate") || (cur != null && isGateLandingPath(cur))) {
                            finishRun("access_gate", "gateAtRound=" + round + "\n" + formatEventSummary(lastObs) + "\n" + formatTargetDiag(cur, "dom_or_url_gate_during_scroll"));
                            return;
                        }
                    }

                    if (round >= maxRounds()) {
                        concludeRounds(lastObs);
                    } else {
                        runNextRound(g);
                    }
                } catch (Exception e) {
                    finishRun("no_dom", "reason=round_" + round + "_observe_failed");
                }
            }
        });
    }

    private void recordScrollDiagnostics(JSONObject o) {
        docScrollTrack.add(o.optInt("docScrollTop", -1));
        docMaxTrack.add(o.optInt("docScrollMax", -1));
        viewportNodeTrack.add(o.optInt("viewportCommentNodes", -1));
        bottomTrack.add(o.optBoolean("bothAtBottom") ? "Y" : "N");
        lastEvents = formatEventSummary(o);
    }

    private String formatEventSummary(JSONObject o) {
        if (o == null) return "eventCounts=none";
        return "eventCounts=nativeScroll:" + o.optInt("nativeScrolls", -1) +
            ",synthScroll:" + o.optInt("synthScrolls", -1) +
            ",timer:" + o.optInt("timers", -1) +
            ",raf:" + o.optInt("rafs", -1) +
            ",maxTimerLagMs:" + o.optInt("maxTimerLagMs", -1) +
            ",fixtureHandler:" + o.optInt("fixtureHandlerRuns", -1);
    }

    private void concludeRounds(JSONObject lastObs) {
        int sInit = scrollTrack.isEmpty() ? 0 : scrollTrack.get(0);
        int sFinal = scrollTrack.isEmpty() ? 0 : scrollTrack.get(scrollTrack.size() - 1);
        int sMax = maxInt(scrollTrack);
        boolean scrollMoved = sMax > sInit;

        int cInit = commentTrack.isEmpty() ? 0 : commentTrack.get(0);
        int cFinal = commentTrack.isEmpty() ? 0 : commentTrack.get(commentTrack.size() - 1);
        int cMax = maxInt(commentTrack);
        int cDelta = cMax - cInit;

        String code;
        if (mode == MODE_OFFLINE_BG) {
            code = (pausedRounds == maxRounds() && scrollMoved && cInit == 6 && cFinal == 24) ? "offline_background_pass" : "offline_inconclusive";
        } else if (mode == MODE_LOCKSCREEN) {
            if (lockedRounds == maxRounds() && scrollMoved && cInit == 6 && cFinal == 24) code = "lockscreen_background_pass";
            else if (lockedRounds > 0 && (scrollMoved || cDelta > 0)) code = "lockscreen_partial";
            else code = "lockscreen_inconclusive";
        } else if (mode == MODE_PUBLIC_FG) {
            if (foregroundRounds < maxRounds()) code = "public_foreground_interrupted";
            else if (scrollMoved && cDelta > 0) code = "public_foreground_comment_nodes_increased";
            else code = "public_foreground_dom_observed";
        } else {
            if (pausedRounds == 0) code = "public_foreground_only";
            else if (pausedRounds < maxRounds()) code = "public_background_interrupted";
            else if (scrollMoved && cDelta > 0) code = "public_background_comment_nodes_increased";
            else code = "public_background_dom_observed";
        }

        String summary = "scrollInitial=" + sInit + " scrollFinal=" + sFinal + " scrollMax=" + sMax + " scrollMoved=" + scrollMoved +
            "\ncommentInitial=" + cInit + " commentFinal=" + cFinal + " commentMax=" + cMax + " commentDelta=" + (cDelta >= 0 ? "+" + cDelta : String.valueOf(cDelta)) +
            "\ndeclaredTotal=" + declaredTotal +
            "\nscrollerTag=" + lastScrollerTag +
            "\nappOnlyCommentWall=" + appOnlyCommentWall +
            "\n" + formatEventSummary(lastObs);
        finishRun(code, summary);
    }

    private Uri safeCurrentUri() {
        try {
            if (view != null && view.getUrl() != null) return Uri.parse(view.getUrl());
        } catch (Exception ignored) { }
        return null;
    }

    private int effectiveCommentCount(JSONObject o) {
        int domCount = o.optInt("commentCount", 0);
        if (isOfflineMode() && !o.isNull("fixtureCount")) {
            int fc = o.optInt("fixtureCount", 0);
            return Math.max(domCount, fc);
        }
        return domCount;
    }

    private static int maxInt(List<Integer> list) {
        int m = 0;
        for (int i = 0; i < list.size(); i++) {
            int v = list.get(i);
            if (i == 0 || v > m) m = v;
        }
        return m;
    }

    private static String joinInts(List<Integer> list) {
        if (list.isEmpty()) return "none";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append("->");
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    private static String joinStrings(List<String> list, String sep) {
        if (list.isEmpty()) return "none";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    private void finishRun(String code, String details) {
        if (!active) return;
        active = false;
        generation++;
        cancelAllPendingTasks();

        String memEndDiag = captureMemSnap().format();
        commitCheckpoint("renderer_gone".equals(code) ? "RENDERER_GONE" : "COMPLETED_CLEAN", "finish_" + code);

        String provider = "unknown";
        try {
            android.content.pm.PackageInfo p = WebView.getCurrentWebViewPackage();
            if (p != null) provider = p.packageName + " " + p.versionName;
        } catch (Exception ignored) { }

        StringBuilder report = new StringBuilder();
        report.append(code)
            .append("\nversion=0.6.1")
            .append("\ncountKind=").append(isOfflineMode() ? "fixture" : "heuristic_dom_nodes")
            .append("\nmode=").append(modeName())
            .append("\nexitStatus=").append("renderer_gone".equals(code) ? "renderer_gone" : "activity_destroyed".equals(code) ? "activity_destroyed" : "clean_finish")
            .append("\nintentionalBgSwitch=").append(intentionalBg)
            .append("\nprevCrash=").append(prevCrashDiag)
            .append("\nrounds=").append(round).append("/").append(maxRounds())
            .append("\nforegroundRounds=").append(foregroundRounds).append("/").append(maxRounds())
            .append("\npausedRounds=").append(pausedRounds).append("/").append(maxRounds())
            .append("\nlockedOrScreenOffRounds=").append(lockedRounds).append("/").append(maxRounds())
            .append("\nscrollTrack=").append(joinInts(scrollTrack))
            .append("\nscrollMaxTrack=").append(joinInts(scrollMaxTrack))
            .append("\ncommentTrack=").append(joinInts(commentTrack))
            .append("\nexpandTrack=").append(joinInts(expandTrack))
            .append("\nvisibilityTrack=").append(joinStrings(visibilityTrack, "->"))
            .append("\ndocScrollTrack=").append(joinInts(docScrollTrack))
            .append("\ndocMaxTrack=").append(joinInts(docMaxTrack))
            .append("\nviewportNodeTrack=").append(joinInts(viewportNodeTrack))
            .append("\nbottomTrack=").append(joinStrings(bottomTrack, "->"))
            .append("\n").append(lastEvents)
            .append("\ndeclaredTotal=").append(declaredTotal)
            .append("\nappOnlyCommentWall=").append(appOnlyCommentWall)
            .append("\nmemStart=").append(memStartDiag)
            .append("\nmemEnd=").append(memEndDiag)
            .append("\nsuppressedAppSchemes=").append(suppressedAppSchemes)
            .append("\nsuppressedPromoRedirects=").append(suppressedPromoRedirects)
            .append("\npromoRedirectLogs=").append(joinStrings(promoRedirectLogs, " | "))
            .append("\nblockedSubCount=").append(blockedSubCount)
            .append("\nblockedSubHosts=").append(blockedSubHosts.isEmpty() ? "none" : joinStrings(new ArrayList<String>(blockedSubHosts), ","))
            .append("\nappOnlyCommentWall=").append(appOnlyCommentWall)
            .append("\nlanding=").append(lastLandingDiag)
            .append("\nnavTrail=").append(joinStrings(navTrail, " | "))
            .append("\nAndroid=").append(Build.VERSION.RELEASE)
            .append("\nWebView=").append(provider)
            .append("\nactivityPaused=").append(paused)
            .append("\nelapsedMs=").append(SystemClock.elapsedRealtime() - started);

        if (details != null && details.length() > 0) {
            report.append("\n").append(details);
        } else if (!"none".equals(lastBlockDiag)) {
            report.append("\n").append(lastBlockDiag);
        }

        report.append("\nbreadcrumbs=").append(joinStrings(breadcrumbs, " -> "));
        String text = report.toString();
        status.setText(text);
        prefs().edit().putString(KEY_RESULT, text).commit();

        final WebView old = view;
        view = null;
        if (old != null) {
            try {
                old.setKeepScreenOn(false);
                old.stopLoading();
                old.setDownloadListener(null);
                old.setWebChromeClient(null);
                old.setWebViewClient(new WebViewClient());
                if (old.getParent() instanceof ViewGroup) {
                    ((ViewGroup) old.getParent()).removeView(old);
                }
            } catch (Throwable ignored) { }
            main.post(new Runnable() {
                @Override public void run() {
                    try { old.destroy(); } catch (Throwable ignored) { }
                }
            });
        }
    }

    @Override
    protected void onDestroy() {
        if (active) {
            finishRun("activity_destroyed", "isFinishing=" + isFinishing() + ",changingConfigs=" + isChangingConfigurations());
        }
        super.onDestroy();
    }
}
