"""Original background music for the reels, synthesized from scratch (no samples, so no licence issues).

Eight styles, each with its own instruments, scale and rhythm; daily.py picks one per reel from the seed so the
music changes every day and between the languages. Each track also carries sound effects that land on the
reel's animation: a shimmer as the greeting appears (~0.4 s), a soft whoosh as the camera pulls back (~2.2 s)
and a sparkle as the shop panel lands (~3.4 s).

    python3 music.py seconds out.wav [seed]
"""
import sys, wave
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve

SR = 44100
STYLES = ["raga", "shehnai", "cinematic", "lofi", "aarti", "garba", "upbeat", "fusion"]


# ---------- building blocks ----------
def T(d):
    return np.arange(int(d * SR)) / SR


def lp(x, f, order=2):
    return sosfilt(butter(order, min(f, SR / 2 - 100) / (SR / 2), "low", output="sos"), x)


def hp(x, f, order=2):
    return sosfilt(butter(order, f / (SR / 2), "high", output="sos"), x)


def bp(x, lo, hi, order=2):
    return sosfilt(butter(order, [lo / (SR / 2), min(hi, SR / 2 - 100) / (SR / 2)], "band", output="sos"), x)


def adsr(n, a=.01, d=.1, s=.7, r=.2):
    e = np.full(n, s, float)
    ai, di, ri = max(1, int(a * SR)), max(1, int(d * SR)), max(1, int(r * SR))
    ai = min(ai, n); e[:ai] = np.linspace(0, 1, ai)
    dj = min(ai + di, n); e[ai:dj] = np.linspace(1, s, dj - ai)
    ri = min(ri, n); e[-ri:] *= np.linspace(1, 0, ri)
    return e


def saw(f, t, rng, voices=1, detune=0.0):
    out = np.zeros_like(t)
    for v in range(voices):
        fv = f * (1 + detune * (v - (voices - 1) / 2) / max(1, voices - 1))
        ph = (fv * t + rng.random()) % 1.0
        out += 2 * ph - 1
    return out / voices


def karplus(f, dur, rng, bright=.5, decay=.996, buzz=0.0):
    """Plucked string (sitar, santoor, harp) by Karplus-Strong; buzz adds the sitar's jawari rasp."""
    n = int(dur * SR); N = max(2, int(SR / f))
    buf = rng.uniform(-1, 1, N)
    buf = lp(buf, 1500 + 9000 * bright, 1)
    out = np.empty(n); idx = 0
    # vectorised in blocks of one period
    reps = n // N + 1
    for k in range(reps):
        seg = buf.copy()
        out[idx: idx + N] = seg[: max(0, min(N, n - idx))]
        buf = decay * 0.5 * (buf + np.roll(buf, -1))
        idx += N
        if idx >= n:
            break
    if buzz:
        out = np.tanh(out * (1 + 6 * buzz)) * (1 - .3 * buzz) + out * .3 * buzz
        out += buzz * .25 * bp(out, 2500, 7000)
    return out[:n] * adsr(n, .001, .05, 1, .05)


def place(buf, s, t0, gain=1.0, pan=0.0):
    i = int(t0 * SR)
    if i >= buf.shape[0] or i < 0:
        return
    s = s[: buf.shape[0] - i] * gain
    buf[i:i + len(s), 0] += s * np.sqrt(.5 * (1 - pan))
    buf[i:i + len(s), 1] += s * np.sqrt(.5 * (1 + pan))


# ---------- instruments ----------
def bansuri(f, d, rng):
    t = T(d + .15)
    vib = 1 + .006 * np.sin(2 * np.pi * 5.2 * t) * np.clip(t / .35, 0, 1)
    ph = 2 * np.pi * np.cumsum(f * vib) / SR
    s = np.sin(ph) + .18 * np.sin(2 * ph) + .06 * np.sin(3 * ph)
    breath = bp(rng.standard_normal(len(t)), f * .9, f * 3.5) * .22
    return (s + breath) * adsr(len(t), .07, .1, .85, .12)


