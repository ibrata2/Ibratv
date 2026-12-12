package com.ibrata2.ibratv;

// IBRATV — السينما (native WebView overlay with ad & popup blocking)
// برمجة و تطوير ابراهيم الخزرجي

import android.annotation.SuppressLint;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Message;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public class IbraCinema {
    private final MainActivity activity;
    private final WebView appView;           // the Capacitor WebView (our UI)
    private WebView web;                     // the site
    private View customView;                 // HTML5 fullscreen video
    private WebChromeClient.CustomViewCallback customCallback;
    private final Set<String> adHosts = new HashSet<>();
    private volatile boolean canBack = false;
    private volatile boolean loading = false;
    private volatile int blocked = 0;
    private volatile boolean adblock = true;          // per site, set from the app before open()
    private boolean viewAdblock = true;               // mode the current WebView was built with
    private int lastOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;

    static final String AD_CSS =
        "ins.adsbygoogle,[id^='google_ads'],[id^='div-gpt-ad'],iframe[src*='doubleclick'],iframe[src*='googlesyndication']," +
        "iframe[src*='/ads/'],iframe[id*='ads'],a[href*='doubleclick.net'],[class*='popunder'],[id*='popunder']," +
        "[class^='adsbox'],[class*='ad-banner'],[id*='ad-banner'],[class*='adsbanner'],[class*='advertis'],[id*='advertis']," +
        "div[class*='sponsor-ad'],div[id^='ad_'],div[class^='ad_'],div[id^='ads_'],div[class^='ads_'],.adsense,.adslot,.ad-slot," +
        "div[data-ad-slot],div[data-adunit],amp-ad,amp-embed,[class*='banner-ads'],[id*='banner-ads']{display:none!important}";
    // runs at document start: neutralise pop-up openers and hide common ad boxes
    static final String SHIELD_JS =
        "(function(){try{if(window.__ibraShield)return;window.__ibraShield=1;" +
        "var o=window.open;window.open=function(){return null};" +
        "var st=document.createElement('style');st.textContent=\"" + AD_CSS.replace("'", "\\'") + "\";" +
        "(document.head||document.documentElement).appendChild(st);" +
        "document.addEventListener('DOMContentLoaded',function(){(document.head||document.documentElement).appendChild(st)});" +
        "}catch(e){}})();";

    // removes betting / bonus overlay ads injected into movie sites (keeps the real player)
    static final String AD_KILL_JS = "(function(){try{\n  if(window.__ibraKill)return; window.__ibraKill=1;\n  try{window.open=function(){return null};}catch(e){}\n\n  // betting / bonus / casino ad signals (Arabic + English + brands). Deliberately\n  // distinct from streaming words so real player servers are never touched.\n  var KW=[\"بونص\",\"بونس\",\"مكافأ\",\"تحويل الأموال\",\"تحويل الاموال\",\"اربح\",\"إربح\",\"الربح\",\"راهن\",\"رهان\",\"رهانات\",\n    \"كازينو\",\"قمار\",\"مراهنات\",\"ربح المال\",\"اسحب\",\"إيداع\",\"سحب فوري\",\"مجاناً $\",\"جايزة\",\"جوائز نقدية\",\"حوّل الأموال\",\n    \"bonus\",\"casino\",\"betting\",\"\\\\bbet\\\\b\",\"jackpot\",\"deposit\",\"wager\",\"gambl\",\"roulette\",\"slots\",\"freebet\",\"promo code\",\n    \"1xbet\",\"melbet\",\"1win\",\"linebet\",\"betwinner\",\"parimatch\",\"888\",\"22bet\",\"mostbet\",\"betway\",\"stake\",\"pin-up\",\"pinup\",\"jeetbuzz\",\"babu88\"];\n  var KRX=new RegExp(KW.join(\"|\"),\"i\");\n  // hosts of known ad / betting networks that slip past the host list\n  var HRX=/(doubleclick|googlesyndication|adservice|popads|popcash|propellerads|adsterra|hilltopads|exoclick|juicyads|trafficjunky|clickadu|adnxs|onclickmega|mgid|revcontent|outbrain|taboola|1xbet|melbet|1win|linebet|betwinner|mostbet|22bet|parimatch|bet365|stake\\.)/i;\n  // player hosts that MUST stay (the real video). extend freely.\n  var SAFE=/(mixdrop|mp4upload|okstream|playmogo|dood|streamtape|vidsrc|voe\\.|filemoon|streamwish|vidmoly|uqload|netu|fembed|youtube|youtu\\.be|ok\\.ru|dailymotion|sendvid|govid|vk\\.com|wolfin|dmcdn)/i;\n\n  function hasPlayer(el){\n    if(!el||!el.querySelector)return false;\n    if(el.matches&&el.matches(\"video,audio\"))return true;\n    if(el.querySelector(\"video,audio\"))return true;\n    var f=el.querySelectorAll?el.querySelectorAll(\"iframe\"):[];\n    for(var i=0;i<f.length;i++){var s=f[i].src||\"\";if(SAFE.test(s))return true;}\n    return false;\n  }\n  function adSignal(el){\n    if(!el||el.nodeType!==1)return false;\n    if(el.tagName===\"IFRAME\"||el.tagName===\"A\"){var s=(el.src||el.href||\"\");if(HRX.test(s))return true;}\n    var t=(el.innerText||el.textContent||\"\");\n    if(t.length>600)return false;            // long text = real content, not a banner\n    if(KRX.test(t))return true;\n    var a=(el.className&&el.className.baseVal!==undefined?el.className.baseVal:el.className)||\"\";\n    var id=el.id||\"\";\n    if(KRX.test(a+\" \"+id))return true;\n    var links=el.querySelectorAll?el.querySelectorAll(\"a[href],iframe[src]\"):[];\n    for(var i=0;i<links.length;i++){var u=links[i].getAttribute(\"href\")||links[i].getAttribute(\"src\")||\"\";if(HRX.test(u))return true;}\n    return false;\n  }\n  function overlayish(el){\n    try{var c=getComputedStyle(el);\n      if(c.position!==\"fixed\"&&c.position!==\"absolute\"&&c.position!==\"sticky\")return false;\n      var z=parseInt(c.zIndex,10)||0;\n      var r=el.getBoundingClientRect();\n      var big=r.width*r.height>40000;             // sizeable box\n      return (z>=1000)||big;\n    }catch(e){return false;}\n  }\n  function kill(el){\n    if(!el||el.nodeType!==1||el===document.body||el===document.documentElement)return;\n    if(hasPlayer(el))return;\n    try{el.remove();}catch(e){try{el.style.setProperty(\"display\",\"none\",\"important\");}catch(_){}}\n  }\n  // for a flagged node, climb to the overlay wrapper (but stop before the player / body)\n  function target(el){\n    var n=el,hops=0;\n    while(n&&n.parentElement&&hops<6){\n      if(n.parentElement===document.body||n.parentElement===document.documentElement)break;\n      if(overlayish(n))return n;\n      if(hasPlayer(n.parentElement))break;\n      n=n.parentElement;hops++;\n    }\n    return overlayish(el)?el:el;\n  }\n  function scan(root){\n    try{\n      var nodes=(root||document).querySelectorAll(\"iframe,a,div,section,aside,ins\");\n      for(var i=0;i<nodes.length;i++){var el=nodes[i];\n        if(hasPlayer(el))continue;\n        if(adSignal(el)){var t=target(el);if(!hasPlayer(t))kill(t);}\n      }\n    }catch(e){}\n  }\n  function pass(){scan(document);}\n  var mo=new MutationObserver(function(m){\n    for(var i=0;i<m.length;i++){var ad=m[i].addedNodes;for(var j=0;j<ad.length;j++){var n=ad[j];\n      if(n.nodeType!==1)continue;\n      if(hasPlayer(n))continue;\n      if(adSignal(n)){var t=target(n);if(!hasPlayer(t))kill(t);} else scan(n);\n    }}\n  });\n  function start(){try{mo.observe(document.documentElement,{childList:true,subtree:true});}catch(e){} pass();}\n  if(document.body)start(); else document.addEventListener(\"DOMContentLoaded\",start);\n  var n=0,iv=setInterval(function(){pass();if(++n>20)clearInterval(iv);},700); // first ~14s, then stop\n}catch(e){}})();\n";

    IbraCinema(MainActivity activity, WebView appView) {
        this.activity = activity;
        this.appView = appView;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(activity.getAssets().open("public/adblock-hosts.txt"), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim().toLowerCase(Locale.ROOT);
                if (!line.isEmpty() && !line.startsWith("#")) adHosts.add(line);
            }
        } catch (Exception ignored) {}
    }

    boolean isAd(String host) {
        if (host == null) return false;
        host = host.toLowerCase(Locale.ROOT);
        while (!host.isEmpty()) {
            if (adHosts.contains(host)) return true;
            int i = host.indexOf('.');
            if (i < 0) break;
            host = host.substring(i + 1);
        }
        return false;
    }

    private static String site(String host) {
        if (host == null) return "";
        String[] p = host.split("\\.");
        return p.length < 2 ? host : p[p.length - 2] + "." + p[p.length - 1];
    }

    /* ---------------- JS API (window.IbraCinema) ---------------- */
    /** turn the ad blocker on/off for the next open(); the WebView is rebuilt when the mode changes */
    @JavascriptInterface
    public void setAdblock(boolean on) { adblock = on; }

    @JavascriptInterface
    public void open(String url, double x, double y, double w, double h) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        activity.runOnUiThread(() -> {
            if (web != null && viewAdblock != adblock) destroyView();
            ensureView();
            place(x, y, w, h);
            web.setVisibility(View.VISIBLE);
            blocked = 0;
            web.clearHistory();
            web.loadUrl(url);
            web.requestFocus();
        });
    }

    /** load another page in the open site, keeping its back history (used by the search box) */
    @JavascriptInterface
    public void navigate(String url) {
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) return;
        activity.runOnUiThread(() -> { if (web != null) { web.loadUrl(url); web.requestFocus(); } });
    }

    @JavascriptInterface
    public void setBounds(double x, double y, double w, double h) {
        activity.runOnUiThread(() -> { if (web != null) place(x, y, w, h); });
    }

    @JavascriptInterface
    public void setVisible(boolean v) {
        activity.runOnUiThread(() -> {
            if (web == null) return;
            web.setVisibility(v && customView == null ? View.VISIBLE : View.INVISIBLE);
            if (v) web.requestFocus(); else appView.requestFocus();
        });
    }

    /** returns true when it handled the back press (exit fullscreen / page back) */
    @JavascriptInterface
    public boolean back() {
        if (customView != null) { activity.runOnUiThread(this::hideCustomView); return true; }
        if (web != null && canBack) { activity.runOnUiThread(() -> { if (web != null) web.goBack(); }); return true; }
        return false;
    }

    @JavascriptInterface public void forward() { activity.runOnUiThread(() -> { if (web != null && web.canGoForward()) web.goForward(); }); }
    @JavascriptInterface public void reload() { activity.runOnUiThread(() -> { if (web != null) web.reload(); }); }

    @JavascriptInterface
    public void close() {
        activity.runOnUiThread(() -> {
            hideCustomView();
            destroyView();
            canBack = false;
            appView.requestFocus();
        });
    }

    private void destroyView() {
        if (web == null) return;
        web.stopLoading();
        web.loadUrl("about:blank");
        ((ViewGroup) web.getParent()).removeView(web);
        web.destroy();
        web = null;
    }

    /* ---------------- internals ---------------- */
    private FrameLayout root() { return activity.findViewById(android.R.id.content); }

    private void place(double x, double y, double w, double h) {
        float d = activity.getResources().getDisplayMetrics().density;
        int[] a = new int[2], b = new int[2];
        appView.getLocationInWindow(a);
        root().getLocationInWindow(b);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(1, Math.round((float) w * d)), Math.max(1, Math.round((float) h * d)));
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.leftMargin = a[0] - b[0] + Math.round((float) x * d);
        lp.topMargin = a[1] - b[1] + Math.round((float) y * d);
        web.setLayoutParams(lp);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void ensureView() {
        if (web != null) return;
        viewAdblock = adblock;
        final boolean blocking = adblock;
        web = new WebView(activity);
        web.setBackgroundColor(Color.WHITE);
        // no long-press menus (keeps the site links private)
        web.setLongClickable(false);
        web.setOnLongClickListener(v -> true);
        web.setHapticFeedbackEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setSupportMultipleWindows(true);            // so pop-ups reach onCreateWindow (and get blocked)
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        // look like a normal mobile browser (some sites refuse WebViews)
        s.setUserAgentString(s.getUserAgentString().replace("; wv", "").replaceAll("Version/\\d+\\.\\d+ ", ""));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);

        if (blocking && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            try { WebViewCompat.addDocumentStartJavaScript(web, SHIELD_JS, Collections.singleton("*")); } catch (Exception ignored) {}
            try { WebViewCompat.addDocumentStartJavaScript(web, AD_KILL_JS, Collections.singleton("*")); } catch (Exception ignored) {}
        }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                if (blocking && isAd(req.getUrl().getHost())) {
                    blocked++;
                    return new WebResourceResponse("text/plain", "utf-8", 204, "Blocked", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                String sc = u.getScheme() == null ? "" : u.getScheme();
                if (blocking && isAd(u.getHost())) { blocked++; emit(); return true; }
                if (!sc.equals("http") && !sc.equals("https")) return true;   // intent://, market:// … stay inside
                return false;
            }
            @Override public void onPageStarted(WebView view, String url, Bitmap favicon) { loading = true; emit(); }
            @Override public void onPageFinished(WebView view, String url) {
                loading = false;
                if (blocking && !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(SHIELD_JS, null);
                if (blocking) view.evaluateJavascript(AD_KILL_JS, null);
                emit();
            }
            @Override public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) { emit(); }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                // a same-site link opened in a new tab loads in place; everything else is a pop-up → blocked
                WebView.HitTestResult hit = view.getHitTestResult();
                String target = hit != null ? hit.getExtra() : null;
                if (isUserGesture && target != null) {
                    String th = Uri.parse(target).getHost(), ch = Uri.parse(String.valueOf(view.getUrl())).getHost();
                    if (th != null && site(th).equals(site(ch)) && !(blocking && isAd(th))) { view.loadUrl(target); return false; }
                }
                blocked++; emit();
                return false;
            }
            @Override public void onShowCustomView(View v, CustomViewCallback cb) { showCustomView(v, cb); }
            @Override public void onHideCustomView() { hideCustomView(); }
            @Override public void onProgressChanged(WebView view, int p) { if (p == 100) emit(); }
        });

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(1, 1);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        root().addView(web, lp);
    }

    private void showCustomView(View v, WebChromeClient.CustomViewCallback cb) {
        if (customView != null) { cb.onCustomViewHidden(); return; }
        customView = v;
        customCallback = cb;
        v.setBackgroundColor(Color.BLACK);
        root().addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (web != null) web.setVisibility(View.INVISIBLE);
        lastOrientation = activity.getRequestedOrientation();
        if ("mobile".equals(BuildConfig.FLAVOR)) activity.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        activity.applyImmersive(true);
    }

    private void hideCustomView() {
        if (customView == null) return;
        root().removeView(customView);
        customView = null;
        if (customCallback != null) customCallback.onCustomViewHidden();
        customCallback = null;
        if (web != null) web.setVisibility(View.VISIBLE);
        activity.setRequestedOrientation(lastOrientation);
        if ("mobile".equals(BuildConfig.FLAVOR)) activity.applyImmersive(false);
    }

    private void emit() {
        if (web == null) return;
        canBack = web.canGoBack();
        String js = "window.__ibraCinema&&window.__ibraCinema({loading:" + loading + ",canBack:" + canBack + ",blocked:" + blocked + "})";
        appView.post(() -> appView.evaluateJavascript(js, null));
    }
}
