import UIKit
import Capacitor
import AVFoundation
import WebKit
// IBRATV — برمجة و تطوير ابراهيم الخزرجي

@UIApplicationMain
class AppDelegate: UIResponder, UIApplicationDelegate {

    var window: UIWindow?

    func application(_ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        // TV sound plays even with the silent switch on, and keeps playing in the background / PiP
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback, options: [])
        try? AVAudioSession.sharedInstance().setActive(true)
        return true
    }

    func applicationWillResignActive(_ application: UIApplication) {
        // Sent when the application is about to move from active to inactive state. This can occur for certain types of temporary interruptions (such as an incoming phone call or SMS message) or when the user quits the application and it begins the transition to the background state.
        // Use this method to pause ongoing tasks, disable timers, and invalidate graphics rendering callbacks. Games should use this method to pause the game.
    }

    func applicationDidEnterBackground(_ application: UIApplication) {
        // Use this method to release shared resources, save user data, invalidate timers, and store enough application state information to restore your application to its current state in case it is terminated later.
        // If your application supports background execution, this method is called instead of applicationWillTerminate: when the user quits.
    }

    func applicationWillEnterForeground(_ application: UIApplication) {
        // Called as part of the transition from the background to the active state; here you can undo many of the changes made on entering the background.
    }

    func applicationDidBecomeActive(_ application: UIApplication) {
        // Restart any tasks that were paused (or not yet started) while the application was inactive. If the application was previously in the background, optionally refresh the user interface.
    }

    func applicationWillTerminate(_ application: UIApplication) {
        // Called when the application is about to terminate. Save data if appropriate. See also applicationDidEnterBackground:.
    }

    func application(_ application: UIApplication,
                     configurationForConnecting connectingSceneSession: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        let config = UISceneConfiguration(name: "Default Configuration",
                                          sessionRole: connectingSceneSession.role)
        config.delegateClass = SceneDelegate.self
        return config
    }
}

// MARK: - السينما (native WKWebView overlay with ad & popup blocking)

class MainViewController: CAPBridgeViewController {
    override open func capacitorDidLoad() {
        bridge?.registerPluginInstance(CinemaPlugin())
    }
}

@objc(CinemaPlugin)
public class CinemaPlugin: CAPPlugin, CAPBridgedPlugin, WKNavigationDelegate, WKUIDelegate {
    public let identifier = "CinemaPlugin"
    public let jsName = "Cinema"
    public let pluginMethods: [CAPPluginMethod] = [
        CAPPluginMethod(name: "open", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "setBounds", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "setVisible", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "back", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "forward", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "reload", returnType: CAPPluginReturnPromise),
        CAPPluginMethod(name: "close", returnType: CAPPluginReturnPromise)
    ]

    private var web: WKWebView?
    private var rules: WKContentRuleList?
    private var adHosts = Set<String>()
    private var blocked = 0
    private var adblock = true          // requested for the next open
    private var viewAdblock = true      // mode the current WKWebView was built with
    private var observers: [NSKeyValueObservation] = []