def shehnai(f, d, rng):
    t = T(d + .1)
    vib = 1 + .011 * np.sin(2 * np.pi * 6 * t) * np.clip(t / .25, 0, 1)
    ph = np.cumsum(f * vib) / SR
    s = 2 * (ph % 1) - 1
    s = bp(s, 500, 1600) * 1.4 + bp(s, 2200, 3600) * .7 + lp(s, 400) * .5
    return np.tanh(s * 1.5) * adsr(len(t), .04, .05, .9, .08)


def harmonium(f, d, rng):
    t = T(d + .1)
    s = saw(f, t, rng, 3, .004) + .6 * saw(f * 2, t, rng, 2, .003)
    s = lp(s, 2600) + .3 * bp(s, 900, 1400)
    return s * adsr(len(t), .05, .05, .9, .1) * .6


def epiano(f, d, rng):
    t = T(d + .8)
    mod = np.sin(2 * np.pi * f * 14 * t) * 1.3 * np.exp(-t * 7)
    s = np.sin(2 * np.pi * f * t + mod) + .2 * np.sin(2 * np.pi * f * 2 * t) * np.exp(-t * 3)
    return s * np.exp(-t * 1.4) * adsr(len(t), .003, .2, 1, .25)


def piano(f, d, rng):
    t = T(d + 1.6)
    B = .0004
    s = sum(a * np.sin(2 * np.pi * f * k * np.sqrt(1 + B * k * k) * t) * np.exp(-t * (.9 + k * .55))
            for k, a in enumerate((1, .55, .32, .22, .12, .08, .05), 1))
    ham = lp(rng.standard_normal(len(t)), 3000) * np.exp(-t * 60) * .15
    return (s + ham) * adsr(len(t), .002, .1, 1, .3)


def marimba(f, d, rng):
    t = T(.9)
    s = np.sin(2 * np.pi * f * t) * np.exp(-t * 6) + .35 * np.sin(2 * np.pi * f * 3.93 * t) * np.exp(-t * 18) \
        + .15 * np.sin(2 * np.pi * f * 9.2 * t) * np.exp(-t * 40)
    return s


def pluck(f, d, rng):
    return karplus(f, max(d, .5) + .5, rng, bright=.8, decay=.993)


def sitar(f, d, rng):
    return karplus(f, max(d, .6) + 1.0, rng, bright=.9, decay=.998, buzz=.6)


def santoor(f, d, rng):
    a = karplus(f, 1.6, rng, bright=1, decay=.997)
    b = karplus(f * 1.003, 1.6, rng, bright=1, decay=.997)
    return (a + b) * .6


def pad(freqs, d, rng, cutoff=1800):
    t = T(d + 1.0)
    s = sum(saw(f, t, rng, 5, .012) for f in freqs) / len(freqs)
    sweep = lp(s, cutoff)
    return sweep * adsr(len(t), .9, .3, .85, 1.0)


def tanpura(sa, d, rng):
    t = T(d)
    out = np.zeros(len(t))
    pat = [sa * .75, sa, sa, sa * .5]
    k = 0
    for t0 in np.arange(0, d, 1.25):
        f = pat[k % 4]; k += 1
        s = karplus(f / 2 * 2, 3.0, rng, bright=.6, decay=.9993, buzz=.35)
        i = int(t0 * SR); s = s[: len(out) - i]; out[i:i + len(s)] += s
    return lp(out, 3500) * .5


# ---------- percussion ----------
def kick(rng):
    t = T(.45)
    f = 45 + 110 * np.exp(-t * 28)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 7) + lp(rng.standard_normal(len(t)), 4000) * np.exp(-t * 200) * .3


def snare(rng, soft=False):
    t = T(.3)
    n = bp(rng.standard_normal(len(t)), 1500, 9000) * np.exp(-t * (30 if soft else 18))
    return (n * (.5 if soft else 1) + np.sin(2 * np.pi * 190 * t) * np.exp(-t * 25) * .5)


