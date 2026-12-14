"""Makes one day's ads: a festival greeting if the date is in calendar.json, else the weekday's regular ad.

Usage: python3 daily.py [YYYY-MM-DD] [out_dir] [--afternoon | --evening | --special]   (date defaults to today in India)
--special makes only the day's special banner (photo10/reel10, landscape).
--afternoon / --evening make that greeting instead (numbered from 11 / 21 so they sit after the morning files).
Writes <out_dir>/<date>/ with 1080x1920 photos and 8 s animated reels with music, in Gujarati, Hindi and English.
Needs node + playwright (Chromium), ffmpeg, numpy and scipy; the design lives in poster.html and changes every day (see DESIGN).
"""
import json, subprocess, sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

import music
from shop import BANK, LANDLINES, MOBILES, SHOP

HERE = Path(__file__).resolve().parent
LANGS = [("gu", "gujarati"), ("hi", "hindi"), ("en", "english")]
# poster.html (redesigned 2026-12-05) builds each poster from these choices. "family" is the design collection
# (velvet, marble, arch, pop, festive, glass): it moves one step a day and two per language, so the three
# languages of a day use three different collections and tomorrow uses the other three. The rest
# (palette, font, hero art, camera move) shift too, so the same collection looks different each time it returns.
DESIGN = {  # name: (number of options, step per day, step per language)
    "family": (6, 1, 2), "palette": (4, 1, 1), "font": (2, 1, 1), "hero": (3, 1, 1), "motion": (3, 2, 1),
}


def design(day, li):
    o = day.toordinal()
    # Palette and font also shift with the week so a collection never comes back in the same colours.
    return {k: (o * step + li * lang + (o // 6) * (k != "family")) % n for k, (n, step, lang) in DESIGN.items()}


def music_for(day, n):
    """Each reel gets its own music: a style that differs between the languages of a day and from yesterday."""
    o = day.toordinal()
    return music.STYLES[(o * 3 + n) % len(music.STYLES)], o * 31 + n
REEL_SECONDS = 10
# Harsh asked on 2026-12-05 to take GST and bank details off the ads; set True to show the bank line again.
SHOW_BANK = False


# On-request greetings for later in the day: titles, English subtitle, decoration, first file number.
SLOTS = {
    "afternoon": ({"gu": "શુભ બપોર", "hi": "शुभ दोपहर", "en_page": "Good Afternoon"}, "Good Afternoon",
                  "Have a pleasant afternoon", "coins", 10),
    "evening": ({"gu": "શુભ સંધ્યા", "hi": "शुभ संध्या", "en_page": "Good Evening"}, "Good Evening",
                "Have a peaceful evening", "diyas", 20),
}


def slot_plan(day, slot):
    titles, en, subtitle, decor, _ = SLOTS[slot]
    cal = json.loads((HERE / "calendar.json").read_text())
    entry = json.loads(json.dumps(cal["daily"][datetime.strptime(day, "%Y-%m-%d").weekday()]))
    entry.update(date=day, slug="good-" + slot, decor=decor, en=en)
    for lang in ("gu", "hi", "en_page"):
        entry[lang]["title"] = titles[lang]
    entry["en_page"]["subtitle"] = subtitle
    return [entry]


def plan(day):
    """Today's festival (or the weekday's regular ad), plus festivals of the next 2 days so they can go out early."""
    cal = json.loads((HERE / "calendar.json").read_text())
    d = datetime.strptime(day, "%Y-%m-%d")
    fest = [f for f in cal["festivals"] if f["date"] == day]
    if not fest:
        entry = dict(cal["daily"][d.weekday()], date=day, slug="good-morning")
        fest = [entry]
    soon = {(d + timedelta(days=k)).strftime("%Y-%m-%d") for k in (1, 2)}
    return fest + [f for f in cal["festivals"] if f["date"] in soon]


def render(spec, photo, reel, wav, music_key=None):
    """Photo + animated reel via headless Chromium (render.js), plus the reel's poster frame for the app."""
    if music_key:   # this reel's own track
        music.write(REEL_SECONDS, wav, seed=music_key[1], style=music_key[0])
    spec_file = photo.with_suffix(".json")
    spec_file.write_text(json.dumps(spec, ensure_ascii=False))
    subprocess.run(["node", str(HERE / "render.js"), str(spec_file), str(photo), str(reel), str(wav), str(REEL_SECONDS)], check=True)
    spec_file.unlink()
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-ss", "4", "-i", str(reel), "-frames:v", "1",
                    "-vf", "scale=540:-2", "-q:v", "4", str(reel.with_suffix(".thumb.jpg"))], check=True)
    # Small preview of the photo for the app's grid (the full-HD photo stays for saving and sharing).
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(photo),
                    "-vf", "scale='if(gt(iw,ih),960,540)':-2", "-q:v", "4", str(photo.with_suffix(".thumb.jpg"))], check=True)


