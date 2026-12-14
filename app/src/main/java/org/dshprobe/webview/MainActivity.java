package org.dshprobe.webview;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.text.method.ScrollingMovementMethod;
import android.util.Base64;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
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
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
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

    private static final int DECISION_ALLOW = 0;
    private static final int DECISION_SUPPRESS_APP_SCHEME = 1;
    private static final int DECISION_ACCESS_GATE = 2;
    private static final int DECISION_BLOCK = 3;

    private static final int MAX_ROUNDS = 4;
    private static final int MAX_NAV_TRAIL = 14;
    private static final int MAX_BLOCKED_HOSTS = 5;
    private static final int MAX_LOCK_POLLS = 20;

    private static final Set<String> PUBLIC_PAGE_HOSTS = new HashSet<String>(Arrays.asList(
        "www.xiaohongshu.com", "xiaohongshu.com", "m.xiaohongshu.com", "oia.xiaohongshu.com",
        "www.rednote.com", "rednote.com", "m.rednote.com",
        "xhslink.com", "www.xhslink.com", "xhslink.cn", "www.xhslink.cn"
    ));

    private static final Set<String> RESOURCE_HOSTS = new HashSet<String>(Arrays.asList(
        "www.xiaohongshu.com", "xiaohongshu.com", "m.xiaohongshu.com", "oia.xiaohongshu.com",
        "www.rednote.com", "rednote.com", "m.rednote.com",
        "xhslink.com", "www.xhslink.com", "xhslink.cn", "www.xhslink.cn",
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
        "window.count=6;window.batches=0;" +
        "document.getElementById('expand').onclick=function(){" +
        "if(this.disabled)return;" +
        "var r=document.getElementById('reply');" +
        "for(var i=1;i<=2;i++){var d=document.createElement('div');d.className='reply-item comment-item';d.textContent='回复'+i;r.appendChild(d);}" +
        "this.disabled=true;this.textContent='已展开回复';window.count+=2;};" +
        "document.getElementById('comments').onscroll=function(){" +
        "while(this.scrollTop>=(window.batches+1)*160&&window.batches<3){" +
        "window.batches++;var base=(window.batches*4)+3;" +
        "for(var i=0;i<4;i++){var d=document.createElement('div');d.className='row comment-item';d.textContent='评论'+(base+i);this.appendChild(d);}" +
        "window.count+=4;}};" +
        "</script></body></html>";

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
        PICK_CONTAINER_JS +
        "var items=document.querySelectorAll(cSelectors);" +
        "var cCount=items.length;" +
        "if(cCount===0){" +
        "var list=document.querySelector('.comments-container,.comment-list,[class*=\"comment-list\"]');" +
        "if(list&&list.children){for(var i=0;i<list.children.length;i++){if(list.children[i].getBoundingClientRect().height>=36)cCount++;}}" +
        "}" +
        "var labels=(document.body?document.body.innerText:'').slice(0,60000);" +
        "var tm=labels.match(/共\\s*(\\d+)\\s*条评论/);" +
        "var gateModal=Array.prototype.slice.call(document.querySelectorAll('.login-container,[class*=\"login-modal\"],[class*=\"captcha\"]')).some(function(el){return el.offsetWidth>60&&el.offsetHeight>60;});" +
        "var gateText=/请先登录|登录后查看|登录即可查看|登录后查看更多|请在小红书App内查看|安全验证|访问受限|滑动验证|图形验证码|异常访问|sign in to view|verify you are human/i.test(labels);" +
        "return {" +
        "ready:document.readyState," +
        "visibility:document.visibilityState," +
        "width:innerWidth,height:innerHeight," +
        "scrollTop:Math.round(c.scrollTop)," +
        "scrollMax:Math.max(0,Math.round(c.scrollHeight-c.clientHeight))," +
        "docScrollTop:Math.round(d.scrollTop)," +
        "commentCount:cCount," +
        "declaredTotal:tm?parseInt(tm[1],10):-1," +
        "expandLabels:(labels.match(/展开\\s*(?:\\d+\\s*条|更多)(?:回复|评论)/g)||[]).length," +
        "fixtureCount:typeof window.count==='number'?window.count:null," +
        "possibleGate:gateText||gateModal" +
        "};})()";

    private static final String SCROLL_TEMPLATE =
        "(function(){%s" + PICK_CONTAINER_JS +
        "var before=c.scrollTop;" +
        "if(c!==d&&(c.scrollTop+c.clientHeight>=c.scrollHeight-8)&&(d.scrollHeight-d.clientHeight>d.scrollTop+8)){d.scrollBy(0,%d);}" +
        "else{c.scrollBy(0,%d);if(c!==d&&Math.abs(c.scrollTop-before)<2&&(d.scrollHeight-d.clientHeight>d.scrollTop+8)){d.scrollBy(0,%d);}}" +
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
    private boolean loaded;
    private int mode;
    private int generation;
    private int round;
    private int pausedRounds;
    private int lockedRounds;
    private int suppressedAppSchemes;
    private int blockedSubCount;
    private int lockPollCount;
    private int declaredTotal = -1;
    private long started;

    private String lastLandingDiag = "none";
    private String lastBlockDiag = "none";

    private final List<Integer> scrollTrack = new ArrayList<Integer>();
    private final List<Integer> commentTrack = new ArrayList<Integer>();
    private final List<Integer> expandTrack = new ArrayList<Integer>();
    private final List<String> visibilityTrack = new ArrayList<String>();
    private final List<String> navTrail = new ArrayList<String>();
    private final Set<String> blockedSubHosts = new LinkedHashSet<String>();

    private Runnable pendingLandingCheck;

    private static final class NavDecision {
        final int action;
        final String reason;
        NavDecision(int action, String reason) {
            this.action = action;
            this.reason = reason;
        }
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(10));
        root.setBackgroundColor(paper);
        getWindow().setStatusBarColor(paper);
        getWindow().setNavigationBarColor(paper);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        );

        TextView title = new TextView(this);
        title.setText("小G · 网页实验室");
        title.setTextSize(23);
        title.setTextColor(ink);
        title.setTypeface(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("独立验证 v0.3 · 不影响 DSH");
        sub.setTextColor(ink);
        sub.setTextSize(13);
        sub.setPadding(0, 0, 0, dp(10));
        root.addView(sub);

        status = new TextView(this);
        status.setTextSize(12.5f);
        status.setTextColor(ink);
        status.setPadding(dp(12), dp(10), dp(12), dp(10));
        status.setBackground(rounded(Color.WHITE, 14));
        status.setMaxLines(8);
        status.setMovementMethod(new ScrollingMovementMethod());
        root.addView(status);

        input = new EditText(this);
        input.setSingleLine(true);
        input.setTextSize(13.5f);
        input.setHint("公开分享链接（无需登录，支持粘贴含链接文本）");
        input.setTextColor(ink);
        input.setHintTextColor(Color.rgb(105, 120, 105));
        input.setPadding(dp(12), dp(8), dp(12), dp(8));
        input.setBackground(rounded(Color.WHITE, 12));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, dp(42));
        ip.topMargin = dp(10);
        root.addView(input, ip);

        addFullButton("1. 本地后台多轮测试（自动返回桌面）", new Runnable() {
            @Override public void run() { start(MODE_OFFLINE_BG, ""); }
        });
        addFullButton("2. 公开网页后台多轮测试", new Runnable() {
            @Override public void run() { start(MODE_PUBLIC_BG, input.getText().toString().trim()); }
        });
        addFullButton("3. 独立锁屏多轮测试（点后按电源键锁屏）", new Runnable() {
            @Override public void run() { start(MODE_LOCKSCREEN, ""); }
        });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(40));
        rp.topMargin = dp(8);
        row.addView(makeActionButton("停止测试", new Runnable() {
            @Override public void run() {
                if (active) finishRun("cancelled", "reason=user_cancelled");
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        View spacer = new View(this);
        row.addView(spacer, new LinearLayout.LayoutParams(dp(8), -1));
        row.addView(makeActionButton("复制最近结果", new Runnable() {
            @Override public void run() {
                ClipboardManager c = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (c != null) c.setPrimaryClip(ClipData.newPlainText("WebView probe v0.3", status.getText()));
            }
        }), new LinearLayout.LayoutParams(0, -1, 1f));
        root.addView(row, rp);

        setContentView(root);
        status.setText(getPreferences(0).getString("result", "尚未测试。Android " + Build.VERSION.RELEASE + "。本程序与 DSH 独立。"));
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
        b.setTextSize(13.5f);
        b.setBackground(rounded(sage, 12));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { r.run(); }
        });
        return b;
    }

    private void addFullButton(String name, Runnable r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(40));
        p.topMargin = dp(7);
        root.addView(makeActionButton(name, r), p);
    }

    @Override protected void onPause() { super.onPause(); paused = true; }
    @Override protected void onResume() { super.onResume(); paused = false; }

    private boolean isOfflineMode() {
        return mode == MODE_OFFLINE_BG || mode == MODE_LOCKSCREEN;
    }

    private String modeName() {
        if (mode == MODE_LOCKSCREEN) return "lockscreen";
        if (mode == MODE_PUBLIC_BG) return "public";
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
        if ("/".equals(p)) return p;
        String[] known = {"/explore/", "/discovery/item/", "/note/", "/user/profile/", "/o/", "/login", "/captcha", "/verify", "/404", "/security", "/shield"};
        for (String k : known) if (p.startsWith(k)) return k + "[redacted]";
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
        if (navTrail.size() < MAX_NAV_TRAIL) navTrail.add(entry);
    }

    private void cancelPendingLandingCheck() {
        if (pendingLandingCheck != null) {
            main.removeCallbacks(pendingLandingCheck);
            pendingLandingCheck = null;
        }
    }

    private void start(int targetMode, String rawInput) {
        if (active) {
            status.setText("测试正在运行，等待完成或点击“停止测试”。");
            return;
        }
        String url = targetMode == MODE_PUBLIC_BG ? extractUrlToken(rawInput) : "";
        Uri parsed = targetMode == MODE_PUBLIC_BG ? Uri.parse(url) : null;
        if (targetMode == MODE_PUBLIC_BG) {
            NavDecision initDecision = classifyNavigation(parsed, false);
            if (initDecision.action != DECISION_ALLOW) {
                status.setText("输入链接被拦截（未发起请求）：\n" + formatTargetDiag(parsed, initDecision.reason));
                return;
            }
        }

        mode = targetMode;
        active = true;
        loaded = false;
        round = 0;
        pausedRounds = 0;
        lockedRounds = 0;
        suppressedAppSchemes = 0;
        blockedSubCount = 0;
        lockPollCount = 0;
        declaredTotal = -1;
        lastLandingDiag = "none";
        lastBlockDiag = "none";
        scrollTrack.clear();
        commentTrack.clear();
        expandTrack.clear();
        visibilityTrack.clear();
        navTrail.clear();
        blockedSubHosts.clear();
        cancelPendingLandingCheck();

        started = SystemClock.elapsedRealtime();
        final int g = ++generation;
        if (targetMode == MODE_PUBLIC_BG) recordTrail("init", parsed, "input_accepted");

        String initMsg = targetMode == MODE_LOCKSCREEN
            ? "锁屏测试启动中：即将加载本地页面..."
            : "测试启动；切后台执行多轮验证后回本应用查看结果。";
        status.setText(initMsg);
        getPreferences(0).edit().putString("result", "测试尚未完成（若进程被系统回收，请重试一次）").apply();

        try {
            view = new WebView(this);
            root.addView(view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            WebSettings s = view.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(!isOfflineMode());
            s.setAllowFileAccess(false);
            s.setAllowContentAccess(false);
            s.setAllowFileAccessFromFileURLs(false);
            s.setAllowUniversalAccessFromFileURLs(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            s.setSafeBrowsingEnabled(true);
            s.setGeolocationEnabled(false);
            s.setJavaScriptCanOpenWindowsAutomatically(false);
            s.setSupportMultipleWindows(false);
            s.setBlockNetworkLoads(isOfflineMode());
            CookieManager.getInstance().setAcceptThirdPartyCookies(view, false);

            view.setWebChromeClient(new WebChromeClient() {
                @Override public void onPermissionRequest(PermissionRequest p) { p.deny(); }
            });
            final boolean localRun = isOfflineMode();
            view.setWebViewClient(new WebViewClient() {
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                    Uri u = req.getUrl();
                    boolean isMain = req.isForMainFrame();
                    NavDecision d = classifyNavigation(u, isOfflineMode());
                    recordTrail(isMain ? "overrideMain" : "overrideSub", u, d.reason);
                    if (d.action == DECISION_ALLOW) return false;
                    if (d.action == DECISION_SUPPRESS_APP_SCHEME) {
                        suppressedAppSchemes++;
                        return true;
                    }
                    if (isMain && active && g == generation) {
                        final String diag = formatTargetDiag(u, d.reason);
                        lastBlockDiag = diag;
                        final String code = d.action == DECISION_ACCESS_GATE ? "access_gate" : "navigation_blocked";
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (active && g == generation) finishRun(code, diag);
                            }
                        });
                    }
                    return true;
                }

                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
                    Uri u = req.getUrl();
                    boolean isMain = req.isForMainFrame();
                    if (localRun) {
                        if ("data".equalsIgnoreCase(u.getScheme()) && isMain) return null;
                        if (isMain) main.post(() -> {
                            if (active && g == generation) lastBlockDiag = formatTargetDiag(u, "local_mode_disallow_external");
                        });
                        return blockedResponse();
                    }
                    if (isMain) {
                        NavDecision d = classifyNavigation(u, false);
                        if (d.action != DECISION_ALLOW) {
                            final String diag = formatTargetDiag(u, d.reason);
                            final String code = d.action == DECISION_ACCESS_GATE ? "access_gate" : "local_policy_block";
                            main.post(new Runnable() {
                                @Override public void run() {
                                    if (active && g == generation) {
                                        recordTrail("fetchMain", u, d.reason);
                                        lastBlockDiag = diag;
                                        finishRun(code, diag);
                                    }
                                }
                            });
                            return blockedResponse();
                        }
                        return null;
                    }
                    if (!isAllowedResource(u)) {
                        main.post(() -> {
                            if (active && g == generation) {
                                blockedSubCount++;
                                if (blockedSubHosts.size() < MAX_BLOCKED_HOSTS) blockedSubHosts.add(safeHost(u));
                            }
                        });
                        return blockedResponse();
                    }
                    return null;
                }

                @Override public void onPageStarted(WebView v, String u, android.graphics.Bitmap favicon) {
                    if (!active || g != generation) return;
                    Uri addr = Uri.parse(u);
                    if (isOfflineMode()) return;
                    cancelPendingLandingCheck();
                    NavDecision d = classifyNavigation(addr, false);
                    recordTrail("pageStart", addr, d.reason);
                    if (d.action == DECISION_ACCESS_GATE) {
                        finishRun("access_gate", formatTargetDiag(addr, d.reason));
                    } else if (d.action == DECISION_BLOCK) {
                        finishRun("navigation_blocked", formatTargetDiag(addr, d.reason));
                    }
                }

                @Override public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
                    h.cancel();
                    if (active && g == generation) {
                        Uri u = e != null && e.getUrl() != null ? Uri.parse(e.getUrl()) : null;
                        finishRun("ssl_error", formatTargetDiag(u, "tls_validation_failed"));
                    }
                }

                @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError e) {
                    if (req.isForMainFrame() && active && g == generation) {
                        finishRun("load_error", formatTargetDiag(req.getUrl(), "webview_error_" + e.getErrorCode()));
                    }
                }

                @Override public void onReceivedHttpError(WebView v, WebResourceRequest req, WebResourceResponse e) {
                    if (req.isForMainFrame() && active && g == generation && e.getStatusCode() >= 400) {
                        Uri u = req.getUrl();
                        recordTrail("httpErr", u, "status_" + e.getStatusCode());
                        String code = isOfflineMode() ? "offline_http_error" : "http_error";
                        finishRun(code, formatTargetDiag(u, "http_status_" + e.getStatusCode()));
                    }
                }

                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                    if (active && g == generation) finishRun("renderer_gone", "reason=webview_renderer_exited");
                    return true;
                }

                @Override public void onPageFinished(WebView v, String u) {
                    if (!active || g != generation || loaded) return;
                    if (isOfflineMode()) {
                        loaded = true;
                        main.postDelayed(new Runnable() {
                            @Override public void run() { observeInitial(g); }
                        }, 600);
                        return;
                    }
                    final Uri address = Uri.parse(u);
                    NavDecision d = classifyNavigation(address, false);
                    lastLandingDiag = formatTargetDiag(address, d.reason);
                    recordTrail("pageDone", address, d.reason);
                    if (d.action == DECISION_ACCESS_GATE) {
                        finishRun("access_gate", lastLandingDiag);
                        return;
                    }
                    if (d.action != DECISION_ALLOW) {
                        finishRun("navigation_blocked", lastLandingDiag);
                        return;
                    }
                    if (isNoteDetailPath(address)) {
                        cancelPendingLandingCheck();
                        loaded = true;
                        main.postDelayed(new Runnable() {
                            @Override public void run() { observeInitial(g); }
                        }, 800);
                        return;
                    }
                    scheduleLandingFallback(g, address);
                }
            });

            long timeoutMs = targetMode == MODE_LOCKSCREEN ? 55000L : 45000L;
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (active && g == generation) finishRun("timeout", "reason=timed_out_after_" + (timeoutMs / 1000) + "s");
                }
            }, timeoutMs);

            if (isOfflineMode()) {
                view.loadData(Base64.encodeToString(FIXTURE.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP), "text/html", "base64");
            } else {
                view.loadUrl(url);
            }
        } catch (Throwable e) {
            finishRun("startup_error", "reason=" + e.getClass().getSimpleName());
        }
    }

    private void scheduleLandingFallback(final int g, final Uri landingUri) {
        cancelPendingLandingCheck();
        pendingLandingCheck = new Runnable() {
            @Override public void run() {
                if (!active || g != generation || loaded) return;
                view.evaluateJavascript(OBSERVE, new android.webkit.ValueCallback<String>() {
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
        main.postDelayed(pendingLandingCheck, 4500);
    }

    private void observeInitial(final int g) {
        if (!active || g != generation) return;
        view.evaluateJavascript(OBSERVE, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String result) {
                if (!active || g != generation) return;
                try {
                    JSONObject o = new JSONObject(result);
                    if (mode == MODE_PUBLIC_BG && o.optBoolean("possibleGate")) {
                        finishRun("access_gate", "gateAtRound=0\n" + formatTargetDiag(safeCurrentUri(), "dom_login_or_verify_gate"));
                        return;
                    }
                    scrollTrack.add(o.optInt("scrollTop"));
                    commentTrack.add(effectiveCommentCount(o));
                    expandTrack.add(o.optInt("expandLabels"));
                    visibilityTrack.add(o.optString("visibility", "unknown"));
                    if (o.optInt("declaredTotal", -1) >= 0) declaredTotal = o.optInt("declaredTotal");
                } catch (Exception e) {
                    finishRun("no_dom", "reason=initial_observe_failed");
                    return;
                }

                if (mode == MODE_LOCKSCREEN) {
                    String tip = "锁屏测试已就绪：请在 10 秒内按电源键锁屏，保持约 15 秒后再解锁查看报告。";
                    status.setText(tip);
                    getPreferences(0).edit().putString("result", tip).apply();
                    pollForLockscreen(g);
                } else {
                    if (!moveTaskToBack(true)) {
                        finishRun("background_failed", "reason=move_task_to_back_returned_false");
                        return;
                    }
                    main.postDelayed(new Runnable() {
                        @Override public void run() { runNextRound(g); }
                    }, 2200);
                }
            }
        });
    }

    private void pollForLockscreen(final int g) {
        if (!active || g != generation) return;
        if (isDeviceLockedOrScreenOff()) {
            main.postDelayed(new Runnable() {
                @Override public void run() { runNextRound(g); }
            }, 1500);
            return;
        }
        lockPollCount++;
        if (lockPollCount >= MAX_LOCK_POLLS) {
            finishRun("lockscreen_not_detected", "reason=no_screen_off_or_keyguard_within_10s");
            return;
        }
        main.postDelayed(new Runnable() {
            @Override public void run() { pollForLockscreen(g); }
        }, 500);
    }

    private void runNextRound(final int g) {
        if (!active || g != generation) return;
        if (round >= MAX_ROUNDS) {
            concludeRounds();
            return;
        }
        if (mode == MODE_PUBLIC_BG) {
            Uri cur = safeCurrentUri();
            NavDecision d = classifyNavigation(cur, false);
            if (d.action != DECISION_ALLOW || !isNoteDetailPath(cur)) {
                finishRun(d.action == DECISION_ACCESS_GATE ? "access_gate" : "navigation_blocked", formatTargetDiag(cur, "pre_scroll_navigation_check"));
                return;
            }
            view.evaluateJavascript(OBSERVE, r -> {
                if (!active || g != generation) return;
                try {
                    if (new JSONObject(r).optBoolean("possibleGate")) {
                        finishRun("access_gate", "reason=dom_gate_before_scroll");
                        return;
                    }
                    performRound(g);
                } catch (Exception e) { finishRun("no_dom", "reason=pre_scroll_observe_failed"); }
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

        String preAction = "";
        int px = isOfflineMode() ? 320 : 520;
        if (isOfflineMode() && round == 1) {
            preAction = "var b=document.getElementById('expand');if(b&&!b.disabled)b.click();";
        }
        String scrollJs = String.format(Locale.US, SCROLL_TEMPLATE, preAction, px, px, px);
        final long waitMs = isOfflineMode() ? 1600L : 2200L;

        view.evaluateJavascript(scrollJs, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String r) {
                if (!active || g != generation) return;
                main.postDelayed(new Runnable() {
                    @Override public void run() { observeRound(g, stepPaused, stepLocked); }
                }, waitMs);
            }
        });
    }

    private void observeRound(final int g, final boolean stepPaused, final boolean stepLocked) {
        if (!active || g != generation) return;
        view.evaluateJavascript(OBSERVE, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String r) {
                if (!active || g != generation) return;
                try {
                    JSONObject o = new JSONObject(r);
                    String vis = o.optString("visibility", "unknown");
                    scrollTrack.add(o.optInt("scrollTop"));
                    commentTrack.add(effectiveCommentCount(o));
                    expandTrack.add(o.optInt("expandLabels"));
                    visibilityTrack.add(vis);
                    if (o.optInt("declaredTotal", -1) >= 0) declaredTotal = o.optInt("declaredTotal");

                    if (stepPaused && paused && "hidden".equals(vis)) pausedRounds++;
                    if (stepLocked && isDeviceLockedOrScreenOff() && "hidden".equals(vis)) lockedRounds++;

                    getPreferences(0).edit().putString(
                        "result",
                        "进行中 round=" + round + "/" + MAX_ROUNDS +
                        " scrollTrack=" + joinInts(scrollTrack) +
                        " commentTrack=" + joinInts(commentTrack)
                    ).apply();

                    if (mode == MODE_PUBLIC_BG) {
                        Uri cur = safeCurrentUri();
                        NavDecision d = classifyNavigation(cur, false);
                        if (d.action == DECISION_ACCESS_GATE || o.optBoolean("possibleGate")) {
                            finishRun("access_gate", "gateAtRound=" + round + "\n" + formatTargetDiag(cur, "dom_or_url_gate_during_scroll"));
                            return;
                        }
                    }

                    if (round >= MAX_ROUNDS) {
                        concludeRounds();
                    } else {
                        runNextRound(g);
                    }
                } catch (Exception e) {
                    finishRun("no_dom", "reason=round_" + round + "_observe_failed");
                }
            }
        });
    }

    private void concludeRounds() {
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
            code = (pausedRounds == MAX_ROUNDS && scrollMoved && cDelta >= 6) ? "offline_background_pass" : "offline_inconclusive";
        } else if (mode == MODE_LOCKSCREEN) {
            if (lockedRounds == MAX_ROUNDS && scrollMoved && cDelta >= 6) code = "lockscreen_background_pass";
            else if (lockedRounds > 0 && (scrollMoved || cDelta > 0)) code = "lockscreen_partial";
            else code = "lockscreen_inconclusive";
        } else {
            if (pausedRounds == 0) code = "public_foreground_only";
            else if (pausedRounds == MAX_ROUNDS && scrollMoved && cDelta > 0) code = "public_background_comment_nodes_increased";
            else code = "public_background_dom_observed";
        }

        String summary = "scrollInitial=" + sInit + " scrollFinal=" + sFinal + " scrollMax=" + sMax + " scrollMoved=" + scrollMoved +
            "\ncommentInitial=" + cInit + " commentFinal=" + cFinal + " commentMax=" + cMax + " commentDelta=" + (cDelta >= 0 ? "+" + cDelta : String.valueOf(cDelta)) +
            "\ndeclaredTotal=" + declaredTotal;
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
            return fc;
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
        cancelPendingLandingCheck();

        String provider = "unknown";
        try {
            android.content.pm.PackageInfo p = WebView.getCurrentWebViewPackage();
            if (p != null) provider = p.packageName + " " + p.versionName;
        } catch (Exception ignored) { }

        StringBuilder report = new StringBuilder();
        report.append(code)
            .append("\nversion=0.3")
            .append("\ncountKind=").append(isOfflineMode() ? "fixture" : "heuristic_dom_nodes")
            .append("\nmode=").append(modeName())
            .append("\nrounds=").append(round).append("/").append(MAX_ROUNDS)
            .append("\npausedRounds=").append(pausedRounds).append("/").append(MAX_ROUNDS)
            .append("\nlockedOrScreenOffRounds=").append(lockedRounds).append("/").append(MAX_ROUNDS)
            .append("\nscrollTrack=").append(joinInts(scrollTrack))
            .append("\ncommentTrack=").append(joinInts(commentTrack))
            .append("\nexpandTrack=").append(joinInts(expandTrack))
            .append("\nvisibilityTrack=").append(joinStrings(visibilityTrack, "->"))
            .append("\nsuppressedAppSchemes=").append(suppressedAppSchemes)
            .append("\nblockedSubCount=").append(blockedSubCount)
            .append("\nblockedSubHosts=").append(blockedSubHosts.isEmpty() ? "none" : joinStrings(new ArrayList<String>(blockedSubHosts), ","))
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

        String text = report.toString();
        status.setText(text);
        getPreferences(0).edit().putString("result", text).apply();

        WebView old = view;
        view = null;
        if (old != null) {
            root.removeView(old);
            old.destroy();
        }
    }

    @Override
    protected void onDestroy() {
        if (active) finishRun("activity_destroyed", "reason=activity_destroyed_by_system");
        super.onDestroy();
    }
}