def clap(rng):
    t = T(.3); n = bp(rng.standard_normal(len(t)), 900, 5000)
    e = sum(np.exp(-np.clip(t - k * .011, 0, None) * 60) * (t >= k * .011) for k in range(3)) + np.exp(-t * 14) * .5
    return n * e * .7


def hat(rng, open_=False):
    t = T(.35 if open_ else .08)
    return hp(rng.standard_normal(len(t)), 7000) * np.exp(-t * (12 if open_ else 70)) * .35


def shaker(rng):
    t = T(.12)
    return bp(rng.standard_normal(len(t)), 4000, 12000) * np.sin(np.pi * t / .12) ** 2 * .3


def tabla(stroke, rng, tun=300):
    t = T(.7)
    if stroke == "ge":      # bayan, bass with the palm bend
        f = 85 * (1 + .5 * np.exp(-t * 9))
        return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 4.5)
    if stroke == "ke":      # flat slap
        return bp(rng.standard_normal(len(t)), 300, 2500) * np.exp(-t * 45) * .8
    if stroke == "na":      # ringing rim stroke
        return sum(a * np.sin(2 * np.pi * tun * m * t) * np.exp(-t * (6 + m * 3)) for m, a in ((1, 1), (2, .6), (3, .45), (4, .3), (5, .2))) \
            + bp(rng.standard_normal(len(t)), 2000, 8000) * np.exp(-t * 80) * .3
    if stroke == "tin":     # softer open tone
        return sum(a * np.sin(2 * np.pi * tun * m * t) * np.exp(-t * (9 + m * 4)) for m, a in ((1, 1), (2, .4), (3, .2))) * .7
    if stroke == "dha":
        return tabla("na", rng, tun) + tabla("ge", rng, tun)
    if stroke == "dhin":
        return tabla("tin", rng, tun) + tabla("ge", rng, tun)
    return np.zeros(len(t))


def dhol(rng, hi=False):
    t = T(.5)
    if hi:
        return bp(rng.standard_normal(len(t)), 1500, 6000) * np.exp(-t * 50) + np.sin(2 * np.pi * 420 * t) * np.exp(-t * 30) * .4
    f = 70 * (1 + .9 * np.exp(-t * 20))
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 6) * 1.2


def stick(rng):
    t = T(.12)
    return (np.sin(2 * np.pi * 1800 * t) * .6 + bp(rng.standard_normal(len(t)), 2000, 7000)) * np.exp(-t * 60)


def manjira(rng):
    t = T(1.4)
    return sum(a * np.sin(2 * np.pi * f * t) * np.exp(-t * dcy) for f, a, dcy in ((2630, 1, 3), (3950, .7, 4), (5210, .5, 5), (6900, .3, 6))) * .25


def bell(f, d=3.0):
    t = T(d)
    return sum(a * np.sin(2 * np.pi * f * m * t) * np.exp(-t * (1.0 + m * .7)) for m, a in ((1, 1), (2.76, .5), (5.4, .25), (8.93, .12)))


# ---------- sound effects ----------
def shimmer(rng, d=1.6):
    t = T(d); out = np.zeros(len(t))
    for k in range(18):
        f = 2000 * 2 ** (rng.random() * 2)
        t0 = rng.random() * d * .6
        i = int(t0 * SR); n = len(t) - i
        tt = np.arange(n) / SR
        out[i:] += np.sin(2 * np.pi * f * tt) * np.exp(-tt * 6) * .12
    return out * adsr(len(t), .02, .1, 1, .5)


def whoosh(rng, d=1.1):
    t = T(d); n = rng.standard_normal(len(t))
    out = np.zeros(len(t)); hop = 2048
    for i in range(0, len(t), hop):
        c = 300 + 3500 * np.sin(np.pi * min(1, i / len(t))) ** 2
        seg = n[i:i + hop]
        out[i:i + hop] = bp(seg, c * .6, c * 1.6, 1)
    return out * np.sin(np.pi * t / d) ** 2 * .7


def boom(rng):
    t = T(2.0)
    f = 38 + 40 * np.exp(-t * 5)
    return np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t * 1.8) + lp(rng.standard_normal(len(t)), 600) * np.exp(-t * 4) * .3


