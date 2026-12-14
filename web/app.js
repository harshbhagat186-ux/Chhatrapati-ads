/* Chhatrapati Bullion Ads: web app for iPhone (and any phone). */
(function () {
  "use strict";
  var LIVE_INDEX = "https://raw.githubusercontent.com/harshbhagat186-ux/Chhatrapati-ads/main/index.json";
  var $ = function (id) { return document.getElementById(id); };
  var hindi = localStorage.getItem("lang") === "hi";
  var days = [], flat = [], cur = -1, files = {}, ready = {};

  var T = {
    sub: ["Daily ads • Full HD • Share", "रोज़ के ऐड • Full HD • शेयर"],
    loading: ["Loading…", "लोड हो रहा है…"],
    install: ["Install on iPhone: tap", "iPhone पर ऐप जैसा चलाने के लिए"],
    install2: ["then “Add to Home Screen”", "दबाएँ, फिर “Add to Home Screen”"],
    today: ["Today • ", "आज • "],
    posters: ["Posters", "पोस्टर"],
    reels: ["Reels", "रील"],
    nPosters: [" posters · ", " पोस्टर · "],
    nReels: [" reels", " रील"],
    save: ["⬇ Save", "⬇ सेव करें"],
    share: ["➦ Share", "➦ शेयर करें"],
    shareAll: ["➦ Share all", "➦ सब शेयर करें"],
    preparing: ["Preparing…", "तैयार हो रहा है…"],
    ready: ["Ready, tap again", "तैयार है, फिर से दबाएँ"],
    saveHintIos: ["Tap Save, then “Save Image” / “Save Video” to keep it in Photos (Full HD)",
                  "सेव दबाएँ, फिर “Save Image” / “Save Video” दबाएँ: फोटो में Full HD सेव होगा"],
    saved: ["✓ Downloaded", "✓ डाउनलोड हो गया"],
    fail: ["Couldn't load, check internet", "लोड नहीं हो पाया, इंटरनेट चेक करें"],
    noList: ["Couldn't load the list. Check internet and tap ⟳.", "लिस्ट लोड नहीं हो पाई। इंटरनेट चेक करें और ⟳ दबाएँ।"],
    none: ["No ads yet.", "अभी कोई ऐड नहीं है।"],
    linkOnly: ["This older ad can only be shared as a link", "यह पुराना ऐड सिर्फ लिंक से शेयर हो सकता है"],
    copied: ["Link copied", "लिंक कॉपी हो गया"],
    poster: ["Poster", "पोस्टर"],
    reel: ["Reel", "रील"]
  };
  function t(k) { return T[k][hindi ? 1 : 0]; }

  var ua = navigator.userAgent;
  var isIOS = /iPad|iPhone|iPod/.test(ua) || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
  var standalone = window.navigator.standalone || matchMedia("(display-mode: standalone)").matches;

  function toast(msg, ms) {
    var el = $("toast");
    el.textContent = msg; el.hidden = false;
    clearTimeout(toast.h); toast.h = setTimeout(function () { el.hidden = true; }, ms || 2600);
  }

  function istToday() {
    return new Date(Date.now() + 5.5 * 3600e3).toISOString().slice(0, 10);
  }
  function prettyDate(ymd) {
    var p = ymd.split("-"), d = new Date(Date.UTC(+p[0], +p[1] - 1, +p[2]));
    var s = d.toLocaleDateString(hindi ? "hi-IN" : "en-IN", { weekday: "long", day: "numeric", month: "long", year: "numeric", timeZone: "UTC" });
    return (ymd === istToday() ? t("today") : "") + s;
  }
  function label(it) {
    // "Good morning gujarati" -> "Good morning · ગુજરાતી"
    var m = it.title.match(/^(.*?)\s*(gujarati|hindi|english)$/i);
    var langs = { gujarati: "ગુજરાતી", hindi: "हिंदी", english: "English" };
    return m ? (m[1] || "") + " · " + langs[m[2].toLowerCase()] : it.title;
  }
  function shortLabel(it) {
    // Tiles are small: show only the language (or "Special" for the banner).
    var l = label(it).split(" · ");
    return /banner/i.test(it.title) ? (hindi ? "स्पेशल" : "Special") + " · " + (l[1] || "") : (l[1] || l[0]);
  }
  function isLocal(it) { return !/^https?:/.test(it.url); }

  /* ---------- data ---------- */
  function getJSON(url) {
    return fetch(url, { cache: "no-store" }).then(function (r) {
      if (!r.ok) throw new Error(r.status); return r.json();
    });
  }
  // The list shows at once from what this phone saw last time; the site list and the live GitHub list
  // then fill in, each as soon as it arrives (the live one can be slow, so nothing waits for it).
  var siteDays = null, liveIdx = null, shownKey = "";
  function merged() {
    var out = siteDays ? siteDays.slice() : [];
    // Ads published after the site was last rebuilt: show them from GitHub directly.
    if (liveIdx && liveIdx.days) {
      var have = {}; out.forEach(function (d) { have[d.date] = true; });
      liveIdx.days.forEach(function (d) {
        if (have[d.date]) return;
        out.push({ date: d.date, items: d.items.map(function (it) {
          var wide = /banner/.test(it.file);
          return { type: it.type, title: it.title, name: it.file.replace(/\.\d+\.(\w+)$/, ".$1"), url: it.url,
                   thumb: it.thumb, w: wide ? 1920 : 1080, h: wide ? 1080 : 1920 };
        }) });
      });
    }
    out.sort(function (a, b) { return a.date < b.date ? 1 : -1; });
    return out;
  }
  function show(list) {
    var key = JSON.stringify(list);
    if (key === shownKey) return; // nothing new: keep the screen as it is
    shownKey = key;
    days = list;
    try { localStorage.setItem("days", key); } catch (e) { /* full */ }
    render();
  }
  function load() {
    $("refresh").classList.add("spin");
    var site = getJSON("data.json?t=" + Date.now()).then(function (d) { siteDays = d.days; show(merged()); });
    var live = getJSON(LIVE_INDEX + "?t=" + Date.now()).then(function (d) { liveIdx = d; if (siteDays) show(merged()); });
    // If the site list fails, the live list alone is still worth showing.
    live.catch(function () {}).then(function () { return site; }).catch(function () {
      if (liveIdx) show(merged());
    });
    Promise.all([site.catch(function () { return "x"; }), live.catch(function () { return "x"; })]).then(function (r) {
      $("refresh").classList.remove("spin");
      if (r[0] === "x" && r[1] === "x" && !days.length) $("list").innerHTML = '<p class="msg">' + t("noList") + "</p>";
    });
  }

  /* ---------- list ---------- */
  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text != null) e.textContent = text;
    return e;
  }
  function render() {
    var list = $("list");
    list.innerHTML = "";
    flat = [];
    if (!days.length) { list.innerHTML = '<p class="msg">' + t("none") + "</p>"; return; }
    var today = istToday();
    days.forEach(function (day) {
      var photos = day.items.filter(function (i) { return i.type === "photo"; });
      var videos = day.items.filter(function (i) { return i.type === "video"; });
      var card = el("section", "day" + (day.date === today ? " today" : ""));
      var head = el("div", "dhead");
      var name = el("div", "dname", prettyDate(day.date));
      name.appendChild(el("small", null, photos.length + t("nPosters") + videos.length + t("nReels")));
      head.appendChild(name);
      if (day.items.some(isLocal) && navigator.canShare) {
        var all = el("button", "all", t("shareAll"));
        all.type = "button";
        all.onclick = function () { shareAll(day, all); };
        head.appendChild(all);
      }
      card.appendChild(head);
      [[photos, "posters"], [videos, "reels"]].forEach(function (g) {
        if (!g[0].length) return;
        card.appendChild(el("div", "sect", t(g[1])));
        var grid = el("div", "grid");
        g[0].forEach(function (it) {
          var idx = flat.push(it) - 1;
          var b = el("button", "tile" + (it.w > it.h ? " wide" : ""));
          b.type = "button";
          b.setAttribute("aria-label", label(it));
          if (it.thumb) {
            var img = el("img"); img.loading = "lazy"; img.decoding = "async"; img.alt = ""; img.src = it.thumb;
            b.appendChild(img);
          }
          if (it.type === "video") b.appendChild(el("span", "play", "▶"));
          b.appendChild(el("span", "lab", shortLabel(it)));
          b.onclick = function () { openViewer(idx); };
          grid.appendChild(b);
        });
        card.appendChild(grid);
      });
      list.appendChild(card);
    });
  }

  /* ---------- files (needed to save / share the real Full HD file) ---------- */
  function getFile(it) {
    if (!files[it.url]) {
      files[it.url] = fetch(it.url).then(function (r) {
        if (!r.ok) throw new Error(r.status);
        return r.blob();
      }).then(function (b) {
        var type = it.type === "video" ? "video/mp4" : "image/jpeg";
        var f = new File([b], it.name, { type: type });
        ready[it.url] = f;
        return f;
      }).catch(function (e) { delete files[it.url]; throw e; });
    }
    return files[it.url];
  }
  function canShareFiles(list) {
    try { return !!(navigator.canShare && navigator.canShare({ files: list })); } catch (e) { return false; }
  }
  function absUrl(it) { return new URL(it.url, location.href).href; }

  function shareLink(it) {
    var url = absUrl(it);
    if (navigator.share) return navigator.share({ title: "Chhatrapati Bullion", url: url }).catch(function () {});
    if (navigator.clipboard) navigator.clipboard.writeText(url).then(function () { toast(t("copied")); });
    else window.open(url, "_blank");
  }
  function downloadFile(file) {
    var a = document.createElement("a");
    a.href = URL.createObjectURL(file); a.download = file.name;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(function () { URL.revokeObjectURL(a.href); }, 60000);
    toast(t("saved"));
  }

  // iPhone needs the share sheet to be opened right after the tap, so the file is
  // fetched as soon as the ad is opened; if it isn't ready yet, we say "tap again".
  function act(kind, btn) {
    var it = flat[cur];
    if (!it) return;
    if (!isLocal(it)) {
      if (kind === "share") { toast(t("linkOnly")); shareLink(it); } else window.open(it.url, "_blank");
      return;
    }
    if (ready[it.url]) return go(ready[it.url]);
    var old = btn.textContent;
    btn.disabled = true; btn.textContent = t("preparing");
    getFile(it).then(function (f) {
      btn.disabled = false; btn.textContent = old;
      go(f);
    }, function () {
      btn.disabled = false; btn.textContent = old; toast(t("fail"));
    });
    function go(f) {
      var list = [f];
      if (kind === "save" && !(isIOS && canShareFiles(list))) return downloadFile(f);
      if (canShareFiles(list)) {
        navigator.share({ files: list }).catch(function (e) {
          if (e && e.name === "NotAllowedError") toast(t("ready"));
        });
      } else if (kind === "save") downloadFile(f);
      else shareLink(it);
    }
  }

  function shareAll(day, btn) {
    var items = day.items.filter(isLocal);
    var list = items.map(function (it) { return ready[it.url]; });
    if (list.every(Boolean)) {
      if (canShareFiles(list)) navigator.share({ files: list }).catch(function (e) {
        if (e && e.name === "NotAllowedError") toast(t("ready"));
      });
      else list.forEach(downloadFile);
      return;
    }
    btn.disabled = true; btn.textContent = t("preparing");
    Promise.all(items.map(getFile)).then(function (list) {
      btn.disabled = false;
      btn.textContent = t("shareAll") + " (" + list.length + ")";
      // Try straight away; if iPhone says the tap is too old, the button is ready for a second tap.
      if (canShareFiles(list)) navigator.share({ files: list }).catch(function (e) {
        if (e && e.name === "NotAllowedError") toast(t("ready"));
      });
    }, function () {
      btn.disabled = false; btn.textContent = t("shareAll"); toast(t("fail"));
    });
  }

  /* ---------- viewer ---------- */
  function openViewer(i) {
    cur = i;
    var it = flat[i], stage = $("vstage");
    stage.innerHTML = "";
    var m;
    if (it.type === "video") {
      m = el("video");
      m.controls = true; m.playsInline = true; m.setAttribute("playsinline", ""); m.autoplay = true;
      if (it.thumb) m.poster = it.thumb;
      if (isLocal(it)) {
        // Download the reel once and play that same file: Save and Share are then instant,
        // instead of the player and the share button each downloading it.
        var vid = m;
        var spin = el("div", "vload", t("loading"));
        stage.appendChild(spin);
        getFile(it).then(function (f) {
          if (flat[cur] !== it) return;
          spin.remove();
          vid.src = URL.createObjectURL(f);
          vid.play().catch(function () {});
        }, function () { spin.textContent = t("fail"); });
      } else {
        m.preload = "auto";
        m.src = it.url;
      }
    } else {
      m = el("img"); m.alt = label(it); m.src = it.url;
    }
    stage.appendChild(m);
    $("vtitle").textContent = label(it);
    $("vprev").disabled = i <= 0;
    $("vnext").disabled = i >= flat.length - 1;
    $("vsave").textContent = t("save");
    $("vshare").textContent = t("share");
    $("vhint").textContent = isIOS && isLocal(it) ? t("saveHintIos") : "";
    $("viewer").hidden = false;
    document.body.style.overflow = "hidden";
    if (location.hash !== "#view") history.pushState({ v: 1 }, "", "#view");
    if (isLocal(it)) getFile(it).catch(function () {});
  }
  function closeViewer(fromPop) {
    if ($("viewer").hidden) return;
    var v = $("vstage").querySelector("video");
    if (v) v.pause();
    $("vstage").innerHTML = "";
    $("viewer").hidden = true;
    document.body.style.overflow = "";
    if (!fromPop && location.hash === "#view") history.back();
  }
  function step(d) {
    var n = cur + d;
    if (n >= 0 && n < flat.length) openViewer(n);
  }

  /* ---------- wiring ---------- */
  try {
    var saved = localStorage.getItem("days");
    if (saved) { shownKey = saved; days = JSON.parse(saved); }
  } catch (e) { days = []; }
  function applyLang() {
    document.documentElement.lang = hindi ? "hi" : "en";
    $("lang").textContent = hindi ? "English" : "हिंदी";
    document.querySelectorAll("[data-t]").forEach(function (e) { e.textContent = t(e.dataset.t); });
  }
  $("lang").onclick = function () {
    hindi = !hindi; localStorage.setItem("lang", hindi ? "hi" : "en");
    applyLang(); render();
  };
  $("refresh").onclick = load;
  $("vclose").onclick = function () { closeViewer(false); };
  $("vprev").onclick = function () { step(-1); };
  $("vnext").onclick = function () { step(1); };
  $("vsave").onclick = function () { act("save", this); };
  $("vshare").onclick = function () { act("share", this); };
  window.addEventListener("popstate", function () { closeViewer(true); });
  document.addEventListener("keydown", function (e) {
    if ($("viewer").hidden) return;
    if (e.key === "Escape") closeViewer(false);
    if (e.key === "ArrowLeft") step(-1);
    if (e.key === "ArrowRight") step(1);
  });
  var sx = null, sy = 0;
  $("vstage").addEventListener("touchstart", function (e) { sx = e.touches[0].clientX; sy = e.touches[0].clientY; }, { passive: true });
  $("vstage").addEventListener("touchend", function (e) {
    if (sx == null) return;
    var dx = e.changedTouches[0].clientX - sx, dy = e.changedTouches[0].clientY - sy;
    sx = null;
    if (Math.abs(dx) > 60 && Math.abs(dx) > Math.abs(dy) * 1.5) step(dx < 0 ? 1 : -1);
  }, { passive: true });

  if (isIOS && !standalone && !localStorage.getItem("installHidden")) $("install").hidden = false;
  $("installClose").onclick = function () { $("install").hidden = true; localStorage.setItem("installHidden", "1"); };
  document.addEventListener("visibilitychange", function () { if (!document.hidden) load(); });

  if ("serviceWorker" in navigator) navigator.serviceWorker.register("sw.js").catch(function () {});
  if (location.hash === "#view") history.replaceState(null, "", location.pathname);
  applyLang();
  if (days.length) render();
  load();
})();
