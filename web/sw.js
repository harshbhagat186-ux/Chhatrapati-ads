// Makes the app open instantly: its own screens and the small preview pictures come from the phone's
// cache, and are refreshed in the background. The list (data.json) and full-HD files come from the network.
var CACHE = "chhatrapati-shell-v2";
var THUMBS = "chhatrapati-thumbs-v1";
var SHELL = ["./", "index.html", "style.css?v=2", "app.js?v=2", "manifest.webmanifest", "icons/icon-180.png", "icons/icon-192.png"];

self.addEventListener("install", function (e) {
  e.waitUntil(caches.open(CACHE).then(function (c) { return c.addAll(SHELL); }).then(function () { return self.skipWaiting(); }));
});
self.addEventListener("activate", function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return k !== CACHE && k !== THUMBS; }).map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});
self.addEventListener("fetch", function (e) {
  var url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  var path = url.pathname.split("/").pop();
  if (/^t-.*\.jpg$/.test(path)) {
    // Preview pictures never change (their names carry a version): keep them, newest 600.
    e.respondWith(caches.open(THUMBS).then(function (c) {
      return c.match(e.request).then(function (hit) {
        return hit || fetch(e.request).then(function (r) {
          if (r.ok) {
            c.put(e.request, r.clone());
            c.keys().then(function (k) { k.slice(0, Math.max(0, k.length - 600)).forEach(function (x) { c.delete(x); }); });
          }
          return r;
        });
      });
    }));
    return;
  }
  var isShell = e.request.mode === "navigate" || /\.(css|js|webmanifest|png)$/.test(path);
  if (!isShell) return; // data.json and the full-HD files: straight from the network
  // Cached copy at once (fast start even on slow data), updated in the background for next time.
  e.respondWith(caches.open(CACHE).then(function (c) {
    return c.match(e.request, { ignoreSearch: e.request.mode === "navigate" }).then(function (hit) {
      var net = fetch(e.request).then(function (r) {
        if (r.ok) c.put(e.request, r.clone());
        return r;
      });
      if (hit) { net.catch(function () {}); return hit; }
      return net.catch(function () { return c.match("index.html"); });
    });
  }));
});