# ---------- music theory ----------
SCALES = {
    "bhupali": [0, 2, 4, 7, 9],              # pentatonic, morning-bright
    "yaman": [0, 2, 4, 6, 7, 9, 11],
    "bilawal": [0, 2, 4, 5, 7, 9, 11],      # major
    "khamaj": [0, 2, 4, 5, 7, 9, 10],
    "kafi": [0, 2, 3, 5, 7, 9, 10],
    "bhairav": [0, 1, 4, 5, 7, 8, 11],
    "durga": [0, 2, 5, 7, 9],
}


def note(sa, scale, deg, octave=0):
    s = SCALES[scale]; o, i = divmod(deg, len(s))
    return sa * 2 ** ((s[i] + 12 * (o + octave)) / 12)


def melody(rng, scale, bars, beats=4, motif_len=None):
    """A composed-sounding line: motif A, its variation, a rising B phrase, A again ending on Sa."""
    n = len(SCALES[scale])
    rhythms = [[1, .5, .5, 1, 1], [.5, .5, 1, .5, .5, 1], [1.5, .5, 1, 1], [.5, .5, .5, .5, 2], [1, 1, .5, .5, 1]]
    def phrase(start, up):
        r = rhythms[rng.integers(len(rhythms))]
        out, deg = [], start
        for d in r:
            out.append((deg, d))
            deg += int(rng.choice([1, 1, 2, -1, 0, 1] if up else [-1, -1, -2, 1, 0, -1]))
            deg = int(np.clip(deg, -2, n + 3))
        return out
    A = phrase(int(rng.integers(0, 3)), True)
    A2 = [(d + (1 if i == len(A) - 1 else 0), r) for i, (d, r) in enumerate(A)]
    B = phrase(int(rng.integers(3, 6)), False)
    end = A[:-1] + [(0, A[-1][1])]
    seq = [A, A2, B, end]
    return [seq[k % 4] for k in range(bars)]


