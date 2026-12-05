#!/usr/bin/env python3
"""Builds the iPhone web app (GitHub Pages site) from web/ and index.json.

The full-HD files of the last KEEP_DAYS days are copied onto the site itself, because iPhone
Safari can only save or share a file that comes from the same website (GitHub release files
can be shown but not shared). Older days still show, from the release links.
Small preview images are made for the grid so it loads fast on mobile data.

Usage: python3 tools/make_site.py index.json web _site [cache_dir]
"""
import json
import os
import shutil
import sys
import urllib.request

from PIL import Image

KEEP_DAYS = int(os.environ.get("KEEP_DAYS", "45"))
THUMB_W = 360


def fetch(url, dest):
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    tmp = dest + ".part"
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "chhatrapati-site"})
            with urllib.request.urlopen(req, timeout=120) as r, open(tmp, "wb") as f:
                shutil.copyfileobj(r, f)
            os.replace(tmp, dest)
            return True
        except Exception as e:  # noqa: BLE001
            print(f"  retry {attempt + 1} {url}: {e}", file=sys.stderr)
    return False


def thumb(src, dest):
    with Image.open(src) as im:
        w, h = im.size
        im = im.convert("RGB")
        im.thumbnail((THUMB_W if w <= h else THUMB_W * 2, 10000))
        im.save(dest, "JPEG", quality=78, optimize=True, progressive=True)
        return w, h


def main(index_path, web_dir, out_dir, cache_dir=None):
    cache_dir = cache_dir or os.path.join(out_dir, "..", ".site-cache")
    index = json.load(open(index_path, encoding="utf-8"))
    if os.path.exists(out_dir):
        shutil.rmtree(out_dir)
    shutil.copytree(web_dir, out_dir)
    os.makedirs(cache_dir, exist_ok=True)
    keep = set()
    days_out = []
    for n, day in enumerate(index.get("days", [])):
        local = n < KEEP_DAYS
        items = []
        for it in day["items"]:
            item = {"type": it["type"], "title": it["title"], "name": it["file"].split(".")[0] + "." + it["file"].rsplit(".", 1)[1],
                    "url": it["url"], "thumb": it.get("thumb") or ""}
            if local:
                rel = f'm/{day["date"]}/{it["file"]}'
                cached = os.path.join(cache_dir, day["date"], it["file"])
                if os.path.exists(cached) or fetch(it["url"], cached):
                    keep.add(cached)
                    dest = os.path.join(out_dir, rel)
                    os.makedirs(os.path.dirname(dest), exist_ok=True)
                    shutil.copy2(cached, dest)
                    item["url"] = rel
                    # Preview picture: the photo itself, or the reel's poster frame.
                    src = cached if it["type"] == "photo" else None
                    if it["type"] == "video" and it.get("thumb"):
                        tname = it["file"].rsplit(".", 1)[0] + ".poster.jpg"
                        tcached = os.path.join(cache_dir, day["date"], tname)
                        if os.path.exists(tcached) or fetch(it["thumb"], tcached):
                            keep.add(tcached)
                            src = tcached
                    if src:
                        trel = f'm/{day["date"]}/t-{os.path.basename(src).rsplit(".", 1)[0]}.jpg'
                        try:
                            w, h = thumb(src, os.path.join(out_dir, trel))
                            item["thumb"] = trel
                            item["w"], item["h"] = w, h
                        except Exception as e:  # noqa: BLE001
                            print(f"  no thumb for {src}: {e}", file=sys.stderr)
            if "w" not in item:
                # Special banners are landscape, everything else is a 1080x1920 story.
                item["w"], item["h"] = (1920, 1080) if "banner" in it["file"] else (1080, 1920)
            items.append(item)
        days_out.append({"date": day["date"], "items": items})
    # Drop cached files of days that fell out of the window.
    for root, _, files in os.walk(cache_dir):
        for f in files:
            p = os.path.join(root, f)
            if p not in keep:
                os.remove(p)
    data = {"updated": index.get("updated"), "days": days_out}
    if index.get("app"):
        data["apk"] = index["app"]["url"]
    with open(os.path.join(out_dir, "data.json"), "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, separators=(",", ":"))
    open(os.path.join(out_dir, ".nojekyll"), "w").close()
    print(f"site: {len(days_out)} days, {min(KEEP_DAYS, len(days_out))} with local full-HD files")


if __name__ == "__main__":
    main(*sys.argv[1:])
