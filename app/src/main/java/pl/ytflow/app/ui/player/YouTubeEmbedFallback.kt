package pl.ytflow.app.ui.player

import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import pl.ytflow.app.data.PlaybackDiagnostics
import pl.ytflow.app.ui.YtFlowCloseIcon
import pl.ytflow.app.ui.YtFlowExpandIcon
import pl.ytflow.app.ui.YtFlowPauseIcon
import pl.ytflow.app.ui.YtFlowPlayIcon
import pl.ytflow.app.ui.components.findActivity

/**
 * Official YouTube iframe player fallback. Uses the IFrame Player API so WebView failures
 * are observable (ready/state/error/quality/progress), not inferred from a black rectangle.
 */
@Composable
internal fun YouTubeEmbedFallback(
    videoUrl: String,
    modifier: Modifier = Modifier,
    miniMode: Boolean = false,
    fullScreen: Boolean = false,
    title: String = "YouTube",
    onExpand: () -> Unit = {},
    onClose: () -> Unit = {}
) {
    val context = LocalContext.current
    // The HTTPS base URL gives the local IFrame API wrapper a stable web origin and
    // is used by WebView as the Referer for its subresources.
    val appReferrer = remember(context.packageName) {
        "https://${context.packageName}"
    }
    val videoId = remember(videoUrl) { extractYouTubeVideoId(videoUrl) }
    var webViewError by remember(videoId) { mutableStateOf<String?>(null) }
    var embedIsPlaying by remember(videoId) { mutableStateOf(false) }
    val webViewState = remember(videoId) { mutableStateOf<WebView?>(null) }
    val activity = remember(context) { context.findActivity() }
    val customViewState = remember(videoId) { mutableStateOf<View?>(null) }
    val customViewCallbackState = remember(videoId) {
        mutableStateOf<WebChromeClient.CustomViewCallback?>(null)
    }
    val previousCustomViewOrientation = remember(videoId) { mutableStateOf<Int?>(null) }

    val hideYouTubeCustomView: () -> Unit = {
        val activeCustomView = customViewState.value
        if (activeCustomView != null) {
            (activeCustomView.parent as? ViewGroup)?.removeView(activeCustomView)
            customViewState.value = null
            val callback = customViewCallbackState.value
            customViewCallbackState.value = null
            previousCustomViewOrientation.value?.let { previous ->
                activity?.requestedOrientation = previous
            }
            previousCustomViewOrientation.value = null
            activity?.window?.let { window ->
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
            callback?.onCustomViewHidden()
        }
    }

    BackHandler(enabled = customViewState.value != null) {
        hideYouTubeCustomView()
    }

    LaunchedEffect(videoId, miniMode, fullScreen) {
        val presentation = when {
            miniMode -> "MINI"
            fullScreen -> "FULLSCREEN"
            else -> "INLINE"
        }
        PlaybackDiagnostics.recordWebViewState(
            "presentation=$presentation; webViewComposed=true; video=$videoId"
        )
        // Compose and WebView do not finish their size updates in the same frame.
        // Re-measure the actual HTML player area after the new layout has settled.
        for (waitMs in listOf(70L, 150L, 300L)) {
            delay(waitMs)
            val target = webViewState.value ?: continue
            target.postOnAnimation {
                target.postOnAnimation {
                    if (target.isAttachedToWindow && target.width > 0 && target.height > 0) {
                        target.evaluateJavascript(
                            "window.ytFlowResizePlayer && window.ytFlowResizePlayer()", null
                        )
                    }
                }
            }
        }
    }

    if (videoId == null) {
        Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
            Text("Nie można rozpoznać adresu filmu YouTube.", color = Color.White)
        }
        return
    }

    val openInYouTube: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(videoUrl)))
        }.onFailure {
            Log.e("YTFlowYouTubeEmbed", "Could not open video in YouTube app", it)
        }
    }
    val iframeHtml = remember(videoId, appReferrer) {
        """<!doctype html>
<html><head><meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
<style>
html,body{margin:0;padding:0;width:100%;height:100%;min-height:100%;background:#000;overflow:hidden}
#player-host{position:absolute;left:0;top:0;width:100%;height:100%;min-width:160px;min-height:90px;background:#000;overflow:hidden}
#player{position:absolute;left:0;top:0;width:100%;height:100%;background:#000;overflow:hidden}
iframe{display:block;width:100%;height:100%;border:0;background:#000}
</style>
</head><body><div id="player-host"><div id="player"></div></div><script>
(function(){
  var videoId = "$videoId";
  var player = null;
  var lastPollKey = "";
  var resizeTimer = 0;
  function playerDimensions() {
    var root = document.documentElement;
    // Keep a separate host element because YouTube replaces #player with its iframe.
    // Measuring that iframe would merely return its old size after a mini-player resize.
    var host = document.getElementById("player-host");
    var rect = host ? host.getBoundingClientRect() : null;
    // Measure the stable outer box after Android/Compose has completed the new layout.
    var width = Math.round((rect && rect.width) || (host && host.clientWidth) || root.clientWidth || window.innerWidth || 640);
    var height = Math.round((rect && rect.height) || (host && host.clientHeight) || root.clientHeight || window.innerHeight || Math.round(width * 9 / 16));
    return {width:Math.max(160, width), height:Math.max(90, height)};
  }
  function resizePlayer() {
    if (!player || typeof player.setSize !== "function") return;
    var size = playerDimensions();
    try {
      var frame = player.getIframe();
      var currentWidth = parseInt(frame.getAttribute("width") || "0", 10);
      var currentHeight = parseInt(frame.getAttribute("height") || "0", 10);
      if (currentWidth !== size.width || currentHeight !== size.height) {
        player.setSize(size.width, size.height);
      }
      emit("RESIZE", snapshot());
    } catch (e) {
      emit("RESIZE_ERROR", {message:String(e).slice(0,160), width:size.width, height:size.height});
    }
  }
  // Called after Compose has completed a layout change. Two animation frames allow
  // the WebView viewport and the YouTube iframe to observe the same final dimensions.
  window.ytFlowResizePlayer = function() {
    window.clearTimeout(resizeTimer);
    window.requestAnimationFrame(function() {
      window.requestAnimationFrame(resizePlayer);
    });
  };
  window.ytFlowTogglePlayback = function() {
    if (!player) return;
    try {
      var state = player.getPlayerState();
      if (state === 1 || state === 3) player.pauseVideo(); else player.playVideo();
      emit("CONTROL_TOGGLE", snapshot());
    } catch (e) { emit("CONTROL_ERROR", {message:String(e).slice(0,120)}); }
  };
  function emit(name, extra) {
    try {
      var data = Object.assign({videoId:videoId}, extra || {});
      // WebChromeClient receives only this marked console line; no JavaScript bridge
      // is exposed to the cross-origin YouTube iframe.
      console.info("YTFlowEvent:" + name + ":" + JSON.stringify(data));
    } catch (e) { console.warn("YTFlow diagnostics event could not be emitted"); }
  }
  function stateName(code) {
    var names = {"-1":"UNSTARTED","0":"ENDED","1":"PLAYING","2":"PAUSED","3":"BUFFERING","5":"CUED"};
    return names[String(code)] || String(code);
  }
  function snapshot() {
    if (!player) return {state:"NO_PLAYER"};
    var data = {};
    try { data.stateCode = player.getPlayerState(); data.state = stateName(data.stateCode); } catch(e) { data.state = "unknown"; }
    try { data.currentTimeSec = Math.round(player.getCurrentTime()*10)/10; } catch(e) {}
    try { data.durationSec = Math.round(player.getDuration()*10)/10; } catch(e) {}
    try { data.loadedFraction = Math.round(player.getVideoLoadedFraction()*1000)/1000; } catch(e) {}
    try { data.quality = player.getPlaybackQuality(); } catch(e) {}
    try { data.availableQualities = player.getAvailableQualityLevels().join(","); } catch(e) {}
    try { data.playerVideoId = player.getVideoData().video_id; } catch(e) {}
    try {
      var frame = player.getIframe();
      var rect = frame.getBoundingClientRect();
      var parentRect = frame.parentElement ? frame.parentElement.getBoundingClientRect() : {width:0,height:0};
      var style = window.getComputedStyle(frame);
      data.iframeSize = Math.round(rect.width) + "x" + Math.round(rect.height);
      data.iframeVisible = rect.width > 0 && rect.height > 0 && style.display !== "none" && style.visibility !== "hidden";
      data.iframeAttributeSize = (frame.getAttribute("width") || "?") + "x" + (frame.getAttribute("height") || "?");
      data.iframeComputedSize = style.width + "x" + style.height;
      data.iframeDisplay = style.display;
      data.iframeVisibility = style.visibility;
      data.iframeParentSize = Math.round(parentRect.width) + "x" + Math.round(parentRect.height);
    } catch(e) { data.iframeMeasureError = String(e).slice(0,120); }
    data.documentVisibility = document.visibilityState;
    data.windowSize = window.innerWidth + "x" + window.innerHeight;
    data.documentSize = document.documentElement.clientWidth + "x" + document.documentElement.clientHeight;
    return data;
  }
  window.onYouTubeIframeAPIReady = function() {
    emit("API_READY", {origin:window.location.origin});
    try {
      var initialSize = playerDimensions();
      // IFrame Player API width/height options are numeric CSS pixel dimensions.
      // The same measured host box is used again after every Compose/WebView layout change.
      player = new YT.Player("player", {
        width:initialSize.width, height:initialSize.height, videoId:videoId,
        playerVars:{autoplay:1, playsinline:1, rel:0, hl:"pl", origin:"$appReferrer"},
        events:{
          onReady:function(){
            window.ytFlowResizePlayer();
            window.setTimeout(window.ytFlowResizePlayer, 140);
            window.setTimeout(function(){ window.ytFlowResizePlayer(); emit("READY", snapshot()); }, 360);
          },
          onStateChange:function(e){ var d=snapshot(); d.eventStateCode=e.data; d.eventState=stateName(e.data); emit("STATE", d); },
          onError:function(e){ var d=snapshot(); d.code=e.data; emit("ERROR", d); },
          onPlaybackQualityChange:function(e){ var d=snapshot(); d.qualityEvent=e.data; emit("QUALITY", d); },
          onPlaybackRateChange:function(e){ var d=snapshot(); d.rate=e.data; emit("RATE", d); },
          onAutoplayBlocked:function(){ emit("AUTOPLAY_BLOCKED", snapshot()); },
          onApiChange:function(){ emit("API_CHANGE", snapshot()); }
        }
      });
      emit("PLAYER_CONSTRUCTED", {});
    } catch(e) { emit("API_INIT_ERROR", {message:String(e).slice(0,200)}); }
  };
  window.addEventListener("resize", function(){
    window.clearTimeout(resizeTimer);
    resizeTimer = window.setTimeout(window.ytFlowResizePlayer, 100);
  });
  window.addEventListener("orientationchange", function(){
    window.setTimeout(window.ytFlowResizePlayer, 250);
  });
  var tag=document.createElement("script");
  tag.src="https://www.youtube.com/iframe_api";
  tag.onerror=function(){ emit("IFRAME_API_SCRIPT_ERROR", {}); };
  document.head.appendChild(tag);
  window.setInterval(function(){
    if (!player) return;
    var d=snapshot();
    var key=[d.state,d.quality,d.loadedFraction,Math.floor(d.currentTimeSec||0),d.durationSec].join("|");
    if (key !== lastPollKey) { lastPollKey=key; emit("POLL", d); }
  }, 4000);
})();
</script></body></html>""".trimIndent()
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(if (fullScreen) 0.dp else 6.dp)
    ) {
        AndroidView(
            factory = { viewContext ->
                WebView(viewContext).apply {
                    webViewState.value = this
                    setBackgroundColor(android.graphics.Color.BLACK)
                    // YouTube's HTML5 video frames are rendered by Chromium's hardware
                    // video surface. Keep WebView on a hardware layer so audio, controls,
                    // and preview thumbnails cannot render while the actual video surface
                    // is silently omitted by a software/composited parent layer.
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    isFocusable = true
                    isFocusableInTouchMode = true
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.databaseEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false

                    // The YouTube player uses cross-site resources/cookies in its WebView flow.
                    val activeWebView = this
                    android.webkit.CookieManager.getInstance().apply {
                        setAcceptCookie(true)
                        setAcceptThirdPartyCookies(activeWebView, true)
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onShowCustomView(
                            view: View?,
                            callback: WebChromeClient.CustomViewCallback?
                        ) {
                            if (view == null || callback == null) return
                            if (customViewState.value != null) {
                                callback.onCustomViewHidden()
                                return
                            }
                            val decor = activity?.window?.decorView as? ViewGroup
                            if (decor == null) {
                                callback.onCustomViewHidden()
                                return
                            }
                            (view.parent as? ViewGroup)?.removeView(view)
                            previousCustomViewOrientation.value = activity?.requestedOrientation
                            customViewCallbackState.value = callback
                            customViewState.value = view
                            decor.addView(
                                view,
                                FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            )
                            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            activity?.window?.let { window ->
                                val insets = WindowCompat.getInsetsController(window, window.decorView)
                                insets.systemBarsBehavior =
                                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                insets.hide(WindowInsetsCompat.Type.systemBars())
                            }
                            view.requestFocus()
                        }

                        override fun onShowCustomView(
                            view: View?,
                            requestedOrientation: Int,
                            callback: WebChromeClient.CustomViewCallback?
                        ) {
                            onShowCustomView(view, callback)
                            if (customViewState.value != null &&
                                requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            ) {
                                activity?.requestedOrientation = requestedOrientation
                            }
                        }

                        override fun onHideCustomView() {
                            hideYouTubeCustomView()
                        }

                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            PlaybackDiagnostics.recordWebViewState(
                                "pageProgress=$newProgress; view=${view.width}x${view.height}; " +
                                    "shown=${view.isShown}; attached=${view.isAttachedToWindow}; layer=${view.layerType}"
                            )
                        }

                        override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
                            val rawMessage = message.message()
                            val eventPrefix = "YTFlowEvent:"
                            if (rawMessage.startsWith(eventPrefix)) {
                                val separator = rawMessage.indexOf(':', eventPrefix.length)
                                if (separator > eventPrefix.length) {
                                    val event = rawMessage.substring(eventPrefix.length, separator)
                                    val payload = rawMessage.substring(separator + 1)
                                    PlaybackDiagnostics.recordWebViewPlayerEvent(videoId, event, payload)
                                    if (event == "STATE" || event == "POLL" || event == "CONTROL_TOGGLE") {
                                        val stateCode = Regex("\"stateCode\"\\s*:\\s*(-?\\d+)")
                                            .find(payload)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                        if (stateCode != null) embedIsPlaying = stateCode == 1 || stateCode == 3
                                    }
                                    if (event == "ERROR") {
                                        val code = Regex("\"code\"\\s*:\\s*(\\d+)")
                                            .find(payload)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: -1
                                        webViewError = when (code) {
                                            2 -> "YouTube: nieprawidłowy parametr filmu (błąd 2)."
                                            5 -> "YouTube: błąd odtwarzacza HTML5 (błąd 5)."
                                            100 -> "YouTube: film jest usunięty lub prywatny (błąd 100)."
                                            101, 150 -> "YouTube: właściciel filmu nie zezwala na odtwarzanie poza YouTube (błąd $code)."
                                            153 -> "YouTube: brak prawidłowej identyfikacji strony osadzającej (błąd 153)."
                                            else -> "YouTube zgłosił błąd odtwarzacza (kod $code)."
                                        }
                                    }
                                    return true
                                }
                            }

                            val level = message.messageLevel().name
                            val safeMessage = rawMessage
                                .replace(Regex("https?://\\S+"), "<URL>")
                                .take(300)
                            val sourceUri = runCatching { Uri.parse(message.sourceId()) }.getOrNull()
                            val safeSource = listOf(sourceUri?.host, sourceUri?.lastPathSegment)
                                .filterNotNull().joinToString("/").take(100)
                            PlaybackDiagnostics.recordWebViewState(
                                "console=$level; source=$safeSource; " +
                                    "line=${message.lineNumber()}; message=$safeMessage"
                            )
                            if (message.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR && webViewError == null) {
                                webViewError = "YouTube zgłosił błąd podczas uruchamiania odtwarzacza. Szczegóły są w raporcie."
                            }
                            return true
                        }
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                            webViewError = null
                            val host = Uri.parse(url).host.orEmpty()
                            PlaybackDiagnostics.recordWebViewState("pageStarted; host=$host; view=${view.width}x${view.height}")
                        }

                        override fun onPageFinished(view: WebView, url: String) {
                            val host = Uri.parse(url).host.orEmpty()
                            PlaybackDiagnostics.recordWebViewState(
                                "pageFinished; host=$host; progress=${view.progress}; view=${view.width}x${view.height}; " +
                                    "shown=${view.isShown}; attached=${view.isAttachedToWindow}; layer=${view.layerType}"
                            )
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: android.webkit.WebResourceRequest,
                            error: android.webkit.WebResourceError
                        ) {
                            val host = request.url.host.orEmpty()
                            PlaybackDiagnostics.recordWebViewState(
                                "resourceError=${error.errorCode}; description=${error.description}; " +
                                    "host=$host; mainFrame=${request.isForMainFrame}; method=${request.method}"
                            )
                            if (request.isForMainFrame || host.contains("youtube.com") || host.contains("googlevideo.com")) {
                                webViewError = "Nie udało się załadować odtwarzacza YouTube (${error.errorCode}). Otwórz film w aplikacji YouTube."
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView,
                            request: android.webkit.WebResourceRequest,
                            response: android.webkit.WebResourceResponse
                        ) {
                            val host = request.url.host.orEmpty()
                            PlaybackDiagnostics.recordWebViewState(
                                "httpError=${response.statusCode}; reason=${response.reasonPhrase.orEmpty().take(80)}; " +
                                    "host=$host; mainFrame=${request.isForMainFrame}; mime=${response.mimeType.orEmpty().take(80)}"
                            )
                            if (request.isForMainFrame || (host.contains("youtube.com") && response.statusCode >= 400)) {
                                webViewError = "YouTube zwrócił błąd HTTP ${response.statusCode}. Szczegóły są w raporcie."
                            }
                        }

                        override fun onReceivedSslError(
                            view: WebView,
                            handler: android.webkit.SslErrorHandler,
                            error: android.net.http.SslError
                        ) {
                            val host = error.url?.let { runCatching { Uri.parse(it).host }.getOrNull() }.orEmpty()
                            PlaybackDiagnostics.recordWebViewState(
                                "sslError=${error.primaryError}; host=$host; view=${view.width}x${view.height}"
                            )
                            webViewError = "Błąd certyfikatu przy ładowaniu YouTube. Szczegóły są w raporcie."
                            handler.cancel()
                        }

                        override fun onRenderProcessGone(
                            view: WebView,
                            detail: android.webkit.RenderProcessGoneDetail
                        ): Boolean {
                            PlaybackDiagnostics.recordWebViewState(
                                "renderProcessGone; crashed=${detail.didCrash()}; priority=${detail.rendererPriorityAtExit()}"
                            )
                            webViewError = "Proces renderowania WebView zakończył działanie. Szczegóły są w raporcie."
                            return true
                        }
                    }

                    addOnLayoutChangeListener { view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                        if (right != oldRight || bottom != oldBottom || left != oldLeft || top != oldTop) {
                            PlaybackDiagnostics.recordWebViewState(
                                "layout=${right-left}x${bottom-top}; shown=${view.isShown}; attached=${view.isAttachedToWindow}; layer=${view.layerType}"
                            )
                            val webView = view as? WebView
                            if (webView != null && webView.width > 0 && webView.height > 0) {
                                webView.postOnAnimation {
                                    webView.postOnAnimation {
                                        if (!webView.isAttachedToWindow || webView.width <= 0 || webView.height <= 0) {
                                            return@postOnAnimation
                                        }
                                        PlaybackDiagnostics.recordWebViewState(
                                            "iframeResizeAfterLayout=${webView.width}x${webView.height} physical px"
                                        )
                                        webView.evaluateJavascript(
                                            "window.ytFlowResizePlayer && window.ytFlowResizePlayer()", null
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Host the tiny IFrame API wrapper on the app's HTTPS origin. The
                    // iframe itself is still served by youtube.com; API events are sent
                    // through marked console messages and captured by WebChromeClient.
                    PlaybackDiagnostics.recordWebViewState(
                        "created; requestedVideo=$videoId; baseOrigin=$appReferrer; " +
                            "userAgent=${settings.userAgentString.substringBefore(' ').take(80)}"
                    )
                    loadDataWithBaseURL(
                        "$appReferrer/",
                        iframeHtml,
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            },
            update = { webView ->
                if (webViewState.value !== webView) webViewState.value = webView
            },
            modifier = when {
                miniMode -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                fullScreen -> Modifier.fillMaxSize()
                else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp))
            }
        )

        if (miniMode) {
            Row(
                modifier = Modifier.fillMaxWidth().height(32.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF35353D))
                        .clickable {
                            webViewState.value?.evaluateJavascript(
                                "window.ytFlowTogglePlayback && window.ytFlowTogglePlayback()", null
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (embedIsPlaying) {
                        YtFlowPauseIcon(tint = Color.White, size = 15.dp)
                    } else {
                        YtFlowPlayIcon(tint = Color.White, size = 15.dp)
                    }
                }
                Text(
                    title,
                    color = Color.White,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onExpand),
                    contentAlignment = Alignment.Center
                ) {
                    YtFlowExpandIcon(tint = Color.White, size = 15.dp)
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center
                ) {
                    YtFlowCloseIcon(tint = Color.White, size = 16.dp)
                }
            }
        }

        if (!miniMode && !fullScreen) webViewError?.let { message ->
            Text(
                text = message,
                color = Color.White,
                fontSize = 12.sp
            )
            OutlinedButton(
                onClick = openInYouTube,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Otwórz film w aplikacji YouTube")
            }
        }

        DisposableEffect(videoId) {
            onDispose {
                PlaybackDiagnostics.recordWebViewState("composableDisposed; video=$videoId")
                val activeCustomView = customViewState.value
                if (activeCustomView != null) {
                    (activeCustomView.parent as? ViewGroup)?.removeView(activeCustomView)
                    customViewState.value = null
                    customViewCallbackState.value?.onCustomViewHidden()
                    customViewCallbackState.value = null
                    previousCustomViewOrientation.value?.let { previous ->
                        activity?.requestedOrientation = previous
                    }
                    previousCustomViewOrientation.value = null
                    activity?.window?.let { window ->
                        WindowCompat.getInsetsController(window, window.decorView)
                            .show(WindowInsetsCompat.Type.systemBars())
                    }
                }
                webViewState.value?.let { webView ->
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.removeAllViews()
                    webView.destroy()
                }
                webViewState.value = null
            }
        }
    }
}
