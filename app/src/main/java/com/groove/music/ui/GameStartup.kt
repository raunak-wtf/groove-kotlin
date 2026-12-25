package com.groove.music.ui

// Older Android WebViews discard 100dvh, leaving the flex game surface at zero height.
// Install before checking layout so a lazy-mounted world also inherits the fallback.
internal const val GAME_PROBE = """
(function(){
  if (!document.body) return 'waiting';
  if (!CSS.supports('height','100dvh') && !document.getElementById('groove-height')) {
    var style = document.createElement('style');
    style.id = 'groove-height';
    style.textContent = '[class~="h-[100dvh]"]{height:100vh!important}[class~="min-h-[100dvh]"]{min-height:100vh!important}';
    document.head.appendChild(style);
  }
  if (!String.prototype.replaceAll) return 'legacy';
  var text = document.body.innerText || '';
  if (text.indexOf('could not start WebGL') !== -1) return 'graphics';
  var canvas = document.querySelector('canvas');
  if (canvas && canvas.clientWidth && canvas.clientHeight) return 'canvas';
  if (document.querySelector('button,input,[role="button"]')) return 'controls';
  return 'waiting';
})()
"""

internal enum class Startup { Waiting, Ready, Legacy, Graphics }

internal fun gameStartup(result: String?, needsWorld: Boolean): Startup = when (result) {
    "\"canvas\"" -> Startup.Ready
    "\"controls\"" -> if (needsWorld) Startup.Waiting else Startup.Ready
    "\"legacy\"" -> Startup.Legacy
    "\"graphics\"" -> Startup.Graphics
    else -> Startup.Waiting
}