# ---------- styles ----------
def render_style(style, dur, rng, mix):
    sa = [261.63, 277.18, 293.66, 246.94, 233.08, 220.0][int(rng.integers(6))]
    m, d, r, pn, perc = mix["mel"], mix["drm"], mix["rev"], mix["pad"], mix["sfx"]

    def lay_melody(inst, scale, beat, octave, gain, start=.5, bars=None, pan=0):
        t0 = start
        for ph in melody(rng, scale, bars or 8):
            for deg, length in ph:
                if t0 > dur - .6: return
                f = note(sa, scale, deg, octave)
                place(m, inst(f, length * beat, rng), t0, gain, pan)
                t0 += length * beat
            t0 += beat * .5

    if style == "raga":
        beat = rng.choice([.55, .6, .5])
        place(pn, tanpura(sa, dur, rng), 0, .55)
        lay_melody(santoor if rng.random() < .5 else sitar, rng.choice(["bhupali", "bhairav", "yaman"]), beat, 1, .32)
        theka = ["dha", "dhin", "dhin", "dha", "dha", "dhin", "dhin", "dha", "dha", "tin", "tin", "na", "na", "dhin", "dhin", "dha"]
        for i, t0 in enumerate(np.arange(1.2, dur, beat / 2)):
            place(d, tabla(theka[i % 16], rng, sa * 1.15), t0, .28 if i % 4 == 0 else .2, .1)
        place(m, bell(sa * 4), 0, .14, -.3)
    elif style == "shehnai":
        beat = rng.choice([.42, .45, .4])
        lay_melody(shehnai, rng.choice(["khamaj", "kafi", "bilawal"]), beat, 1, .2)
        place(pn, pad([sa / 2, sa * .75], dur, rng, 700), 0, .35)
        for i, t0 in enumerate(np.arange(.9, dur, beat / 2)):
            k = i % 8
            if k in (0, 3, 6): place(d, dhol(rng), t0, .45)
            if k in (2, 4, 5, 7): place(d, dhol(rng, True), t0, .25, .2)
            if k in (2, 6): place(d, clap(rng), t0, .25, -.2)
    elif style == "cinematic":
        beat = rng.choice([.6, .65, .7])
        prog = [[0, 4, 7], [-3, 0, 4], [5, 9, 12], [7, 11, 14]]
        t0 = 0
        for c in range(int(dur / (beat * 4)) + 1):
            ch = prog[c % 4]
            place(pn, pad([sa * 2 ** (x / 12) / 2 for x in ch] + [sa * 2 ** (ch[0] / 12) / 4], beat * 4, rng, 1400), t0, .5)
            for k in range(8):
                x = ch[k % 3] + 12 * (k // 3 % 2)
                place(m, piano(sa * 2 ** (x / 12), beat / 2, rng), t0 + k * beat / 2, .22, -.2 + .4 * (k % 2))
            t0 += beat * 4
        place(d, boom(rng), .35, .7)
        place(d, boom(rng), dur - 2.4, .5)
    elif style == "lofi":
        beat = rng.choice([.72, .75, .68])
        prog = [[0, 4, 7, 11], [-3, 0, 4, 7], [2, 5, 9, 12], [-5, -1, 2, 5]]
        for c, t0 in enumerate(np.arange(0, dur, beat * 4)):
            for x in prog[c % 4]:
                place(pn, epiano(sa * 2 ** (x / 12), beat * 3.6, rng), t0 + .02 * rng.random(), .16)
        lay_melody(bansuri, "bhupali", beat, 1, .2, start=beat * 4, bars=4)
        for b, t0 in enumerate(np.arange(beat * 4, dur, beat)):
            if b % 4 in (0,) or (b % 8 == 6): place(d, lp(kick(rng), 1800), t0, .55)
            if b % 4 == 2: place(d, snare(rng, True), t0, .4)
            place(d, hat(rng), t0 + beat / 2 + .02, .25, .3)
        crackle = np.zeros(int(dur * SR))
        crackle[rng.integers(0, len(crackle), 300)] = rng.uniform(-.4, .4, 300)
        place(pn, lp(crackle, 5000), 0, .25)
    elif style == "aarti":
        beat = rng.choice([.5, .55])
        lay_melody(harmonium, rng.choice(["bilawal", "khamaj", "durga"]), beat, 0, .28, bars=8)
        place(pn, tanpura(sa, dur, rng), 0, .4)
        for i, t0 in enumerate(np.arange(.6, dur, beat)):
            place(d, manjira(rng), t0, .25 if i % 2 == 0 else .14, .3)
            if i % 2 == 0: place(d, dhol(rng), t0, .35)
            else: place(d, dhol(rng, True), t0, .18)
        for t0 in (0, dur / 2):
            place(m, bell(sa * 2, 4), t0, .25, -.3)
    elif style == "garba":
        beat = rng.choice([.3, .32, .28])   # 6/8 dandiya feel: groups of three
        lay_melody(harmonium if rng.random() < .5 else shehnai, rng.choice(["bilawal", "khamaj"]), beat * 1.5, 1, .18)
        for i, t0 in enumerate(np.arange(.6, dur, beat)):
            k = i % 6
            if k in (0, 3): place(d, dhol(rng), t0, .5)
            if k in (2, 5): place(d, dhol(rng, True), t0, .3)
            if k in (0, 2, 3, 5): place(d, stick(rng), t0 + .01, .18, .4 if k < 3 else -.4)
            if k == 4: place(d, clap(rng), t0, .2)
        place(pn, pad([sa / 2, sa * .75, sa], dur, rng, 900), 0, .25)
    elif style == "upbeat":
        beat = rng.choice([.46, .48, .44])
        prog = [[0, 4, 7], [7, 11, 14], [9, 12, 16], [5, 9, 12]]
        for c, t0 in enumerate(np.arange(0, dur, beat * 4)):
            ch = prog[c % 4]
            for k in range(8):
                x = ch[(k * 2) % 3] + (12 if k % 4 == 3 else 0)
                place(m, marimba(sa * 2 * 2 ** (x / 12), beat / 2, rng), t0 + k * beat / 2, .22, .25 * ((k % 2) * 2 - 1))
            place(pn, pad([sa * 2 ** (x / 12) / 2 for x in ch], beat * 4, rng, 2000), t0, .25)
            place(pn, lp(saw(sa * 2 ** (ch[0] / 12) / 4, T(beat * 4), rng), 300) * adsr(int(beat * 4 * SR), .01, .2, .8, .1), t0, .3)
        for b, t0 in enumerate(np.arange(beat * 2, dur, beat)):
            place(d, kick(rng), t0, .45)
            if b % 2: place(d, clap(rng), t0, .25)
            place(d, shaker(rng), t0 + beat / 2, .3, .3)
    else:  # fusion: sitar riff over an electronic groove
        beat = rng.choice([.5, .52, .48])
        lay_melody(sitar, rng.choice(["kafi", "bhairav", "yaman"]), beat, 1, .3)
        place(pn, pad([sa / 2, sa * .75, sa * 1.2], dur, rng, 1200), 0, .3)
        for b, t0 in enumerate(np.arange(beat * 2, dur, beat / 2)):
            if b % 4 == 0: place(d, kick(rng), t0, .5)
            if b % 8 == 4: place(d, snare(rng), t0, .3)
            if b % 2: place(d, hat(rng), t0, .2, .3)
            if b % 8 in (3, 7): place(d, tabla("na", rng, sa * 1.15), t0, .15, -.2)
    return sa


def reverb(x, secs=1.8, seed=1):
    rng = np.random.default_rng(seed)
    t = T(secs)
    ir = rng.standard_normal((len(t), 2)) * np.exp(-t * 6.9 / secs)[:, None]
    ir[:, 0] = lp(ir[:, 0], 6000); ir[:, 1] = lp(ir[:, 1], 6000)
    out = np.stack([fftconvolve(x[:, c], ir[:, c])[: len(x)] for c in range(2)], 1)
    return out / (np.abs(ir).sum(0).max() / 25 + 1e-9)


def track(dur, seed=0, style=None):
    rng = np.random.default_rng(seed)
    style = style or STYLES[seed % len(STYLES)]
    n = int(dur * SR) + SR * 2
    mix = {k: np.zeros((n, 2)) for k in ("mel", "drm", "rev", "pad", "sfx")}
    sa = render_style(style, dur, rng, mix)
    # sound effects synced to the reel's animation
    place(mix["sfx"], shimmer(rng), .35, .5, .2)
    place(mix["sfx"], whoosh(rng), 1.7, .35, -.2)
    place(mix["sfx"], bell(sa * 8, 1.5), 3.4, .08, .4)
    place(mix["sfx"], shimmer(rng, 1.2), 3.3, .3, -.3)
    dry = mix["mel"] + mix["drm"] * .9 + mix["pad"] + mix["sfx"]
    wet = reverb(mix["mel"] + mix["pad"] * .7 + mix["sfx"] + mix["drm"] * .25, 2.2 if style in ("cinematic", "aarti", "raga") else 1.4, seed)
    out = dry + wet * .32
    out = hp(out.T, 35).T
    # gentle bus compression + soft clip
    env = np.sqrt(np.maximum(lp(np.mean(out ** 2, 1), 8), 0))
    env = np.maximum(env, 1e-6); thr = np.percentile(env, 70)
    gain = np.where(env > thr, (thr / env) ** .35, 1.0)
    out *= gain[:, None]
    out = out[: int(dur * SR)]
    out /= np.abs(out).max() + 1e-9
    out = np.tanh(out * 1.3) / np.tanh(1.3) * .89
    e = adsr(len(out), .05, .01, 1, 1.2)
    return (out * e[:, None] * 32767).astype(np.int16), style


def write(dur, path, seed=0, style=None):
    data, style = track(dur, seed, style)
    with wave.open(str(path), "wb") as w:
        w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes(data.tobytes())
    return style


if __name__ == "__main__":
    print(write(float(sys.argv[1]), sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 0))
