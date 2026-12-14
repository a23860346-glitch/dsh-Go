package org.dshprobe.webview;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Build;
import android.net.Uri;
import android.graphics.Color;
import android.webkit.*;
import android.widget.*;
import android.view.ViewGroup;
import android.content.ClipboardManager;
import android.content.ClipData;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.util.Set;

public class MainActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private TextView status;
    private EditText input;
    private WebView view;
    private boolean active, offline, paused, loaded;
    private int generation;
    private String first = "";
    private long started;
    private boolean pausedDuringStep;
    private final int ink=Color.rgb(47,76,60), paper=Color.rgb(249,249,239), sage=Color.rgb(224,236,214);
    private static final Set<String> PAGE = new java.util.HashSet<>(java.util.Arrays.asList("www.xiaohongshu.com","www.rednote.com","xhslink.com","xhslink.cn","www.xhslink.com","www.xhslink.cn"));
    private static final Set<String> RESOURCE = new java.util.HashSet<>(java.util.Arrays.asList("webapi.rednote.com","as.rednote.com","fe-platform-s10.rednotecdn.com","fe-picasso-s10.rednotecdn.com","sns-i11.rednotecdn.com","sns-img-qc.xhscdn.com","edith.xiaohongshu.com","webapi.xiaohongshu.com"));
    private static final String FIXTURE = "<!doctype html><html><head><meta http-equiv='Content-Security-Policy' content=\"default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'\"><meta name='viewport' content='width=device-width,initial-scale=1'><style>body{margin:8px}#comments{height:240px;overflow:auto;border:1px solid #ccc}.row{height:95px;padding:8px}</style></head><body><h3>本地模拟评论区</h3><div id='comments'><button id='expand'>展开 2 条回复</button><div id='reply'></div><div class='row'>评论1</div><div class='row'>评论2</div><div class='row'>评论3</div><div class='row'>评论4</div><div class='row'>评论5</div><div class='row'>评论6</div></div><script>window.count=6;document.getElementById('expand').onclick=function(){document.getElementById('reply').textContent='回复1 回复2';this.disabled=true;window.count+=2;};</script></body></html>";
    private static final String OBSERVE = "(function(){var d=document.scrollingElement||document.documentElement;var els=Array.from(document.querySelectorAll('div,section,main')).filter(function(e){var s=getComputedStyle(e);return /auto|scroll/.test(s.overflowY)&&e.scrollHeight-e.clientHeight>100&&e.clientHeight>100&&e.getBoundingClientRect().width>100;});els.sort(function(a,b){return b.clientHeight-a.clientHeight;});var c=document.getElementById('comments')||els[0]||d;var labels=(document.body?document.body.innerText:'').slice(0,60000);return {ready:document.readyState,visibility:document.visibilityState,width:innerWidth,height:innerHeight,scrollTop:Math.round(c.scrollTop),scrollMax:Math.max(0,Math.round(c.scrollHeight-c.clientHeight)),expandLabels:(labels.match(/展开\\s*\\d+\\s*条回复/g)||[]).length,fixtureCount:typeof window.count==='number'?window.count:null,possibleGate:/请先登录|登录后查看|安全验证|访问受限|验证码|sign in to view|verify you are human/i.test(labels)};})()";
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(20),dp(18),dp(12));root.setBackgroundColor(paper);
        getWindow().setStatusBarColor(paper);getWindow().setNavigationBarColor(paper);getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        TextView title=new TextView(this);title.setText("小G · 网页实验室");title.setTextSize(25);title.setTextColor(ink);title.setTypeface(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD);root.addView(title);
        TextView sub=new TextView(this);sub.setText("独立验证 · 不影响 DSH");sub.setTextColor(ink);sub.setTextSize(13);sub.setPadding(0,0,0,dp(12));root.addView(sub);
        status=new TextView(this);status.setTextSize(13);status.setTextColor(ink);status.setPadding(dp(14),dp(12),dp(14),dp(12));status.setBackground(rounded(Color.WHITE,16));status.setMaxLines(7);status.setMovementMethod(new android.text.method.ScrollingMovementMethod());root.addView(status);
        input=new EditText(this);input.setSingleLine(true);input.setTextSize(14);input.setHint("公开分享链接（无需登录）");input.setTextColor(ink);input.setHintTextColor(Color.rgb(105,120,105));input.setPadding(dp(12),dp(10),dp(12),dp(10));input.setBackground(rounded(Color.WHITE,12));LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(-1,dp(46));ip.topMargin=dp(12);root.addView(input,ip);
        button("1. 本地后台测试（自动返回桌面）",()->start(true,""));
        button("2. 公开网页后台加载测试",()->start(false,input.getText().toString().trim()));
        button("停止测试",()->{if(active)finishRun("cancelled","用户停止");});
        button("复制最近结果",()->{ClipboardManager c=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);c.setPrimaryClip(ClipData.newPlainText("WebView probe",status.getText()));});
        setContentView(root);
        status.setText(getPreferences(0).getString("result","尚未测试。Android "+Build.VERSION.RELEASE+"。本程序与 DSH 独立。"));
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private android.graphics.drawable.GradientDrawable rounded(int color,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private void button(String name,Runnable r){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextColor(ink);b.setTextSize(14);b.setBackground(rounded(sage,14));b.setOnClickListener(v->r.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(44));p.topMargin=dp(8);root.addView(b,p);}
    @Override protected void onPause(){super.onPause();paused=true;}
    @Override protected void onResume(){super.onResume();paused=false;}
    private boolean https(Uri u){return u!=null&&"https".equalsIgnoreCase(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443);}
    private boolean page(Uri u){return https(u)&&PAGE.contains(u.getHost());}
    private boolean resource(Uri u){if(!https(u))return false;String h=u.getHost();return PAGE.contains(h)||RESOURCE.contains(h)||(h!=null&&(h.endsWith(".xhscdn.com")||h.endsWith(".rednotecdn.com")));}
    private WebResourceResponse blocked(){return new WebResourceResponse("text/plain","UTF-8",403,"Blocked",java.util.Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));}
    private void start(boolean local,String url){
        if(active){status.setText("测试正在运行，返回桌面后等结果，或点停止。");return;}
        if(!local&&!page(Uri.parse(url))){status.setText("请输入小红书公开 HTTPS 分享链接。");return;}
        offline=local;active=true;loaded=false;pausedDuringStep=false;first="";started=android.os.SystemClock.elapsedRealtime();final int g=++generation;
        status.setText("测试启动；回到本应用查看结果。");
        getPreferences(0).edit().putString("result","测试尚未完成（若进程被终止，请重试一次）").apply();
        try{
            view=new WebView(this);
            root.addView(view,new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,0,1));
            WebSettings s=view.getSettings();
            s.setJavaScriptEnabled(true);s.setDomStorageEnabled(!local);s.setAllowFileAccess(false);s.setAllowContentAccess(false);s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);s.setSafeBrowsingEnabled(true);s.setGeolocationEnabled(false);s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);s.setBlockNetworkLoads(local);
            CookieManager.getInstance().setAcceptThirdPartyCookies(view,false);
            view.setWebChromeClient(new WebChromeClient(){@Override public void onPermissionRequest(PermissionRequest p){p.deny();}});
            view.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){if(local||!page(req.getUrl())){if(req.isForMainFrame())main.post(()->{if(active&&g==generation)finishRun("navigation_blocked","非允许的公开网页导航");});return true;}return false;}
                @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
                    if(local){
                        // The offline fixture is a data: document, never fetched over HTTPS.
                        if("data".equals(req.getUrl().getScheme())&&req.isForMainFrame())return null;
                        return blocked();
                    }
                    if(!resource(req.getUrl())){
                        if(req.isForMainFrame())main.post(()->{if(active&&g==generation)finishRun("local_policy_block","主页面被测试程序白名单拦截");});
                        return blocked();
                    }
                    return null;
                }
                @Override public void onReceivedSslError(WebView v,SslErrorHandler h,android.net.http.SslError e){h.cancel();if(active&&g==generation)finishRun("ssl_error","TLS 验证失败");}
                @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError e){if(req.isForMainFrame()&&active&&g==generation)finishRun("load_error",String.valueOf(e.getErrorCode()));}
                @Override public void onReceivedHttpError(WebView v,WebResourceRequest req,WebResourceResponse e){if(req.isForMainFrame()&&active&&g==generation&&e.getStatusCode()>=400)finishRun(local?"offline_http_error":(!resource(req.getUrl())?"local_policy_block":"http_error"),String.valueOf(e.getStatusCode()));}
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail d){if(active&&g==generation)finishRun("renderer_gone","WebView renderer exited");return true;}
                @Override public void onPageFinished(WebView v,String u){if(!active||g!=generation||loaded)return;if(!local){Uri address=Uri.parse(u);String p=address.getPath();if(!page(address)||p==null||!(p.startsWith("/explore/")||p.startsWith("/discovery/item/")||p.startsWith("/note/")))return;}loaded=true;main.postDelayed(()->observeFirst(g),700);}
            });
            main.postDelayed(()->{if(active&&g==generation)finishRun("timeout","30 秒内未完成");},30000);
            if(local)view.loadData(android.util.Base64.encodeToString(FIXTURE.getBytes(java.nio.charset.StandardCharsets.UTF_8),android.util.Base64.NO_WRAP),"text/html","base64");else view.loadUrl(url);
        }catch(Throwable e){finishRun("startup_error",e.getClass().getSimpleName());}
    }
    private void observeFirst(int g){
        if(!active||g!=generation)return;
        view.evaluateJavascript(OBSERVE,result->{
            if(!active||g!=generation)return;
            first=result;
            try{if(!offline&&new JSONObject(result).optBoolean("possibleGate")){finishRun("access_gate","网页提示登录或验证，已停止");return;}}catch(Exception e){finishRun("no_dom","无法读取页面状态");return;}
            if(!moveTaskToBack(true)){finishRun("background_failed","无法切换至后台");return;}
            main.postDelayed(()->step(g),2500);
        });
    }
    private void step(int g){
        if(!active||g!=generation)return;
        pausedDuringStep=paused;
        // Local fixture only: simulate expanding known test content. Public page: ordinary scroll only.
        final String action=offline?"document.getElementById('expand').click();document.getElementById('comments').scrollBy(0,400);":"var d=document.scrollingElement||document.documentElement;var c=Array.from(document.querySelectorAll('div,section,main')).filter(function(e){var s=getComputedStyle(e);return /auto|scroll/.test(s.overflowY)&&e.scrollHeight-e.clientHeight>100&&e.clientHeight>100&&e.getBoundingClientRect().width>100;}).sort(function(a,b){return b.clientHeight-a.clientHeight;})[0]||d;c.scrollBy(0,400);";
        view.evaluateJavascript("(function(){"+action+"return true;})()",r->{if(active&&g==generation)main.postDelayed(()->finishObserve(g),2000);});
    }
    private void finishObserve(int g){
        if(!active||g!=generation)return;
        view.evaluateJavascript(OBSERVE,r->{
            if(!active||g!=generation)return;
            try{
                JSONObject a=new JSONObject(first),b=new JSONObject(r);
                boolean moved=b.optInt("scrollTop")>a.optInt("scrollTop");
                boolean fixtureOk=offline&&a.optInt("fixtureCount")==6&&b.optInt("fixtureCount")==8&&moved;
                String result=offline?(fixtureOk&&pausedDuringStep&&paused?"offline_background_pass":"offline_inconclusive"):(b.optBoolean("possibleGate")?"access_gate":paused?"public_background_dom_observed":"public_foreground_only");
                finishRun(result,"before="+a+"\nafter="+b+"\nscrollMoved="+moved+"\nfixtureExpanded="+fixtureOk);
            }catch(Exception e){finishRun("no_dom","没有获得有效 DOM 结果");}
        });
    }
    private void finishRun(String code,String details){
        if(!active)return;
        active=false;generation++;
        String provider="unknown";try{android.content.pm.PackageInfo p=WebView.getCurrentWebViewPackage();if(p!=null)provider=p.packageName+" "+p.versionName;}catch(Exception ignored){}
        String report=code+"\nmode="+(offline?"offline":"public")+"\npausedDuringStep="+pausedDuringStep+"\nAndroid="+Build.VERSION.RELEASE+"\nWebView="+provider+"\nactivityPaused="+paused+"\nelapsedMs="+(android.os.SystemClock.elapsedRealtime()-started)+"\n"+details;
        status.setText(report);getPreferences(0).edit().putString("result",report).apply();
        WebView old=view;view=null;if(old!=null){root.removeView(old);old.destroy();}
    }
    @Override protected void onDestroy(){if(active)finishRun("activity_destroyed","Activity 被系统销毁");super.onDestroy();}
}
