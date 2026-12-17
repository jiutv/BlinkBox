(function () {
  if (window.__bbLiveInstalled) return;
  window.__bbLiveInstalled = 1;
  window.__bbFit = window.__bbFit || "contain";
  window.__bbSpeed = window.__bbSpeed || 1;

  var BOX_ATTR = "data-bb-box";
  var CSS_ID = "bb-live-css";
  var pickGen = 0;
  var wantKey = "";
  var timer = 0;
  var laying = 0;
  var boot = 0;
  var needNew = 0;
  var prevSrc = "";
  var prevTime = 0;
  var seenGap = 0;
  var lastTime = 0;
  var stallSince = 0;

  function callNative(method, arg) {
    try {
      var api = window.TvboxWebLive;
      if (!api || typeof api[method] !== "function") return;
      if (arguments.length > 1) api[method](arg);
      else api[method]();
    } catch (e) {}
  }

  function currentSeq() {
    var n = parseInt(window.__bbSeq || "0", 10);
    return isNaN(n) ? 0 : n;
  }

  function seqOf(value) {
    var n = parseInt(value, 10);
    return isNaN(n) ? currentSeq() : n;
  }

  function cssOnce() {
    var head = document.head || document.documentElement;
    if (!head || document.getElementById(CSS_ID)) return;

    if (!document.getElementById("bb-live-viewport")) {
      var meta = document.createElement("meta");
      meta.id = "bb-live-viewport";
      meta.name = "viewport";
      meta.content = "width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no";
      head.insertBefore(meta, head.firstChild);
    }

    var style = document.createElement("style");
    style.id = CSS_ID;
    style.textContent =
      "html,body{margin:0!important;padding:0!important;overflow:hidden!important;" +
      "background:#000!important;width:100%!important;height:100%!important}" +
      ".play-div{height:auto!important;padding:0!important}" +
      "header,.header,.max-footer,.footer,.tv-zhan,.tv-main-con-r," +
      ".y-full-control,.y-control-outside,.y-progress-wrapper,.y-full-bg," +
      ".volume-muted-tip,.volume-muted-tip-container,.voice-control-cont,.video-status-tip," +
      ".tv-main-con-l-vid .con,.tv-main-con-l-vid .black-bg," +
      ".tv-main-con-l-vid .trans-black-bg,.tv-main-con-l-vid .loading," +
      ".tv-main-con-l-vid .loading-main,.tv-main-con-l-vid .loading1," +
      ".tv-main-con-l-vid .pic-loading,.tv-main-con-l-vid .poster-con," +
      ".tv-main-con-l-vid .poster-con-cover,.tv-main-con-l-vid .playBtn," +
      ".tv-main-con-l-vid .play-btn," +
      ".video-js .vjs-control-bar,.video-js .vjs-big-play-button," +
      ".video-js .vjs-poster,.video-js .vjs-loading-spinner," +
      ".video-js .vjs-text-track-display,.video-js .vjs-error-display," +
      ".video-js .vjs-modal-dialog,.video-js .vjs-resize-manager" +
      "{display:none!important;visibility:hidden!important;pointer-events:none!important}" +
      "video{object-fit:" + (window.__bbFit || "contain") + "!important;object-position:center center!important;" +
      "transform:none!important;zoom:1!important;background:#000!important}" +
      "video::-webkit-media-controls{display:none!important}";
    head.appendChild(style);
  }

  function viewport() {
    var v = window.visualViewport;
    if (v && v.width > 0 && v.height > 0) {
      return { x: v.offsetLeft || 0, y: v.offsetTop || 0, w: v.width, h: v.height };
    }
    return { x: 0, y: 0, w: window.innerWidth || 0, h: window.innerHeight || 0 };
  }

  function largestVideo() {
    var list = document.querySelectorAll("video");
    var best = null;
    var bestArea = 0;
    for (var i = 0; i < list.length; i++) {
      var v = list[i];
      var w = v.clientWidth || v.videoWidth || 0;
      var h = v.clientHeight || v.videoHeight || 0;
      var area = w * h;
      if (!best || area > bestArea) {
        best = v;
        bestArea = area;
      }
    }
    if (!best && list.length) best = list[0];
    return best;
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
    var box = document.querySelector(".tv-main-con-l-vid");
    if (box) return box;
    var v = largestVideo();
    return v ? containerFor(v) : null;
  }

  function videoEl() {
    var box = playerBox();
    if (!box) return largestVideo();
    if (box.tagName === "VIDEO") return box;
    return box.querySelector("video") || largestVideo();
  }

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
        n.style.setProperty("clip-path", "none", "important");
        n.style.setProperty("zoom", "1", "important");
        n.style.setProperty("background", "#000", "important");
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

  function pinVideo(v, s) {
    if (!v || !v.style || s.w < 8 || s.h < 8) return;
    var key = "v:" + s.x + "," + s.y + "," + s.w + "," + s.h;
    if (v.getAttribute(BOX_ATTR) === key) return;
    v.setAttribute(BOX_ATTR, key);
    try {
      v.removeAttribute("width");
      v.removeAttribute("height");
      v.controls = false;
      v.setAttribute("playsinline", "");
      v.setAttribute("webkit-playsinline", "true");
    } catch (e) {}
    v.style.cssText =
      "display:block!important;position:fixed!important;" +
      "left:" + s.x + "px!important;top:" + s.y + "px!important;" +
      "width:" + s.w + "px!important;height:" + s.h + "px!important;" +
      "max-width:none!important;max-height:none!important;min-width:0!important;min-height:0!important;" +
      "margin:0!important;padding:0!important;border:none!important;" +
      "object-fit:" + (window.__bbFit || "contain") + "!important;object-position:center center!important;" +
      "z-index:9998!important;background:#000!important;transform:none!important;zoom:1!important";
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
      v.removeAttribute("x5-video-player-fullscreen");
      v.removeAttribute("x5-video-orientation");
      v.setAttribute("playsinline", "");
      v.setAttribute("webkit-playsinline", "true");
    } catch (e) {}
    v.style.cssText =
      "display:block!important;position:absolute!important;" +
      "left:0!important;top:0!important;right:0!important;bottom:0!important;" +
      "width:100%!important;height:100%!important;" +
      "max-width:100%!important;max-height:100%!important;min-width:0!important;min-height:0!important;" +
      "margin:0!important;padding:0!important;border:none!important;" +
      "object-fit:" + (window.__bbFit || "contain") + "!important;object-position:center center!important;" +
      "transform:none!important;zoom:1!important;background:#000!important";
  }

  function flattenPlayer(box) {
    var nodes = box.querySelectorAll("live-player,.play-div,.play-div-div,.c-container,.video-con");
    for (var i = 0; i < nodes.length; i++) fillInner(nodes[i]);
  }

  function hideSiteChrome(box) {
    var nodes = box.querySelectorAll(
      ".con,.bg,.black-bg,.trans-black-bg,.loading,.loading-main,.loading1," +
      ".pic-loading,.poster-con,.poster-con-cover,.playBtn,.play-btn"
    );
    for (var i = 0; i < nodes.length; i++) {
      var el = nodes[i];
      if (!el || el.tagName === "VIDEO" || el.querySelector("video")) continue;
      el.style.setProperty("display", "none", "important");
      el.style.setProperty("visibility", "hidden", "important");
      el.style.setProperty("pointer-events", "none", "important");
    }
  }

  function layoutWork() {
    cssOnce();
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
      fillVideo(v);
    } else {
      pinVideo(v, s);
    }
    applyPlayback(v);

    window.__bbLayoutReady = !needNew;
    return true;
  }

  function applyPlayback(v) {
    if (!v) return;
    try {
      v.style.setProperty("object-fit", window.__bbFit || "contain", "important");
      v.playbackRate = window.__bbSpeed || 1;
    } catch (e) {}
  }

  window.__tvboxSetScale = function (mode) {
    window.__bbFit = mode === "cover" ? "cover" : mode === "fill" ? "fill" : "contain";
    var v = videoEl();
    if (v) fillVideo(v);
    layout();
  };

  window.__tvboxSetSpeed = function (speed) {
    var value = parseFloat(speed);
    if (!isFinite(value) || value <= 0) value = 1;
    window.__bbSpeed = value;
    var v = videoEl();
    if (v) {
      try {
        v.playbackRate = value;
        v.defaultPlaybackRate = value;
      } catch (e) {}
    }
  };

  function layout() {
    if (laying) return !!window.__bbLayoutReady;
    laying = 1;
    try {
      return layoutWork();
    } finally {
      laying = 0;
    }
  }

  function unmute() {
    if (window.__bbNativePaused || window.__bbMediaPaused) return;
    var v = videoEl();
    if (!v) return;
    try {
      v.controls = false;
      v.muted = false;
      v.volume = 1;
      if (v.paused) v.play();
    } catch (e) {}
  }

  function srcOf(v) {
    if (!v) return "";
    try {
      return v.currentSrc || v.src || "";
    } catch (e) {
      return "";
    }
  }

  function markSwitch() {
    var v = videoEl();
    prevSrc = srcOf(v);
    prevTime = v ? (v.currentTime || 0) : 0;
    seenGap = 0;
    needNew = 1;
    lastTime = 0;
    stallSince = 0;
    window.__bbLayoutReady = 0;
  }

  function pictureReady() {
    var v = videoEl();
    if (!v || v.videoWidth * v.videoHeight === 0 || v.readyState < 2) {
      if (needNew) seenGap = 1;
      return false;
    }
    if (!layout()) return false;
    if (!needNew) return true;

    var src = srcOf(v);
    if (prevSrc && src && src !== prevSrc) return true;
    if (v.currentTime + 0.35 < prevTime) return true;
    return !!seenGap;
  }

  function bindVideo(gen) {
    var v = videoEl();
    if (!v || v.getAttribute("data-bb-g") === String(gen)) return;
    v.setAttribute("data-bb-g", String(gen));

    function onEvent() {
      if (gen !== pickGen) return;
      if (v.readyState < 2 || v.videoWidth * v.videoHeight === 0) seenGap = 1;
      if (pictureReady()) tellReady(gen);
    }

    v.addEventListener("emptied", onEvent);
    v.addEventListener("loadstart", onEvent);
    v.addEventListener("loadeddata", onEvent);
    v.addEventListener("playing", onEvent);
    v.addEventListener("canplay", onEvent);
  }

  function tellReady(gen) {
    if (gen !== pickGen) return;
    if (!pictureReady()) return;
    needNew = 0;
    unmute();
    window.__bbLayoutReady = 1;
    var v = videoEl();
    lastTime = v ? (v.currentTime || 0) : 0;
    stallSince = 0;
    callNative("onReady", currentSeq());
  }

  function parsePid(url) {
    try {
      return new URL(url || location.href, location.href).searchParams.get("pid") || "";
    } catch (e) {
      return "";
    }
  }

  function compact(s) {
    return String(s || "").replace(/\s+/g, "");
  }

  function sameName(got, want) {
    var a = compact(got);
    var b = compact(want);
    if (!a || !b) return false;
    if (a === b) return true;
    return a === b + "综合" || a === b + "综合频道" ||
      b === a + "综合" || b === a + "综合频道";
  }

  function vmHasChange(vm) {
    if (!vm) return null;
    if (typeof vm.changeTV === "function") return vm;
    var children = vm.$children || [];
    for (var i = 0; i < children.length; i++) {
      var hit = vmHasChange(children[i]);
      if (hit) return hit;
    }
    return null;
  }

  function hallVm() {
    var n = document.querySelector(".tv-main-con-l-vid") ||
      document.querySelector(".tv-main-con") ||
      document.querySelector(".tv") ||
      document.getElementById("app") ||
      document.body;
    while (n) {
      var hit = vmHasChange(n.__vue__);
      if (hit) return hit;
      n = n.parentElement;
    }
    var app = document.getElementById("app");
    return vmHasChange(app && app.__vue__);
  }

  function items(vm) {
    var out = [];
    var tabs = vm.tvTabs;
    var i;
    if (tabs) {
      for (i = 0; i < tabs.length; i++) {
        if (tabs[i] && tabs[i].length) out = out.concat(tabs[i]);
      }
    }
    if (vm.tabA && vm.tabA.length) out = out.concat(vm.tabA);
    if (vm.tabB && vm.tabB.length) out = out.concat(vm.tabB);
    return out;
  }

  function findItem(vm, pid, name) {
    var list = items(vm);
    var i;
    if (pid) {
      for (i = 0; i < list.length; i++) {
        if (list[i] && String(list[i].pid) === String(pid)) return list[i];
      }
    }
    if (name) {
      for (i = 0; i < list.length; i++) {
        if (list[i] && sameName(list[i].channelName, name)) return list[i];
      }
    }
    return null;
  }

  function currentPid(vm) {
    return String((vm.tvIndex && vm.tvIndex.pid) || "");
  }

  function clickChannel(name) {
    if (!name) return -1;
    var nodes = document.querySelectorAll(".tv-main-con-r-list-left-imga");
    for (var i = 0; i < nodes.length; i++) {
      if (!sameName(nodes[i].textContent, name)) continue;
      if ((" " + (nodes[i].className || "") + " ").indexOf(" tvSelect ") >= 0) return 0;
      nodes[i].click();
      return 1;
    }
    return -1;
  }

  function changeTo(pid, name) {
    var vm = hallVm();
    if (vm) {
      if (pid && currentPid(vm) === String(pid)) return 0;
      var item = findItem(vm, pid, name);
      if (item) {
        if (String(item.pid) === currentPid(vm)) return 0;
        try {
          vm.changeTV(item);
          return 1;
        } catch (e) {
          return -1;
        }
      }
    }
    return clickChannel(name);
  }

  function waitFrame(gen) {
    var n = 0;
    function tick() {
      if (gen !== pickGen) return;
      try {
        layout();
        bindVideo(gen);
        if (pictureReady()) {
          tellReady(gen);
          return;
        }
      } catch (e) {}
      if (++n < 120) setTimeout(tick, n < 12 ? 80 : 150);
    }
    tick();
  }

  window.__tvboxBoot = function (seq) {
    window.__bbSeq = seqOf(seq);
    window.__bbMediaPaused = 0;
    pickGen += 1;
    waitFrame(pickGen);
  };

  window.__tvboxInPageGo = function (url, liveName, seq) {
    var token = seqOf(seq);
    window.__bbSeq = token;
    window.__bbMediaPaused = 0;

    var pid = parsePid(url || location.href);
    var name = compact(liveName);
    var next = pid ? ("pid:" + pid) : (name ? ("nm:" + name) : "");

    if (next && next === wantKey) {
      if (pictureReady()) tellReady(pickGen);
      else waitFrame(pickGen);
      return;
    }

    wantKey = next;
    pickGen += 1;
    var gen = pickGen;

    if (timer) {
      clearTimeout(timer);
      timer = 0;
    }

    var n = 0;
    function tryGo() {
      if (gen !== pickGen) return;
      timer = 0;
      cssOnce();

      if (!pid && !name) {
        waitFrame(gen);
        return;
      }

      var hit = changeTo(pid, name);
      if (hit < 0) {
        if (++n < 12) {
          timer = setTimeout(tryGo, 150);
        } else {
          callNative("onSwitchFailed", token);
          waitFrame(gen);
        }
        return;
      }

      callNative("onSwitchAccepted", token);
      if (hit > 0) markSwitch();
      waitFrame(gen);
    }
    tryGo();
  };

  window.__tvboxRelayout = function () {
    var el = playerBox();
    if (el) el.removeAttribute(BOX_ATTR);
    var v = videoEl();
    if (v) v.removeAttribute(BOX_ATTR);
    layout();
  };

  window.__tvboxPause = function () {
    window.__bbMediaPaused = 1;
    var list = document.querySelectorAll("video,audio");
    for (var i = 0; i < list.length; i++) {
      try {
        list[i].pause();
      } catch (e) {}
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

  cssOnce();

  if (!window.__bbResizeBound) {
    window.__bbResizeBound = 1;
    if (window.visualViewport) {
      window.visualViewport.addEventListener("resize", window.__tvboxRelayout);
      window.visualViewport.addEventListener("scroll", window.__tvboxRelayout);
    }
    window.addEventListener("resize", window.__tvboxRelayout);
  }

  setInterval(function () {
    if (!window.__bbLayoutReady) {
      stallSince = 0;
      return;
    }
    var v = videoEl();
    if (!v || v.paused) {
      stallSince = 0;
      return;
    }
    if (v.currentTime !== lastTime) {
      lastTime = v.currentTime;
      stallSince = 0;
      return;
    }
    if (!stallSince) stallSince = Date.now();
    if (Date.now() - stallSince > 15000) {
      stallSince = 0;
      callNative("onStall");
    }
  }, 1000);

  if (!boot) {
    boot = 1;
    setTimeout(function () {
      if (pickGen) return;
      pickGen = 1;
      waitFrame(1);
    }, 0);
  }
})();
