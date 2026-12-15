package com.six0k.space

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Native side of the chrome.* bridge inside the MSP2 web view.
 *
 * Mirrors ios-tweak/XbTweakBridge.m (and therefore the handlers of bg.js):
 *   xb:boot, xb:pack, xb:catalog, xb:home, xb:prefetch, xb:input,
 *   xb:injectMain, xb-clipboard-write, xbAgSchedule, xbAgClear
 *
 * JS reaches this object through `window.XbAndroidBridge` (a
 * JavascriptInterface). bridge.js talks to
 * `window.webkit.messageHandlers.xbBridge`, so a tiny shim installed at
 * document start forwards that object to this interface — the web scripts
 * themselves stay byte-identical to the iOS/extension builds.
 *
 * Message flow:
 *   JS -> native:  XbAndroidBridge.postMessage(JSON {kind, id, msg/docId/text})
 *   native -> JS:  window.__xbBridgeResolve(id, result)
 *                  window.__xbBridgeDispatch(event)
 */
class XbBridge(
    private val activity: Activity,
    private val webView: WebView
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val jsonCache = mutableMapOf<String, Any>()
    private val textCache = mutableMapOf<String, String>()

    /** Set by MainActivity when WebViewCompat document-start is available. */
    @Volatile
    var documentStartAvailable: Boolean = true

    @Volatile
    private var injectedDocId: String? = null

    /** True once app.js was handed to the page for the current document. */
    @Volatile
    private var appInjected: Boolean = false

    private var wakeRunnable: Runnable? = null
    private var appFallbackRunnable: Runnable? = null

    /** Last token reported by the auth sniffer (value never logged). */
    @Volatile
    private var capturedAt: String? = null

    @Volatile
    private var capturedRt: String = ""

    /**
     * Android-only auth capture (not part of the shared web scripts):
     * stub.js only sniffs Bearer tokens on fetch() and the login token
     * response. The game API runs on XHR, so on loads where the stub missed
     * the login fetch (document-start timing race on Android) the token was
     * never captured and the panel stayed OFFLINE — except on the lucky
     * load where the stub won the race and __xb_sess persisted.
     * This sniffer hooks XHR setRequestHeader (same sessionStorage payload
     * + __xbAuth/__xbNeedCore posts as stub.js) and also harvests an already
     * persisted token from web storage. Installed natively before boot.js,
     * i.e. before the game's API calls happen.
     */
    private val authSniffJs = """
        (function(){try{
        if(window.__xbAuthSniff)return;window.__xbAuthSniff=1;
        function save(at){
          try{
            at=String(at||'').trim().replace(/^Bearer\s+/i,'');
            if(!at||at.length<20)return;
            var cur=null;try{cur=JSON.parse(sessionStorage.getItem('__xb_sess')||'null');}catch(e){}
            var changed=!cur||cur.at!==at;
            var rt=(cur&&cur.rt)||'';
            if(changed){
              sessionStorage.setItem('__xb_sess',JSON.stringify({at:at,rt:rt,ts:Date.now()}));
            }
            // Hand the token to the native side: app.js deletes __xb_sess on
            // startup and only accepts LIVE __xbAuth messages, so a token
            // captured before app.js loaded must be replayed by native right
            // after the core evaluated (see replayCapturedToken). Guard on the
            // value so repeated Bearer headers stay silent.
            if(window.__xbAuthSentToNative!==at){
              window.__xbAuthSentToNative=at;
              try{window.webkit.messageHandlers.xbBridge.postMessage({kind:'auth',at:at,rt:rt});}catch(e){}
            }
            if(window.__xbMain){
              // Core is live: deliver once per token value. Later XHR captures
              // of the same token stay silent (no message spam).
              if(window.__xbAuthPostedFor!==at){
                window.__xbAuthPostedFor=at;
                window.postMessage({__xbAuth:1,at:at,rt:rt},'*');
              }
            }else{
              window.postMessage({__xbAuth:1,at:at,rt:rt},'*');
              window.postMessage({__xbNeedCore:1,why:'auth-sniff'},'*');
            }
          }catch(e){}
        }
        try{
          var origSet=XMLHttpRequest.prototype.setRequestHeader;
          XMLHttpRequest.prototype.setRequestHeader=function(h,v){
            try{if(h&&String(h).toLowerCase()==='authorization'&&v&&/^Bearer\s+/i.test(String(v)))save(v);}catch(e){}
            return origSet.apply(this,arguments);
          };
        }catch(e){}
        // stub.js announces every captured token as a window message
        // ({__xbAuth:1,at:..}). On iOS app.js is already listening at that
        // moment; on Android app.js loads later (play gate), so the message
        // used to fall on the floor and the panel stayed OFFLINE even though
        // the token HAD been sniffed. Forward those messages to native, which
        // keeps the token and replays it once the core is live.
        try{
          window.addEventListener('message',function(ev){
            try{
              if(ev.source!==window)return;
              var d=ev.data;
              if(!d||typeof d!=='object'||!d.__xbAuth||!d.at)return;
              var at=String(d.at||'').trim(),rt=String(d.rt||'');
              if(at.length<20)return;
              try{window.webkit.messageHandlers.xbBridge.postMessage({kind:'auth',at:at,rt:rt});}catch(e){}
            }catch(e){}
          });
        }catch(e){}
        try{
          var found=null;
          function dig(v,depth){
            if(!v||depth>3||found)return;
            if(typeof ArrayBuffer!=='undefined'&&v instanceof ArrayBuffer)v=new Uint8Array(v);
            if(typeof Uint8Array!=='undefined'&&v instanceof Uint8Array){
              if(v.byteLength<262144){
                try{
                  var s=new TextDecoder('utf-8').decode(v);
                  var m=s.match(/eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/);
                  if(m)found=m[0];
                }catch(e){}
              }
              return;
            }
            if(typeof v==='string'){
              if(/^eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\./.test(v)&&v.length>40)found=v;
              return;
            }
            if(typeof v==='object'){
              for(var k in v){
                if(found)break;
                var lk=String(k).toLowerCase();
                if(lk==='access_token'||lk==='accesstoken'||lk==='token'||lk==='jwt'){
                  var t=v[k];
                  if(typeof t==='string'&&t.length>20){found=t;break;}
                }
                dig(v[k],depth+1);
              }
            }
          }
          function scan(store){
            for(var i=0;i<store.length&&!found;i++){
              var k=store.key(i),v=store.getItem(k);
              if(!v||/waf/i.test(k)||(/__xb/.test(k)&&k!=='__xb_sess'))continue;
              try{dig(JSON.parse(v),0);}catch(e){}
              if(!found&&/^eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\./.test(v)&&v.length>40)found=v;
              if(!found&&/token|auth|jwt|access|session/i.test(k)&&v.length>=20&&!/[\s\"'{}]/.test(v))found=v;
            }
          }
          scan(localStorage);if(!found)scan(sessionStorage);
          if(found)save(found);
        }catch(e){}
        }catch(e){}})();
    """.trimIndent()

    @Volatile
    private var messageCount: Int = 0

    // region Script assets

    private fun assetText(name: String): String {
        synchronized(textCache) {
            textCache[name]?.let { return it }
            val text = activity.assets.open("xbtweak/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
            textCache[name] = text
            return text
        }
    }

    private fun assetBytes(name: String): ByteArray {
        return activity.assets.open("xbtweak/$name").use { it.readBytes() }
    }

    /** Host gate: only run the script on moviestarplanet2.com (like iOS). */
    private fun hostGated(source: String): String {
        return "(function(){try{" +
            "var h=String(location.hostname||'').toLowerCase();" +
            "if(!(h==='moviestarplanet2.com'||/\\.moviestarplanet2\\.com$/.test(h)))return;" +
            "}catch(e){return;}\n" + source + "\n})();"
    }

    fun documentStartScript(): String {
        // Android shim: make `window.webkit.messageHandlers.xbBridge` exist
        // and forward to the JavascriptInterface.
        val shim = """
            (function(){try{
            var w=window.webkit||(window.webkit={});
            if(!w.messageHandlers)w.messageHandlers={};
            if(!w.messageHandlers.xbBridge){
              w.messageHandlers.xbBridge={postMessage:function(p){
                try{window.XbAndroidBridge.postMessage(JSON.stringify(p));}catch(e){}
              }};
            }
            }catch(e){}})();
        """.trimIndent()

        // Report uncaught page errors to logcat (same trap as on iOS).
        val errorTrap = """
            (function(){
            if(window.__xbErrTrap)return;window.__xbErrTrap=1;
            function send(m){try{window.webkit.messageHandlers.xbBridge.postMessage({kind:'log',text:m});}catch(e){}}
            window.addEventListener('error',function(e){
              send('JS-ERROR '+(e&&e.message||'?')+' @'+(e&&e.filename||'')+':'+(e&&e.lineno||0));});
            window.addEventListener('unhandledrejection',function(e){
              var r=e&&e.reason;
              send('JS-REJECT '+(r&&r.message?r.message:String(r)));});
            })();
        """.trimIndent()

        // Ping at the end: if this shows up in logcat ("JS: DOCSTART ok"),
        // the document-start bundle really ran. Absence = fallback territory.
        val ping =
            "(function(){try{window.webkit.messageHandlers.xbBridge.postMessage(" +
                "{kind:'log',text:'DOCSTART ok'});}catch(e){}})();"

        return listOf(
            hostGated(errorTrap),
            hostGated(shim),
            hostGated(assetText("bridge.js")),
            // xbhook.js gates itself (host check + inject request).
            assetText("xbhook.js"),
            hostGated(assetText("seed.js")),
            hostGated(assetText("stub.js")),
            hostGated(ping)
        ).joinToString("\n")
    }

    /**
     * Always (re-)evaluates the document-start bundle on page start. When
     * document-start worked, every script's guard (window.__xbBridgeShim,
     * __xbTweakHost, __xbStub, __xbErrTrap) makes this a no-op. When it did
     * not run (unsupported provider, missed registration), this is what
     * installs bridge + xbhook + stub early enough to capture the session
     * token — without it the panel stays OFFLINE. The bundle is tiny
     * (~10 KB), so the extra evaluate per navigation is harmless.
     */
    fun injectDocumentStartFallback(url: String?) {
        if (!hostIsMsp(url)) return
        Log.i(TAG, "onPageStarted bundle evaluated for $url (docStartAvailable=$documentStartAvailable)")
        evaluate(documentStartScript())
    }

    fun recheckInjection(url: String?) {
        if (!hostIsMsp(url)) return
        evaluate(
            "(function(){try{return (window.__xbStub?'yes':'no')+'|'+" +
                "(window.__xbMain?'core':'-');}catch(e){return 'err';}})()"
        ) { raw ->
            val result = raw?.trim()?.trim('"') ?: ""
            Log.i(TAG, "JS: page probe stub/core=$result ($url)")
            if (!result.startsWith("yes")) {
                Log.i(TAG, "bundle missing after commit — re-injecting")
                evaluate(documentStartScript())
            }
        }
    }

    fun hostIsMsp(url: String?): Boolean {
        if (url.isNullOrEmpty()) return false
        val host = try {
            Uri.parse(url).host?.lowercase(Locale.US)
        } catch (e: Exception) {
            null
        } ?: return false
        val h = host.trimEnd('.')
        return h == "moviestarplanet2.com" || h.endsWith(".moviestarplanet2.com")
    }

    // endregion

    // region JS plumbing

    private fun evaluate(js: String, callback: ValueCallback<String>? = null) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            webView.evaluateJavascript(js, callback)
        } else {
            mainHandler.post { webView.evaluateJavascript(js, callback) }
        }
    }

    private fun resolve(msgId: String?, reply: JSONObject) {
        if (msgId.isNullOrEmpty()) return
        try {
            val payload = reply.toString()
            val js = "window.__xbBridgeResolve(" +
                JSONObject.quote(msgId) + ", JSON.parse(" + JSONObject.quote(payload) + "));"
            evaluate(js)
        } catch (e: Exception) {
            // Never let a reply break the page; JS will time out instead.
            Log.e(TAG, "resolve($msgId) failed", e)
        }
    }

    private fun pushEvent(event: JSONObject) {
        try {
            val js = "window.__xbBridgeDispatch(JSON.parse(" + JSONObject.quote(event.toString()) + "));"
            evaluate(js)
        } catch (e: Exception) {
            Log.e(TAG, "pushEvent failed", e)
        }
    }

    // endregion

    // region JavascriptInterface entry point

    /**
     * Cheap sanity filter so bot-protection/analytics values never end up in
     * the token slot (aws-waf-token is JWT-shaped and was harvested by mistake
     * before). Values are never logged.
     */
    private fun plausibleToken(value: String?): Boolean {
        val v = value?.trim().orEmpty()
        if (v.length < 20) return false
        if (v.contains("awswaf", ignoreCase = true)) return false
        if (v.any { it.isWhitespace() }) return false
        return true
    }

    /**
     * Central token sink for every channel: the JS auth sniffer, stub.js
     * window messages and — the important one on Android — the native
     * `Authorization: Bearer …` header of game API requests, read in
     * [MainActivity]'s `shouldInterceptRequest`.
     *
     * The game does not always issue its auth traffic through the page's
     * fetch/XHR hooks (Unity can run its networking in another JS realm), so
     * the native header is the only reliable capture point. The value is
     * persisted app-privately and never logged.
     */
    fun captureToken(at: String?, rt: String?) {
        val token = at?.trim().orEmpty()
        if (!plausibleToken(token)) return
        synchronized(this) {
            if (token == capturedAt) return
            capturedAt = token
            if (!rt.isNullOrEmpty()) capturedRt = rt
        }
        try {
            activity.getSharedPreferences("xb_auth_v2", Context.MODE_PRIVATE)
                .edit()
                .putString("at", token)
                .putString("rt", capturedRt)
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "persist token failed", e)
        }
        Log.i(TAG, "STAGE auth:captured len=${token.length}")
        // Core not loaded yet (play gate pending): start it so the replay
        // after app.js has a listener to talk to.
        mainHandler.post {
            if (!appInjected && injectedDocId != null) injectApp()
        }
    }

    /**
     * Called on Android's JavaBridge thread — never touch the WebView here,
     * always hop to the main thread first.
     */
    @JavascriptInterface
    fun postMessage(payloadJson: String) {
        val body = try {
            JSONObject(payloadJson)
        } catch (e: Exception) {
            Log.e(TAG, "bad bridge payload: $payloadJson", e)
            return
        }
        mainHandler.post { handleEnvelope(body) }
    }

    private fun handleEnvelope(body: JSONObject) {
        when (body.optString("kind")) {
            "inject" -> injectTool(body.optString("docId").ifEmpty { "(native)" })
            "log" -> Log.i(TAG, "JS: " + body.optString("text"))
            "auth" -> captureToken(body.optString("at"), body.optString("rt"))
            "sendMessage" -> {
                val msgId = body.optString("id")
                val msg = body.optJSONObject("msg") ?: JSONObject()
                val type = msg.optString("type")
                synchronized(this) {
                    messageCount += 1
                    if (messageCount <= 15) Log.i(TAG, "STAGE bridge:msg #$messageCount $type")
                }
                val reply = { result: JSONObject -> resolve(msgId, result) }
                try {
                    handleMessage(msg, reply)
                } catch (e: Exception) {
                    // A bridge handler must never take the app down.
                    Log.e(TAG, "bridge handler $type threw", e)
                    try {
                        reply(JSONObject().put("ok", false).put("error", "exception"))
                    } catch (nested: Exception) {
                        Log.e(TAG, "error reply failed", nested)
                    }
                }
            }
        }
    }

    // endregion

    // region Message router (mirrors bg.js / XbTweakBridge.m)

    private fun handleMessage(msg: JSONObject, reply: (JSONObject) -> Unit) {
        when (msg.optString("type")) {
            "xb:boot" -> reply(
                JSONObject()
                    .put("ok", true)
                    .put("homes", JSONArray())
                    .put("questions", JSONObject())
                    .put("emojis", JSONObject.NULL)
                    .put("deferred", true)
            )

            "xb:pack" -> {
                val d3 = jsonAny("d3.json")
                if (d3 is JSONObject) reply(JSONObject().put("ok", true).put("emojis", d3))
                else reply(JSONObject().put("ok", false).put("error", "emojis-not-found"))
            }

            "xb:catalog" -> {
                val d2 = jsonAny("d2.json")
                reply(
                    JSONObject()
                        .put("ok", true)
                        .put("homes", homesLight())
                        .put("questions", if (d2 is JSONObject) d2 else JSONObject())
                )
            }

            "xb:home" -> {
                val home = homeFullByName(msg.opt("name"))
                if (home != null && home.optString("bson_data").isNotEmpty()) {
                    reply(JSONObject().put("ok", true).put("home", home))
                } else {
                    reply(JSONObject().put("ok", false).put("error", "home-not-found"))
                }
            }

            "xb:prefetch" -> {
                val packs = msg.optJSONArray("packs") ?: JSONArray().put("d1").put("d2")
                for (i in 0 until packs.length()) {
                    val key = packs.optString(i).lowercase(Locale.US)
                    when (key) {
                        "d1", "homes" -> jsonAny("d1.json")
                        "d2", "questions" -> jsonAny("d2.json")
                        "d3", "emojis" -> jsonAny("d3.json")
                    }
                }
                reply(JSONObject().put("ok", true))
            }

            "xb-clipboard-write" -> {
                val text = msg.optString("text")
                if (text.isEmpty()) {
                    reply(JSONObject().put("ok", false))
                } else {
                    val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("xb", text))
                    reply(JSONObject().put("ok", true))
                }
            }

            "xbAgSchedule" -> {
                val whenMs = msg.optDouble("when", 0.0)
                val nowMs = System.currentTimeMillis().toDouble()
                val seconds = if (whenMs > nowMs + 300.0) (whenMs - nowMs) / 1000.0 else 0.8
                scheduleWakeAfter(seconds)
                reply(JSONObject().put("ok", true))
            }

            "xbAgClear" -> {
                cancelWake()
                reply(JSONObject().put("ok", true))
            }

            "xb:injectMain" -> {
                // boot.js play/auth gate fired: now (and only now) app.js.
                injectApp()
                reply(JSONObject().put("ok", true).put("via", "android"))
            }

            "xb:input" -> handleInput(msg, reply)

            else -> reply(JSONObject().put("ok", false).put("error", "unsupported"))
        }
    }

    private fun handleInput(msg: JSONObject, reply: (JSONObject) -> Unit) {
        when (msg.optString("op")) {
            "click" -> {
                val x = msg.optDouble("x", 0.0)
                val y = msg.optDouble("y", 0.0)
                val js = String.format(
                    Locale.US,
                    "(function(){try{" +
                        "var el=document.elementFromPoint(%f,%f);if(!el)return false;" +
                        "var o={bubbles:true,cancelable:true,clientX:%f,clientY:%f,view:window};" +
                        "['mousedown','mouseup','click'].forEach(function(t){" +
                        "try{el.dispatchEvent(new MouseEvent(t,o));}catch(e){}" +
                        "});" +
                        "return true;}catch(e){return false;}})()",
                    x, y, x, y
                )
                evaluate(js) { reply(JSONObject().put("ok", true).put("via", "js")) }
            }

            "attach", "detach" -> reply(JSONObject().put("ok", true).put("via", "none"))

            else -> reply(JSONObject().put("ok", false).put("error", "unsupported-op"))
        }
    }

    private fun scheduleWakeAfter(seconds: Double) {
        cancelWake()
        val runnable = Runnable {
            wakeRunnable = null
            pushEvent(JSONObject().put("type", "xbAgWake"))
        }
        wakeRunnable = runnable
        mainHandler.postDelayed(runnable, (seconds.coerceAtLeast(0.05) * 1000).toLong())
    }

    private fun cancelWake() {
        wakeRunnable?.let { mainHandler.removeCallbacks(it) }
        wakeRunnable = null
    }

    // endregion

    // region Data packs

    private fun jsonAny(filename: String): Any? {
        synchronized(jsonCache) {
            jsonCache[filename]?.let { return it }
            val text = try {
                assetText(filename)
            } catch (e: Exception) {
                Log.e(TAG, "cannot read asset $filename", e)
                return null
            }
            val parsed: Any = try {
                val trimmed = text.trimStart()
                if (trimmed.startsWith("[")) JSONArray(text) else JSONObject(text)
            } catch (e: Exception) {
                Log.e(TAG, "invalid JSON in $filename", e)
                return null
            }
            jsonCache[filename] = parsed
            return parsed
        }
    }

    private fun homesLight(): JSONArray {
        val out = JSONArray()
        val d1 = jsonAny("d1.json") as? JSONArray ?: return out
        for (i in 0 until d1.length()) {
            val home = d1.optJSONObject(i) ?: continue
            val bson = home.optString("bson_data")
            out.put(
                JSONObject()
                    .put("name", home.optString("name"))
                    .put("bundled", true)
                    .put("hasBson", bson.isNotEmpty())
                    .put("hasImg", home.optString("img").isNotEmpty())
                    .put("img", "")
            )
        }
        return out
    }

    private fun homeFullByName(nameObject: Any?): JSONObject? {
        val key = (nameObject as? String)?.trim() ?: return null
        if (key.isEmpty()) return null
        val d1 = jsonAny("d1.json") as? JSONArray ?: return null
        for (i in 0 until d1.length()) {
            val home = d1.optJSONObject(i) ?: continue
            if (home.optString("name") == key) {
                return JSONObject()
                    .put("name", home.optString("name"))
                    .put("img", if (home.opt("img") is String) home.optString("img") else "")
                    .put("bson_data", if (home.opt("bson_data") is String) home.optString("bson_data") else "")
                    .put("bundled", true)
            }
        }
        return null
    }

    // endregion

    // region Injection

    fun injectTool(docId: String) {
        val documentKey = docId.ifEmpty { "(native)" }
        synchronized(this) {
            if (injectedDocId == documentKey) return
            injectedDocId = documentKey
            appInjected = false
            // Preload the persisted token from an earlier capture (if any):
            // restored-session loads may expose no sniffable token at all.
            try {
                val prefs = activity.getSharedPreferences("xb_auth_v2", Context.MODE_PRIVATE)
                val stored = prefs.getString("at", null)
                capturedAt = if (plausibleToken(stored)) stored else null
                capturedRt = prefs.getString("rt", "") ?: ""
            } catch (e: Exception) {
                capturedAt = null
                capturedRt = ""
            }
        }
        appFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        appFallbackRunnable = null

        val appSource = try {
            assetText("app.js")
        } catch (e: Exception) {
            Log.e(TAG, "app.js missing — cannot inject tool", e)
            synchronized(this) { injectedDocId = null }
            return
        }

        // Which app.js is this? The new design carries the
        // xb-ios-transparent-head marker (patched into the shipped app.js).
        val newDesign = appSource.contains("xb-ios-transparent-head") ||
            appSource.contains(".xb-fab-ring")
        Log.i(
            TAG,
            "STAGE js:app-asset ${appSource.toByteArray(Charsets.UTF_8).size} bytes, " +
                "design=${if (newDesign) "NEW" else "OLD"} (app.js deferred to play gate)"
        )
        Log.i(TAG, "injecting tool (document $documentKey)")

        // Seed the default panel background first: app.js reads it
        // synchronously (xbLoadPanelBgSync) while building the panel.
        seedDefaultPanelBackground {
            // Order matters: boot.js BEFORE authsniff, so boot's message
            // listener exists when the sniffer posts __xbNeedCore (posting
            // first was why the earlier gate version never fired). app.js is
            // deliberately NOT in this chain: parsing its 10 MB on the login
            // page starves Unity's wasm heap at the plaza-load peak
            // (abort("OOM")). boot.js asks for the heavy core via
            // xb:injectMain after its play/auth gate — see injectApp().
            runScripts(listOf("seed.js", "stub.js", "boot.js", "authsniff"), 0)
        }

        // Safety net: if boot's gate never fires (e.g. restored session with
        // no loading text), inject app.js after 90 s anyway.
        val fallback = Runnable {
            if (!appInjected) {
                Log.i(TAG, "play gate timeout — injecting app.js via fallback")
                injectApp()
            }
        }
        appFallbackRunnable = fallback
        mainHandler.postDelayed(fallback, 90_000)
    }

    /**
     * Injects app.js (once per document) after boot.js's play/auth gate
     * fired (xb:injectMain). Delayed by a few seconds past the gate: at that
     * moment Unity is loading the plaza scene (wasm heap peak), and parsing
     * 10 MB of tool JS into the same renderer can abort it with
     * abort("OOM"). boot.js re-delivers its payload to the late core when it
     * announces itself (__xbNeedBoot), so the delay is safe for the handshake.
     */
    fun injectApp() {
        synchronized(this) {
            if (appInjected) return
            appInjected = true
        }
        appFallbackRunnable?.let { mainHandler.removeCallbacks(it) }
        appFallbackRunnable = null
        Log.i(TAG, "STAGE inject:app scheduled (play gate fired)")
        mainHandler.postDelayed({
            seedDefaultPanelBackground {
                waitForPageComplete(0) {
                    evaluateScript("app.js") {
                        // app.js deleted __xb_sess during its startup and only
                        // listens for live __xbAuth messages now — replay the
                        // captured token a few times (see replayCapturedToken).
                        scheduleTokenReplays()
                    }
                }
            }
        }, 8000)
    }

    /**
     * Re-delivers the captured token to the freshly loaded core. app.js
     * deletes __xb_sess on startup and only accepts live __xbAuth messages,
     * and the replay races the core's listener registration, so it runs a
     * few times (0 s / 4 s / 12 s / 30 s). NOTE: __xbTokenSrc cannot be used
     * as a stop signal — the core sets it on ANY window message (boot
     * envelopes included), which is why an earlier version's replay always
     * short-circuited to "already" and never delivered anything. The replay
     * script scans web storage itself (deeply, incl. nested JSON) — the
     * sniff-time scan ran before login, when nothing was stored yet — and
     * falls back to the natively captured/cookie token.
     */
    private fun replayCapturedToken() {
        if (capturedAt.isNullOrEmpty()) harvestCookieToken()
        val atLiteral = capturedAt?.let { JSONObject.quote(it) } ?: "null"
        val rtLiteral = JSONObject.quote(capturedRt)
        // Synchronous part: deep web-storage scan (JSON digging + JWT-shaped
        // or token-named raw values), then the native literal as fallback.
        // If still nothing: log the storage/IDB key names (diagnostics) and
        // harvest IndexedDB asynchronously (bounded), posting __xbAuth and
        // reporting back to native as soon as a candidate shows up.
        val js = "(function(){try{" +
            // Stop only on the core's real acceptance signal: an() sets
            // __xbTokenSrc="runtime" after it decoded a token carrying a
            // profile id. (Plain truthiness is useless — the listener sets
            // "net" on ANY window message, incl. boot envelopes.)
            "if(window.__xbTokenSrc==='runtime')return 'already';" +
            // Collect ALL candidates first (native literal first, then web
            // storage, then IndexedDB), score them like the core's an()
            // does (JWT with profileId/pid/sub claim, not expired), and post
            // the best one. The first token-shaped string in storage is
            // often a refresh token, an expired access token or an analytics
            // id — posting that one leaves the panel OFFLINE forever.
            // Diagnostics log claim NAMES + lengths only, never values.
            "var cands=[];" +
            "function npay(m){try{window.webkit.messageHandlers.xbBridge.postMessage(m);}catch(e){}}" +
            "function consider(t,src,rtv){" +
            "try{" +
            "t=String(t||'').trim().replace(/^Bearer\\s+/i,'');" +
            "if(!t||t.length<20)return;" +
            "for(var i=0;i<cands.length;i++)if(cands[i].t===t)return;" +
            "var c={t:t,src:src,rt:rtv||'',jwt:false,id:false,expOk:true,claims:''};" +
            "var parts=t.split('.');" +
            "if(parts.length>=2){" +
            "try{" +
            "var b=parts[1].replace(/-/g,'+').replace(/_/g,'/');" +
            "while(b.length%4)b+='=';" +
            "var j=JSON.parse(atob(b));" +
            "c.jwt=true;c.claims=Object.keys(j).join(',');" +
            "c.id=!!(j.profileId||j.ProfileId||j.pid||j.profile_id||j.sub);" +
            "if(j.exp)c.expOk=(j.exp*1000>=Date.now()-8000);" +
            "}catch(e){}" +
            "}" +
            "cands.push(c);" +
            "}catch(e){}" +
            "}" +
            "function dig(v,depth,srcKey){" +
            "if(!v||depth>3)return;" +
            "if(typeof ArrayBuffer!=='undefined'&&v instanceof ArrayBuffer)v=new Uint8Array(v);" +
            "if(typeof Uint8Array!=='undefined'&&v instanceof Uint8Array){" +
            "if(v.byteLength<262144){" +
            "try{" +
            "var s=new TextDecoder('utf-8').decode(v);" +
            "var m=s.match(/eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+/);" +
            "if(m)consider(m[0],srcKey,'');" +
            "}catch(e){}" +
            "}" +
            "return;}" +
            "if(typeof v==='string'){" +
            "if(/^eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\./.test(v)&&v.length>40)consider(v,srcKey,'');" +
            "return;}" +
            "if(typeof v==='object'){" +
            "for(var k in v){" +
            "var lk=String(k).toLowerCase();" +
            "if(lk==='access_token'||lk==='accesstoken'||lk==='token'||lk==='jwt'){" +
            "var t=v[k];" +
            "if(typeof t==='string'&&t.length>20){var r=v.refresh_token||v.refreshToken;consider(t,srcKey,typeof r==='string'?r:'');}}" +
            "dig(v[k],depth+1,srcKey);" +
            "}" +
            "}" +
            "}" +
            "function scan(s,storeName){for(var i=0;i<s.length;i++){var k=s.key(i),v=s.getItem(k);" +
            "if(!v||/waf/i.test(k)||(/__xb/.test(k)&&k!=='__xb_sess'))continue;" +
            "var src=storeName+':'+k;" +
            "try{dig(JSON.parse(v),0,src);}catch(e){}" +
            "if(/^eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\./.test(v)&&v.length>40)consider(v,src,'');" +
            "if(/token|auth|jwt|access|session/i.test(k)&&v.length>=20&&!/[\\s\"'{}]/.test(v))consider(v,src,'');}}" +
            "consider(" + atLiteral + ",'native'," + rtLiteral + ");" +
            "try{scan(localStorage,'ls');}catch(e){}" +
            "try{scan(sessionStorage,'ss');}catch(e){}" +
            "function pick(pred){for(var i=0;i<cands.length;i++)if(pred(cands[i]))return cands[i];return null;}" +
            "var chosen=pick(function(c){return c.jwt&&c.id&&c.expOk;})||pick(function(c){return c.jwt&&c.id;})||pick(function(c){return c.jwt;});" +
            "try{npay({kind:'log',text:'AUTHCANDS '+cands.map(function(c){return c.src+'|len'+c.t.length+'|jwt='+c.jwt+'|id='+c.id+'|expOk='+c.expOk+'|claims=['+c.claims+']';}).join(' ; ')});}catch(e){}" +
            "if(!chosen){" +
            "try{npay({kind:'log',text:'STORAGE ls=['+Object.keys(localStorage).join(',')+'] ss=['+Object.keys(sessionStorage).join(',')+']'});}catch(e){}" +
            "try{" +
            "if(window.indexedDB&&indexedDB.databases){" +
            "indexedDB.databases().then(function(dbs){" +
            "npay({kind:'log',text:'IDB dbs=['+(dbs||[]).map(function(d){return d.name;}).join(',')+']'});" +
            "(dbs||[]).forEach(function(di){" +
            "try{" +
            "var rq=indexedDB.open(di.name);" +
            "rq.onerror=function(){};" +
            "rq.onsuccess=function(){" +
            "var db=rq.result;var stores=[];" +
            "try{stores=Array.prototype.slice.call(db.objectStoreNames);}catch(e){}" +
            "var todo=stores.filter(function(n){return /auth|session|token|user|profile|login|player|unity|file_data/i.test(n);});" +
            "if(!todo.length&&stores.length<=3)todo=stores;" +
            "todo.forEach(function(sn){" +
            "try{" +
            "var tx=db.transaction(sn,'readonly');" +
            "var cur=tx.objectStore(sn).openCursor();var cnt=0;" +
            "cur.onsuccess=function(ev){" +
            "var c=ev.target.result;if(!c||cnt++>200)return;" +
            "dig(c.value,0,'idb:'+sn);" +
            "var pc=pick(function(x){return x.jwt&&x.id&&x.expOk;});" +
            "if(pc){" +
            "npay({kind:'auth',at:pc.t,rt:pc.rt});" +
            "window.__xbAuthPostedFor=pc.t;" +
            "window.postMessage({__xbAuth:1,at:pc.t,rt:pc.rt},'*');" +
            "npay({kind:'log',text:'IDB token found in '+sn+' src='+pc.src});" +
            "}" +
            "try{c.continue();}catch(e){}" +
            "};" +
            "cur.onerror=function(){};" +
            "}catch(e){}" +
            "});" +
            "};" +
            "}catch(e){}" +
            "});" +
            "}).catch(function(){});" +
            "}" +
            "}catch(e){}" +
            "return 'none-idb';" +
            "}" +
            "window.__xbAuthPostedFor=chosen.t;" +
            "window.postMessage({__xbAuth:1,at:chosen.t,rt:chosen.rt},'*');" +
            "npay({kind:'auth',at:chosen.t,rt:chosen.rt});" +
            "return 'sent:'+chosen.src;" +
            "}catch(e){return 'err';}})()"
        evaluate(js) { raw ->
            Log.i(TAG, "STAGE auth:replay ${parseJsString(raw) ?: "unknown"}")
        }
    }

    private fun scheduleTokenReplays() {
        replayCapturedToken()
        mainHandler.postDelayed({ replayCapturedToken() }, 4000)
        mainHandler.postDelayed({ replayCapturedToken() }, 12000)
        mainHandler.postDelayed({ replayCapturedToken() }, 30000)
    }

    /**
     * Last-resort token source: cookies of the game domains. Only cookie
     * NAMES are logged, never values. A JWT-shaped (or token-named) cookie
     * value is treated as the access token.
     */
    private fun harvestCookieToken() {
        try {
            val manager = CookieManager.getInstance()
            val urls = listOf(
                "https://www.moviestarplanet2.com/",
                "https://moviestarplanet2.com/",
                "https://www.mspapis.com/",
                "https://mspapis.com/"
            )
            val jwt = Regex("^eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+$")
            var best: String? = null
            for (url in urls) {
                val cookie = manager.getCookie(url) ?: continue
                val names = mutableListOf<String>()
                for (part in cookie.split(";")) {
                    val eq = part.indexOf('=')
                    if (eq <= 0) continue
                    val name = part.substring(0, eq).trim()
                    val value = part.substring(eq + 1).trim()
                    names.add(name)
                    // Never mistake bot-protection/consent cookies for the
                    // player token: on this site `aws-waf-token` is a
                    // JWT-shaped WAF cookie and was harvested by mistake.
                    val lowerName = name.lowercase()
                    val tokenNamed = !lowerName.contains("waf") &&
                        !lowerName.contains("cookie") &&
                        (lowerName.contains("token", true) ||
                            lowerName.contains("auth", true) ||
                            lowerName.contains("jwt", true) ||
                            lowerName.contains("access", true))
                    if (value.length > 40 && (tokenNamed || jwt.matches(value))) {
                        if (best == null || value.length > best.length) best = value
                    }
                }
                if (names.isNotEmpty()) {
                    Log.i(TAG, "STAGE auth:cookies $url names=${names.joinToString(",")}")
                }
            }
            if (best != null && best != capturedAt) {
                capturedAt = best
                Log.i(TAG, "STAGE auth:captured-from-cookie len=${best.length}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "cookie harvest failed", e)
        }
    }

    private fun runScripts(scripts: List<String>, index: Int) {
        if (index >= scripts.size) {
            Log.i(TAG, "STAGE inject:done tool injection finished")
            return
        }
        val name = scripts[index]
        if (name == "authsniff") {
            evaluate(authSniffJs) { _ ->
                Log.i(TAG, "STAGE js authsniff ok")
                runScripts(scripts, index + 1)
            }
            return
        }
        if (name == "app.js") {
            // app.js is ~10 MB of JS (incl. embedded greeting-icon data URIs).
            // Parsing it while Unity is still growing its wasm heap can tip a
            // memory-constrained renderer into abort("OOM") /
            // abortOnCannotGrowMemory. seed/stub/boot already ran (token
            // capture and the play-gate live in boot.js, and boot re-delivers
            // its payload when the late core asks via __xbNeedBoot), so defer
            // ONLY app.js until the document is complete.
            waitForPageComplete(0) {
                evaluateScript(name) { runScripts(scripts, index + 1) }
            }
            return
        }
        evaluateScript(name) { runScripts(scripts, index + 1) }
    }

    private fun evaluateScript(name: String, next: () -> Unit) {
        val source = try {
            assetText(name)
        } catch (e: Exception) {
            Log.e(TAG, "$name missing, skipping", e)
            next()
            return
        }
        evaluate(source) { _ ->
            Log.i(TAG, "STAGE js $name ok (${source.length} chars)")
            next()
        }
    }

    /** Polls document.readyState until complete (max ~12 s), then proceeds. */
    private fun waitForPageComplete(attempt: Int, done: () -> Unit) {
        evaluate("document.readyState") { raw ->
            val state = parseJsString(raw)
            when {
                state == "complete" -> {
                    // Grace period: Unity keeps growing its wasm heap after
                    // 'load' (framework download + instantiation + scene
                    // load). Parsing the 10 MB app.js exactly in that window
                    // can tip the renderer into abort("OOM") on constrained
                    // devices/emulators, so give Unity a head start.
                    mainHandler.postDelayed(done, 3000)
                }
                attempt >= 24 -> {
                    Log.i(TAG, "page still loading after polling — injecting app.js anyway")
                    done()
                }
                else -> mainHandler.postDelayed({ waitForPageComplete(attempt + 1, done) }, 500)
            }
        }
    }

    /**
     * Seeds the bundled xmas-card-bg.jpg as the panel background — but only
     * when the user has not picked a background of their own yet, and only
     * once (the __xb_default_bg_seeded_v1 flag stays set even if the user
     * later removes the background in the tool settings).
     */
    private fun seedDefaultPanelBackground(completion: () -> Unit) {
        val probe = "(function(){try{" +
            "if(localStorage.getItem('__xb_default_bg_seeded_v1'))return 'done';" +
            "if(localStorage.getItem('_xb_panel_bg_v1'))return 'done';" +
            "try{var p=JSON.parse(localStorage.getItem('_xb_prefs_v1')||'{}');" +
            "if(p&&p.pbg)return 'done';}catch(e){}" +
            "return 'seed';}catch(e){return 'done';}})()"

        evaluate(probe) { raw ->
            val result = parseJsString(raw)
            if (result != "seed") {
                completion()
                return@evaluate
            }
            val image = try {
                assetBytes("xmas-card-bg.jpg")
            } catch (e: Exception) {
                Log.e(TAG, "xmas-card-bg.jpg missing — skipping default panel background", e)
                completion()
                return@evaluate
            }
            val base64 = Base64.encodeToString(image, Base64.NO_WRAP)
            val js = "(function(){try{" +
                "var bg={kind:'bundled',name:'xmas-card-bg.jpg'," +
                "src:'data:image/jpeg;base64," + base64 + "'};" +
                "window.__xbPanelBg=bg;" +
                "try{localStorage.setItem('_xb_panel_bg_v1',JSON.stringify(bg));}catch(e){}" +
                "try{localStorage.setItem('__xb_default_bg_seeded_v1','1');}catch(e){}" +
                "}catch(e){}})();"
            evaluate(js) { _ ->
                Log.i(TAG, "STAGE bg:seeded xmas-card-bg.jpg set as default panel background")
                completion()
            }
        }
    }

    private fun parseJsString(raw: String?): String? {
        if (raw == null) return null
        return try {
            org.json.JSONTokener(raw).nextValue() as? String
        } catch (e: Exception) {
            // evaluateJavascript returns the JSON-encoded result; fall back to
            // a plain trim of surrounding quotes.
            raw.trim().trim('"')
        }
    }

    // endregion

    companion object {
        private const val TAG = "XbBridge"

        /** Name under which this object is exposed to JavaScript. */
        const val BRIDGE_NAME = "XbAndroidBridge"
    }
}
