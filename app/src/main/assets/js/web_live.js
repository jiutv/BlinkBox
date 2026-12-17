/*
 * 通用网页直播适配器。
 *
 * 适用场景：一个网址里包含很多频道（换台不跳转页面），例如
 *   - 芒果 TV   https://www.mgtv.com/live/
 *   - 内蒙古台  https://www.nmtv.cn/liveTv
 *   - 南国郴州  https://www.ngcz.tv/folder83/folder86
 *
 * 布局方式和 ysp_live.js 一致：把播放器盒子钉在视口里，视频用绝对定位填充。
 * 不直接把 <video> 设成 position:fixed，避免部分 Android WebView 出现黑屏。
 */
(function () {
  if (window.__bbWebLiveInstalled) return;
  window.__bbWebLiveInstalled = 1;
  window.__bbFit = window.__bbFit || "contain";
  window.__bbSpeed = window.__bbSpeed || 1;

  var BOX_ATTR = "data-bb-box";
  var CSS_ID = "bb-web-live-css";
  var fitMode = window.__bbFit;
  var speed = window.__bbSpeed;
  var readyTimer = 0;
  var host = (window.location.hostname || "").toLowerCase();

  function isMgtvHost() {
    return /(^|\.)mgtv\.com$/.test(host) || /(^|\.)hitv\.com$/.test(host);
  }

  function isNmtvHost() {
    return /(^|\.)nmtv\.cn$/.test(host);
  }

  function isNgczHost() {
    return /(^|\.)ngcz\.tv$/.test(host);
  }

  function callNative(fn, token) {
    try {
      TvboxWebLive[fn](token);
    } catch (e) {}
  }

  function siteCss() {
    var hide =
      "header,.top-header,.m-topheader,.footer,.mgtv-header," +
      "[class*='top-header'],[class*='header-v2'],[class*='site-header']," +
      "[class*='footer'],[class*='download'],[class*='recommend']," +
      "[class*='sidebar'],[class*='side-bar']";
    if (isMgtvHost()) {
      hide += ",.channel-left-list,.channel-left-list__header," +
        ".live-channel .content .player-container .channels," +
        ".live-channel .content .bg-layer,.live-channel .content .bg-decorator," +
        ".live-channel .content .player-container .player .jump-btn," +
        ".mgtv-player-aside,.side-floatbtn,.hitv_footer,.mango-control-bar";
    } else if (isNmtvHost()) {
      hide += ",.live-tv .live-bar,.live-tv .tv-list,.recommend-column";
    } else if (isNgczHost()) {
      hide += ",.support_div_big,.support_second_div,.nav_div,.program_div," +
        ".channel_div,.video_info,.share_div";
    }
    return "html,body{background:#000!important;overflow:hidden!important;" +
      "margin:0!important;padding:0!important;width:100%!important;height:100%!important;" +
      "transform:none!important;filter:none!important;perspective:none!important;" +
      "contain:none!important;clip:auto!important;clip-path:none!important;}" +
      "video{object-fit:contain!important;object-position:center center!important;" +
      "transform:none!important;zoom:1!important;background:#000!important;}" +
      "video::-webkit-media-controls{display:none!important}" +
      ".vjs-control-bar,.vjs-big-play-button,.vjs-loading-spinner,.vjs-poster{" +
      "display:none!important;}" +
      hide + "{display:none!important;visibility:hidden!important;" +
      "pointer-events:none!important;}";
  }

  function cssOnce(doc) {
    doc = doc || document;
    if (doc.getElementById(CSS_ID)) return;
    var style = doc.createElement("style");
    style.id = CSS_ID;
    style.textContent = siteCss();
    (doc.head || doc.documentElement).appendChild(style);
  }

  function sameOriginDocs() {
    var docs = [document];
    try {
      var frames = document.querySelectorAll("iframe");
      for (var i = 0; i < frames.length && docs.length < 6; i++) {
        try {
          var d = frames[i].contentDocument;
          if (d && d.documentElement && docs.indexOf(d) < 0) docs.push(d);
        } catch (e) {}
      }
    } catch (e) {}
    return docs;
  }

  function largestVideo() {
    var docs = sameOriginDocs();
    var best = null;
    var bestScore = -1;
    var first = null;
    for (var d = 0; d < docs.length; d++) {
      var list = docs[d].querySelectorAll("video");
      for (var i = 0; i < list.length; i++) {
        var v = list[i];
        if (!first) first = v;
        var w = v.clientWidth || v.videoWidth || 0;
        var h = v.clientHeight || v.videoHeight || 0;
        var score = w * h;
        if (!v.paused) score += 1000000;
        if (v.readyState >= 2) score += 500000;
        if (v.videoWidth > 0 && v.videoHeight > 0) score += 200000;
        if (score > bestScore) {
          bestScore = score;
          best = v;
        }
      }
    }
    return best || first;
  }

  function siteBox() {
    var selectors = [];
    if (isMgtvHost()) {
      selectors = [
        ".live-channel .content .player-container .player",
        ".player-container .player",
        ".mgtv-live-player"
      ];
    } else if (isNmtvHost()) {
      selectors = [".live-tv .video-player", ".video-player", ".live-tv"];
    } else if (isNgczHost()) {
      selectors = ["#playercontainer", ".videoDiv"];
    } else {
      selectors = [
        ".video-player", ".player", ".video-area", ".live-player",
        ".mg-player", ".videoDiv", "#playercontainer", ".video-inner"
      ];
    }
    for (var i = 0; i < selectors.length; i++) {
      var el = document.querySelector(selectors[i]);
      if (el) return el;
    }
    return null;
  }

  function viewport() {
    var v = window.visualViewport;
    if (v && v.width > 0 && v.height > 0) {
      return { x: v.offsetLeft || 0, y: v.offsetTop || 0, w: v.width, h: v.height };
    }
    return { x: 0, y: 0, w: window.innerWidth || 0, h: window.innerHeight || 0 };
  }

  function containerFor(v) {
    if (!v) return null;
    var s = viewport();
    var n = v.parentElement;
    for (var i = 0; n && i < 8 && n !== document.body && n !== document.documentElement; i++) {
      var w = n.clientWidth || 0;
      var h = n.clientHeight || 0;
      if (w >= s.w * 0.5 && h >= s.h * 0.4) return n;
      n = n.parentElement;
    }
    return v;
  }

  function playerBox() {
    var box = siteBox();
    if (box) return box;
    var v = largestVideo();
    return v ? containerFor(v) : null;
  }

  function videoEl() {
    var box = siteBox();
    if (box) {
      var v = box.querySelector("video");
      if (v) return v;
    }
    return largestVideo();
  }

  // 隐藏播放器盒子之外的所有内容，保证只剩视频。
  function hideSiblings(el) {
    var n = el;
    while (n && n !== document.body && n !== document.documentElement) {
      var p = n.parentElement;
      if (!p) break;
      var kids = p.children;
      for (var i = 0; i < kids.length; i++) {
        var c = kids[i];
        if (c === n) continue;
        var tag = c.tagName;
        if (tag === "SCRIPT" || tag === "STYLE" || tag === "LINK" || tag === "META") continue;
        c.style.setProperty("display", "none", "important");
        c.style.setProperty("visibility", "hidden", "important");
      }
      n = p;
    }
  }

  // 解除祖先对 fixed 定位的限制（transform/filter/contain 等）。
  function unclip(el) {
    var n = el;
    while (n && n !== document.documentElement) {
      if (n.getAttribute && n.getAttribute(BOX_ATTR)) {
        n = n.parentElement;
        continue;
      }
      if (n.style) {
        n.style.setProperty("overflow", "visible", "important");
        n.style.setProperty("transform", "none", "important");
        n.style.setProperty("filter", "none", "important");
        n.style.setProperty("backdrop-filter", "none", "important");
        n.style.setProperty("perspective", "none", "important");
        n.style.setProperty("contain", "none", "important");
        n.style.setProperty("will-change", "auto", "important");
        n.style.setProperty("clip-path", "none", "important");
        n.style.setProperty("zoom", "1", "important");
      }
      n = n.parentElement;
    }
  }

  function pinBox(el, s) {
    if (!el || !el.style || s.w < 8 || s.h < 8) return;
    var key = s.x + "," + s.y + "," + s.w + "," + s.h;
    if (el.getAttribute(BOX_ATTR) === key && (el.offsetWidth || 0) >= s.w - 8) return;
    el.setAttribute(BOX_ATTR, key);
    el.style.cssText =
      "display:block!important;position:fixed!important;" +
      "left:" + s.x + "px!important;top:" + s.y + "px!important;" +
      "width:" + s.w + "px!important;height:" + s.h + "px!important;" +
      "max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;" +
      "margin:0!important;padding:0!important;border:none!important;" +
      "z-index:9998!important;background:#000!important;overflow:hidden!important;" +
      "transform:none!important;zoom:1!important";
  }

  function fillInner(el) {
    if (!el || !el.style || el.getAttribute(BOX_ATTR)) return;
    el.style.cssText =
      "display:block!important;position:absolute!important;" +
      "left:0!important;top:0!important;right:0!important;bottom:0!important;" +
      "width:100%!important;height:100%!important;" +
      "max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;" +
      "margin:0!important;padding:0!important;border:none!important;" +
      "background:transparent!important;overflow:hidden!important;" +
      "transform:none!important;zoom:1!important";
  }

  function fillVideo(v) {
    if (!v || !v.style) return;
    try {
      v.removeAttribute("width");
      v.removeAttribute("height");
      v.controls = false;
      v.setAttribute("playsinline", "");
      v.setAttribute("webkit-playsinline", "true");
    } catch (e) {}
    v.style.cssText =
      "display:block!important;position:absolute!important;" +
      "left:0!important;top:0!important;right:0!important;bottom:0!important;" +
      "width:100%!important;height:100%!important;" +
      "max-width:100%!important;max-height:100%!important;min-width:0!important;min-height:0!important;" +
      "margin:0!important;padding:0!important;border:none!important;" +
      "object-fit:" + (fitMode || "contain") + "!important;object-position:center center!important;" +
      "transform:none!important;zoom:1!important;background:#000!important";
  }

  function fillChain(box, v) {
    var node = v ? v.parentElement : null;
    var guard = 0;
    while (node && node !== box && guard++ < 12) {
      fillInner(node);
      node = node.parentElement;
    }
  }

  function flattenPlayer(box) {
    var nodes = box.querySelectorAll(
      ".client-only,.mgtv-live-player,.live-player-inner,.video-inner," +
      "#playercontainer,.cyberplayer,.video-con,.player-inner"
    );
    for (var i = 0; i < nodes.length; i++) fillInner(nodes[i]);
  }

  function hideSiteChrome(box) {
    var nodes = box.querySelectorAll(
      ".poster,.poster-con,.poster-con-cover,.playBtn,.play-btn," +
      ".loading,.loading-main,.pic-loading,.player-mask,.player-layer," +
      ".vjs-poster,.vjs-loading-spinner"
    );
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!el || el.tagName === "VIDEO" || el.querySelector("video")) continue;
      el.style.setProperty("display", "none", "important");
    }
  }

  function applyPlayback(v) {
    if (!v) return;
    try {
      v.playbackRate = speed || 1;
    } catch (e) {}
  }

  function layout() {
    var docs = sameOriginDocs();
    for (var i = 0; i < docs.length; i++) {
      try { cssOnce(docs[i]); } catch (e) {}
    }
    var s = viewport();
    if (s.w < 8 || s.h < 8) return false;

    var v = videoEl();
    if (!v) return false;

    var box = playerBox();
    if (box && box !== v) {
      hideSiblings(box);
      unclip(box);
      pinBox(box, s);
      flattenPlayer(box);
      hideSiteChrome(box);
      unclip(v);
      fillChain(box, v);
      fillVideo(v);
    } else {
      pinBox(v, s);
      fillVideo(v);
    }
    applyPlayback(v);
    return true;
  }

  function normalize(text) {
    return (text || "").replace(/\s+/g, "").trim();
  }

  function looksClickable(el) {
    if (!el || !el.tagName) return false;
    var cls = String(el.className || "");
    if (/player/i.test(cls)) return false;
    return el.tagName === "A" ||
      /channel|item|tab|nav|list|label/i.test(cls) ||
      el.getAttribute("role") === "button";
  }

  function fireClick(el) {
    try {
      var event = new MouseEvent("click", {
        bubbles: true,
        cancelable: true,
        view: window
      });
      el.dispatchEvent(event);
      return true;
    } catch (e) {
      try {
        el.click();
        return true;
      } catch (ignored) {
        return false;
      }
    }
  }

  function insidePlayer(el) {
    try {
      return !!el.closest(
        ".mgtv-live-player,.player-container,.video-player,.videoDiv," +
        "#playercontainer,[class*='player-'],[class*='livePlayer']"
      );
    } catch (e) {
      return false;
    }
  }

  function siteChannelNodes() {
    if (isNmtvHost()) {
      return document.querySelectorAll(
        ".tv-list .collapse-item .c-label, .collapse-box .collapse-item .c-label"
      );
    }
    if (isNgczHost()) {
      return document.querySelectorAll("#channelList > li");
    }
    if (isMgtvHost()) {
      return document.querySelectorAll("a.channel");
    }
    return null;
  }

  function clickChannel(name) {
    var target = normalize(name);
    if (!target) return false;

    var nodes = siteChannelNodes();
    if (nodes) {
      for (var i = 0; i < nodes.length; i++) {
        var node = nodes[i];
        var label = node.querySelector ? node.querySelector(".name,.channel_name") : null;
        var text = normalize(label ? label.textContent : node.textContent);
        if (text !== target) continue;
        if (fireClick(node)) return true;
      }
    }

    var selectors = [
      "[class*='channel'] li",
      "[class*='channel'] a",
      "[class*='channel'] div",
      "[class*='channel'] span",
      "[class*='list'] li",
      "[class*='list'] a",
      "[class*='tab'] li",
      "[class*='tab'] a",
      "a",
      "li"
    ];
    var best = null;
    for (var s = 0; s < selectors.length && !best; s++) {
      var list = document.querySelectorAll(selectors[s]);
      for (var j = 0; j < list.length; j++) {
        var el = list[j];
        if (insidePlayer(el)) continue;
        var raw = normalize(el.textContent);
        if (raw !== target || raw.length > target.length + 6) continue;
        best = el;
        break;
      }
    }
    if (!best) return false;

    var clickable = best;
    for (var depth = 0; depth < 5 && clickable; depth++) {
      if (looksClickable(clickable)) {
        if (fireClick(clickable)) return true;
      }
      clickable = clickable.parentElement;
    }
    return fireClick(best);
  }

  function waitReady(token) {
    if (readyTimer) clearInterval(readyTimer);
    var tries = 0;
    readyTimer = setInterval(function () {
      if (window.__bbSwitchAt && Date.now() - window.__bbSwitchAt < 1800) {
        return;
      }
      var v = videoEl();
      if (v) {
        layout();
        if (v.readyState >= 2 && v.videoWidth > 0) {
          clearInterval(readyTimer);
          readyTimer = 0;
          window.__bbSwitchAt = 0;
          callNative("onReady", token);
          return;
        }
      }
      if (++tries > 160) {
        clearInterval(readyTimer);
        readyTimer = 0;
      }
    }, 250);
  }

  window.__tvboxBoot = function (seq, name) {
    window.__bbSeq = seq;
    try { layout(); } catch (e) {}
    try { waitReady(seq); } catch (e) {}
    if (!window.__bbLayoutTimer) {
      window.__bbLayoutTimer = setInterval(function () {
        try { layout(); } catch (e) {}
      }, 1000);
    }
    if (name) {
      var tries = 0;
      var clickTimer = setInterval(function () {
        var ok = false;
        try { ok = clickChannel(name); } catch (e) {}
        if (ok || ++tries >= 40) {
          clearInterval(clickTimer);
        }
      }, 300);
    }
  };

  window.__tvboxInPageGo = function (url, name, seq) {
    window.__bbSeq = seq;
    window.__bbSwitchAt = Date.now();
    if (clickChannel(name)) {
      callNative("onSwitchAccepted", seq);
      waitReady(seq);
    } else {
      window.__bbSwitchAt = 0;
      callNative("onSwitchFailed", seq);
    }
  };

  window.__tvboxPause = function () {
    window.__bbMediaPaused = 1;
    var docs = sameOriginDocs();
    for (var d = 0; d < docs.length; d++) {
      var list = docs[d].querySelectorAll("video");
      for (var i = 0; i < list.length; i++) {
        try {
          list[i].pause();
        } catch (e) {}
      }
    }
  };

  window.__tvboxPlay = function () {
    window.__bbMediaPaused = 0;
    var v = videoEl();
    if (v) {
      try {
        v.play();
      } catch (e) {}
    }
  };

  window.__tvboxSetScale = function (mode) {
    fitMode = mode === "cover" ? "cover" : mode === "fill" ? "fill" : "contain";
    window.__bbFit = fitMode;
    var v = videoEl();
    if (v) fillVideo(v);
    layout();
  };

  window.__tvboxSetSpeed = function (value) {
    var parsed = parseFloat(value);
    speed = isFinite(parsed) && parsed > 0 ? parsed : 1;
    window.__bbSpeed = speed;
    applyPlayback(videoEl());
  };

  window.__tvboxRelayout = function () {
    var el = playerBox();
    if (el) el.removeAttribute(BOX_ATTR);
    var v = videoEl();
    if (v) v.removeAttribute(BOX_ATTR);
    layout();
  };

  cssOnce();
})();
