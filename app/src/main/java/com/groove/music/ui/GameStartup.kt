package com.groove.music.ui

import com.groove.music.data.GameLink
import okhttp3.HttpUrl.Companion.toHttpUrl

// Use the same HTTPS origin for the shell and game to retain the guest's storage.
// Never expose a JavaScript bridge or interpolate unvalidated host/content.
internal fun gameFrame(url: String): String {
    requireNotNull(GameLink.parse(url, requireRoom = false))
    val src = url.toHttpUrl().toString().replace("&", "&amp;").replace("\"", "&quot;")
        .replace("<", "&lt;").replace(">", "&gt;")
    return """<!doctype html><html><head>
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; frame-src 'self'; style-src 'unsafe-inline'; base-uri 'none'; form-action 'none'">
        <meta name="referrer" content="no-referrer">
        <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover">
        <style>html,body,iframe{width:100%;height:100%;margin:0;border:0;display:block;overflow:hidden}</style>
        </head><body><iframe id="game" title="Game" src="$src" sandbox="allow-scripts allow-same-origin allow-pointer-lock" allow="fullscreen; autoplay; camera 'none'; microphone 'none'; geolocation 'none'" allowfullscreen></iframe></body></html>"""
}

// One layout correction for old WebViews. Rendering is never gated on DOM contents.
internal const val GAME_VIEWPORT = """
(function(){
  if (CSS.supports('height','100dvh')) return;
  function fit(doc) {
    if (!doc || !doc.head || doc.getElementById('groove-height')) return;
    var style = doc.createElement('style');
    style.id = 'groove-height';
    style.textContent = '[class~="h-[100dvh]"]{height:100vh!important}[class~="min-h-[100dvh]"]{min-height:100vh!important}';
    doc.head.appendChild(style);
  }
  var frame = document.querySelector('iframe#game');
  if (frame) {
    frame.onload = function(){fit(frame.contentDocument)};
    fit(frame.contentDocument);
  } else fit(document);
})()
"""
