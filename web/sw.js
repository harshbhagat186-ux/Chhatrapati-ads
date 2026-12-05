// Keeps the app's own screens available offline; ads and the list always come fresh from the network.
var CACHE = "chhatrapati-shell-v1";
var SHELL = ["./", "index.html", "style.css?v=1", "app.js?v=1", "manifest.webmanifest", "icons/icon-180.png", "icons/icon-192.png"];

self.addEventListener("install", function (e) {
  e.waitUntil(caches.open(CACHE).then(function (c) { return c.addAll(SHELL); }).then(function () { return self.skipWaiting(); }));
});
self.addEventListener("activate", function (e) {
  e.waitUntil(caches.keys().then(function (keys) {
    return Promise.all(keys.filter(function (k) { return k !== CACHE; }).map(function (k) { return caches.delete(k); }));
  }).then(function () { return self.clients.claim(); }));
});
self.addEventListener("fetch", function (e) {
  var url = new URL(e.request.url);
  if (e.request.method !== "GET" || url.origin !== location.origin) return;
  var path = url.pathname.split("/").pop();
  var isShell = e.request.mode === "navigate" || /\.(css|js|webmanifest|png)$/.test(path);
  if (!isShell) return; // data.json and the ad files: straight from the network
  // Network first so updates show at once, cached copy when offline.
  e.respondWith(fetch(e.request).then(function (r) {
    var copy = r.clone();
    caches.open(CACHE).then(function (c) { c.put(e.request, copy); });
    return r;
  }).catch(function () {
    return caches.match(e.request).then(function (m) { return m || caches.match("index.html"); });
  }));
});
