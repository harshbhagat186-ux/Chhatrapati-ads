#!/usr/bin/env python3
"""Adds a small preview (<photo>.thumb.jpg) to every recent daily release whose photos lack one.

The app's grid shows these previews (about 60-120 KB) instead of the full-HD photos (400-700 KB),
so it opens fast on mobile data. New days get their previews from adgen/daily.py; this fills in
older days and any day that was made without them. Safe to run again: it only adds what is missing.

Usage: GITHUB_TOKEN=... python3 tools/make_thumbs.py owner/repo [days]
"""
import io
import json
import os
import re
import sys
import urllib.parse
import urllib.request

from PIL import Image

DATE_TAG = re.compile(r"^\d{4}-\d{2}-\d{2}$")
PHOTO_EXT = (".png", ".jpg", ".jpeg", ".webp")
TOKEN = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")


def call(url, data=None, ctype=None, method=None):
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Accept", "application/vnd.github+json")
    req.add_header("User-Agent", "chhatrapati-thumbs")
    if TOKEN:
        req.add_header("Authorization", "Bearer " + TOKEN)
    if ctype:
        req.add_header("Content-Type", ctype)
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def small(jpeg_bytes):
    im = Image.open(io.BytesIO(jpeg_bytes)).convert("RGB")
    w, h = im.size
    im.thumbnail((960 if w > h else 540, 10000), Image.LANCZOS)
    out = io.BytesIO()
    im.save(out, "JPEG", quality=80, progressive=True)
    return out.getvalue()


def main(repo, days=60):
    rels = json.loads(call(f"https://api.github.com/repos/{repo}/releases?per_page={min(int(days), 100)}"))
    added = 0
    for rel in rels:
        if rel.get("draft") or not DATE_TAG.match(rel["tag_name"]):
            continue
        names = {a["name"] for a in rel["assets"]}
        for a in rel["assets"]:
            name = a["name"]
            low = name.lower()
            if not low.endswith(PHOTO_EXT) or low.endswith(".thumb.jpg"):
                continue
            tname = name.rsplit(".", 1)[0] + ".thumb.jpg"
            if tname in names:
                continue
            try:
                data = small(call(a["browser_download_url"]))
                upload = rel["upload_url"].split("{")[0] + "?name=" + urllib.parse.quote(tname)
                call(upload, data=data, ctype="image/jpeg", method="POST")
                names.add(tname)
                added += 1
                print(f"{rel['tag_name']}: {tname} ({len(data) // 1024} KB)")
            except Exception as e:  # noqa: BLE001
                print(f"{rel['tag_name']}: no preview for {name}: {e}", file=sys.stderr)
    print(f"previews added: {added}")


if __name__ == "__main__":
    main(*sys.argv[1:])