    static let adSelectors = "ins.adsbygoogle, [id^='google_ads'], [id^='div-gpt-ad'], iframe[src*='doubleclick'], iframe[src*='googlesyndication'], [class*='popunder'], [id*='popunder'], [class*='ad-banner'], [id*='ad-banner'], [class*='advertis'], [id*='advertis'], div[data-ad-slot], amp-ad"
    static let shieldJS = "window.open = function(){ return null; };"
    // strips betting / bonus overlay ads injected into movie sites (keeps the real player)
    static let killJS = #"""
(function(){try{
  if(window.__ibraKill)return; window.__ibraKill=1;
  try{window.open=function(){return null};}catch(e){}

  // betting / bonus / casino ad signals (Arabic + English + brands). Deliberately
  // distinct from streaming words so real player servers are never touched.
  var KW=["بونص","بونس","مكافأ","تحويل الأموال","تحويل الاموال","اربح","إربح","الربح","راهن","رهان","رهانات",
    "كازينو","قمار","مراهنات","ربح المال","اسحب","إيداع","سحب فوري","مجاناً $","جايزة","جوائز نقدية","حوّل الأموال",
    "bonus","casino","betting","\\bbet\\b","jackpot","deposit","wager","gambl","roulette","slots","freebet","promo code",
    "1xbet","melbet","1win","linebet","betwinner","parimatch","888","22bet","mostbet","betway","stake","pin-up","pinup","jeetbuzz","babu88"];
  var KRX=new RegExp(KW.join("|"),"i");
  // hosts of known ad / betting networks that slip past the host list
  var HRX=/(doubleclick|googlesyndication|adservice|popads|popcash|propellerads|adsterra|hilltopads|exoclick|juicyads|trafficjunky|clickadu|adnxs|onclickmega|mgid|revcontent|outbrain|taboola|1xbet|melbet|1win|linebet|betwinner|mostbet|22bet|parimatch|bet365|stake\.)/i;
  // player hosts that MUST stay (the real video). extend freely.
  var SAFE=/(mixdrop|mp4upload|okstream|playmogo|dood|streamtape|vidsrc|voe\.|filemoon|streamwish|vidmoly|uqload|netu|fembed|youtube|youtu\.be|ok\.ru|dailymotion|sendvid|govid|vk\.com|wolfin|dmcdn)/i;

  function hasPlayer(el){
    if(!el||!el.querySelector)return false;
    if(el.matches&&el.matches("video,audio"))return true;
    if(el.querySelector("video,audio"))return true;
    var f=el.querySelectorAll?el.querySelectorAll("iframe"):[];
    for(var i=0;i<f.length;i++){var s=f[i].src||"";if(SAFE.test(s))return true;}
    return false;
  }
  function adSignal(el){
    if(!el||el.nodeType!==1)return false;
    if(el.tagName==="IFRAME"||el.tagName==="A"){var s=(el.src||el.href||"");if(HRX.test(s))return true;}
    var t=(el.innerText||el.textContent||"");
    if(t.length>600)return false;            // long text = real content, not a banner
    if(KRX.test(t))return true;
    var a=(el.className&&el.className.baseVal!==undefined?el.className.baseVal:el.className)||"";
    var id=el.id||"";
    if(KRX.test(a+" "+id))return true;
    var links=el.querySelectorAll?el.querySelectorAll("a[href],iframe[src]"):[];
    for(var i=0;i<links.length;i++){var u=links[i].getAttribute("href")||links[i].getAttribute("src")||"";if(HRX.test(u))return true;}
    return false;
  }
  function overlayish(el){
    try{var c=getComputedStyle(el);
      if(c.position!=="fixed"&&c.position!=="absolute"&&c.position!=="sticky")return false;
      var z=parseInt(c.zIndex,10)||0;
      var r=el.getBoundingClientRect();
      var big=r.width*r.height>40000;             // sizeable box
      return (z>=1000)||big;
    }catch(e){return false;}
  }
  function kill(el){
    if(!el||el.nodeType!==1||el===document.body||el===document.documentElement)return;
    if(hasPlayer(el))return;
    try{el.remove();}catch(e){try{el.style.setProperty("display","none","important");}catch(_){}}
  }
  // for a flagged node, climb to the overlay wrapper (but stop before the player / body)
  function target(el){
    var n=el,hops=0;
    while(n&&n.parentElement&&hops<6){
      if(n.parentElement===document.body||n.parentElement===document.documentElement)break;
      if(overlayish(n))return n;
      if(hasPlayer(n.parentElement))break;
      n=n.parentElement;hops++;
    }
    return overlayish(el)?el:el;
  }
  function scan(root){
    try{
      var nodes=(root||document).querySelectorAll("iframe,a,div,section,aside,ins");
      for(var i=0;i<nodes.length;i++){var el=nodes[i];
        if(hasPlayer(el))continue;
        if(adSignal(el)){var t=target(el);if(!hasPlayer(t))kill(t);}
      }
    }catch(e){}
  }
  function pass(){scan(document);}
  var mo=new MutationObserver(function(m){
    for(var i=0;i<m.length;i++){var ad=m[i].addedNodes;for(var j=0;j<ad.length;j++){var n=ad[j];
      if(n.nodeType!==1)continue;
      if(hasPlayer(n))continue;
      if(adSignal(n)){var t=target(n);if(!hasPlayer(t))kill(t);} else scan(n);
    }}
  });
  function start(){try{mo.observe(document.documentElement,{childList:true,subtree:true});}catch(e){} pass();}
  if(document.body)start(); else document.addEventListener("DOMContentLoaded",start);
  var n=0,iv=setInterval(function(){pass();if(++n>20)clearInterval(iv);},700); // first ~14s, then stop
}catch(e){}})();

"""#

    override public func load() {
        if let path = Bundle.main.path(forResource: "adblock-hosts", ofType: "txt", inDirectory: "public"),
           let text = try? String(contentsOfFile: path, encoding: .utf8) {
            for raw in text.split(separator: "\n") {
                let h = raw.trimmingCharacters(in: .whitespaces).lowercased()
                if !h.isEmpty && !h.hasPrefix("#") { adHosts.insert(h) }
            }
        }
    }

    private func isAd(_ host: String?) -> Bool {
        guard var h = host?.lowercased() else { return false }
        while !h.isEmpty {
            if adHosts.contains(h) { return true }
            guard let dot = h.firstIndex(of: ".") else { break }
            h = String(h[h.index(after: dot)...])
        }
        return false
    }

    private func site(_ host: String?) -> String {
        let parts = (host ?? "").split(separator: ".")
        return parts.count < 2 ? (host ?? "") : parts.suffix(2).joined(separator: ".")
    }

    private func compileRules(_ done: @escaping () -> Void) {
        if rules != nil || adHosts.isEmpty { done(); return }
        var arr: [[String: Any]] = []
        for h in adHosts {
            let escaped = NSRegularExpression.escapedPattern(for: h)
            arr.append(["trigger": ["url-filter": "^[^:]+://+([^:/]+\\.)?" + escaped + "[:/]"], "action": ["type": "block"]])
        }
        arr.append(["trigger": ["url-filter": ".*"], "action": ["type": "css-display-none", "selector": CinemaPlugin.adSelectors]])
        guard let data = try? JSONSerialization.data(withJSONObject: arr), let json = String(data: data, encoding: .utf8) else { done(); return }
        WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "ibratv-adblock", encodedContentRuleList: json) { list, _ in
            self.rules = list
            done()
        }
    }

    private func frameFor(_ call: CAPPluginCall) -> CGRect {
        let x = call.getDouble("x") ?? 0, y = call.getDouble("y") ?? 0
        let w = call.getDouble("w") ?? 100, h = call.getDouble("h") ?? 100
        let o = bridge?.webView?.frame.origin ?? .zero
        return CGRect(x: o.x + CGFloat(x), y: o.y + CGFloat(y), width: CGFloat(w), height: CGFloat(h))
    }

    private func ensureView(_ done: @escaping (WKWebView) -> Void) {
        if let w = web, viewAdblock == adblock { done(w); return }
        if let w = web { observers = []; w.stopLoading(); w.removeFromSuperview(); web = nil }
        let blocking = adblock
        compileRules {
            let cfg = WKWebViewConfiguration()
            cfg.allowsInlineMediaPlayback = true
            cfg.mediaTypesRequiringUserActionForPlayback = []
            cfg.allowsPictureInPictureMediaPlayback = true
            if blocking {
                if let r = self.rules { cfg.userContentController.add(r) }
                cfg.userContentController.addUserScript(WKUserScript(source: CinemaPlugin.shieldJS, injectionTime: .atDocumentStart, forMainFrameOnly: false))
                cfg.userContentController.addUserScript(WKUserScript(source: CinemaPlugin.killJS, injectionTime: .atDocumentStart, forMainFrameOnly: false))
            }
            let w = WKWebView(frame: .zero, configuration: cfg)
            w.navigationDelegate = self
            w.uiDelegate = self
            w.allowsBackForwardNavigationGestures = true
            w.allowsLinkPreview = false   // no link previews / share sheet with the URL
            w.backgroundColor = .white
            w.customUserAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
            self.observers = [
                w.observe(\.isLoading, options: [.new]) { [weak self] _, _ in self?.emit() },
                w.observe(\.canGoBack, options: [.new]) { [weak self] _, _ in self?.emit() }
            ]
            if let host = self.bridge?.webView, let sup = host.superview { sup.addSubview(w) }
            self.web = w
            self.viewAdblock = blocking
            done(w)
        }
    }

    private func emit() {
        guard let w = web else { return }
        notifyListeners("state", data: ["loading": w.isLoading, "canBack": w.canGoBack, "blocked": blocked])
    }

    @objc func open(_ call: CAPPluginCall) {
        guard let s = call.getString("url"), let url = URL(string: s) else { call.reject("bad url"); return }
        adblock = call.getBool("adblock") ?? true
        DispatchQueue.main.async {
            let frame = self.frameFor(call)
            self.ensureView { w in
                w.frame = frame
                w.isHidden = false
                self.blocked = 0
                w.load(URLRequest(url: url))
                call.resolve()
            }
        }
    }

    @objc func setBounds(_ call: CAPPluginCall) {
        DispatchQueue.main.async { self.web?.frame = self.frameFor(call); call.resolve() }
    }

    @objc func setVisible(_ call: CAPPluginCall) {
        let v = call.getBool("visible") ?? true
        DispatchQueue.main.async { self.web?.isHidden = !v; call.resolve() }
    }

    @objc func back(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            let can = self.web?.canGoBack ?? false
            if can { self.web?.goBack() }
            call.resolve(["handled": can])
        }
    }

    @objc func forward(_ call: CAPPluginCall) { DispatchQueue.main.async { self.web?.goForward(); call.resolve() } }
    @objc func reload(_ call: CAPPluginCall) { DispatchQueue.main.async { self.web?.reload(); call.resolve() } }

    @objc func close(_ call: CAPPluginCall) {
        DispatchQueue.main.async {
            self.observers = []
            self.web?.stopLoading()
            self.web?.removeFromSuperview()
            self.web = nil
            call.resolve()
        }
    }

    // pop-ups: a same-site link opens in place, anything else is blocked
    public func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        let dst = navigationAction.request.url?.host
        if navigationAction.navigationType == .linkActivated, site(dst) == site(webView.url?.host), !(viewAdblock && isAd(dst)) {
            webView.load(navigationAction.request)
        } else {
            blocked += 1
            emit()
        }
        return nil
    }

    public func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let url = navigationAction.request.url
        let scheme = url?.scheme?.lowercased() ?? ""
        if viewAdblock && isAd(url?.host) { blocked += 1; emit(); decisionHandler(.cancel); return }
        if scheme != "http" && scheme != "https" && scheme != "about" && scheme != "blob" && scheme != "data" { decisionHandler(.cancel); return }
        decisionHandler(.allow)
    }

    public func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) { emit() }
    public func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { emit() }
}