def special_design(o):
    """special.html choices for day ordinal o. Each moves by a different step a day, so two days in a row
    never share a layout, palette, pattern or font, and the same layout comes back a week later in new colours.
    Layouts: 0 classic (printed banner), 1 royal, 2 split, 3 arch, 4 festive, 5 modern, 6 showcase."""
    return {"layout": (o + 3) % 7, "palette": (o * 3) % 8, "pattern": (o * 5 + o // 7) % 8,
            "font": (o * 7 + o // 7) % 30, "flip": (o // 7) % 2}


def special(day, out, wav):
    """The day's one special banner (1920x1080, landscape) in the style of the shop's printed banner.
    Language rotates Gujarati, Hindi, English; layout, colours, pattern, fonts and mirroring change daily (special_design)."""
    d = datetime.strptime(day, "%Y-%m-%d")
    o = d.toordinal()
    lang, lname = LANGS[o % 3]
    entry = plan(day)[0]
    title = (entry["en_page"] if lang == "en" else entry[lang])["title"]
    spec = {"template": "special.html", "size": [1920, 1080], "lang": lang,
            "design": special_design(o),
            "greeting": f"{title}  •  {d.day:02d} · {d.strftime('%B').upper()} · {d.year}",
            "shop": SHOP[lang], "mobiles": MOBILES, "landlines": LANDLINES, "bank": BANK, "show_bank": SHOW_BANK, "seed": o}
    photo = out / f"photo10-special-banner-{lname}.jpg"
    render(spec, photo, out / f"reel10-special-banner-{lname}.mp4", wav, music_for(d, 9))
    print(photo)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    slot = next((a[2:] for a in sys.argv[1:] if a[2:] in SLOTS), None)
    ist = datetime.now(timezone(timedelta(hours=5, minutes=30)))
    day = args[0] if args else ist.strftime("%Y-%m-%d")
    out = Path(args[1] if len(args) > 1 else "out") / day
    out.mkdir(parents=True, exist_ok=True)
    wav = out / "music.wav"
    n = SLOTS[slot][4] if slot else 0
    if not slot:
        special(day, out, wav)
    if "--special" in sys.argv:   # only the special banner (e.g. to add it to a day already made)
        wav.unlink(missing_ok=True)
        return
    for entry in (slot_plan(day, slot) if slot else plan(day)):
        for li, (lang, lname) in enumerate(LANGS):
            n += 1
            when = datetime.strptime(entry["date"], "%Y-%m-%d")
            # English pages keep their texts under "en_page" ("en" is the English subtitle of the other pages).
            text = entry["en_page"] if lang == "en" else entry[lang]
            g = design(datetime.strptime(day, "%Y-%m-%d"), li + 3 * ((n - 1) // 3))
            spec = {"template": "poster.html", "lang": lang, "design": g, "title": text["title"], "en": text.get("subtitle", entry["en"]), "lines": text["lines"],
                    "offer": text.get("offer", ""), "decor": entry["decor"],
                    "date_label": f"{when.day:02d} · {when.strftime('%B').upper()} · {when.year}",
                    "shop": SHOP[lang], "mobiles": MOBILES, "landlines": LANDLINES,
                    "bank": BANK, "show_bank": SHOW_BANK, "seed": n + int(day.replace("-", "")) % 1000}
            photo = out / f"photo{n:02d}-{entry['slug']}-{lname}.jpg"
            render(spec, photo, out / f"reel{n:02d}-{entry['slug']}-{lname}.mp4", wav, music_for(datetime.strptime(day, "%Y-%m-%d"), n))
            print(photo)
    wav.unlink(missing_ok=True)


if __name__ == "__main__":
    main()
