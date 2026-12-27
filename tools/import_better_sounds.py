"""Real recordings in place of the computer-made and borrowed sounds: his static, drone and sting, the knock, the knife,
the flashlight, pages, the camera, radios, an axe; and new ones for the named proxies and their houses. Mixed here.

  python3 tools/import_better_sounds.py <folder> [out folder]

The folder holds the downloads (raw/) and the unpacked zips (x/<zip name>/). Sources (OpenGameArt, all CC0):
  "Radio Noise 1", "Static" (pixelkitty), "Ambient horror" (Pixels67), "Droning Sound Effects",
  "Horror Hit Soundpack 1" (MedicineStorm), "75 CC0 breaking / falling / hit sfx" (frances), "Ripping Into Meat",
  "3 Melee sounds" (Dream2Reality), "Swishes Sound Pack" (qubodup), "Fantasy Weapons and Apparel SFX Library" (WolfTech),
  "10 Clicks and Switches" (PFNienow), "Various Paper Sound Effects", "202 More Sound Effects" (maocleal),
  "Tape Recorder Opening and Closing Sound Effects", "Deep Bone Crack/Break SFX", "tree chop fall thud", "cutlery sounds",
  "Ticking clock." (XilliX), "Zippo click sound" (LitmusDragon), "Catching fire" (frances), "Maniacal Laughter Pack 1"
"""
import glob, os, subprocess, sys
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve, resample_poly

SRC = sys.argv[1].rstrip('/') + '/'
OUT = (sys.argv[2] if len(sys.argv) > 2 else 'src/main/resources/assets/faceless/sounds').rstrip('/') + '/'
SR = 44100
rng = np.random.default_rng(7)


def load(name, start=0.0, end=None):
    """A recording, mono: by path under the folder, or by file name anywhere under x/."""
    path = SRC + name
    if not os.path.exists(path):
        path = [p for p in sorted(glob.glob(glob.escape(SRC) + 'x/**/' + glob.escape(name), recursive=True)) if 'MACOSX' not in p][0]
    raw = subprocess.run(['ffmpeg', '-v', 'quiet', '-i', path, '-f', 'f32le', '-ac', '1', '-ar', str(SR), '-'], capture_output=True).stdout
    a = np.frombuffer(raw[:len(raw) // 4 * 4], np.float32).astype(float)
    return a[int(start * SR):None if end is None else int(end * SR)]


def norm(a, peak=1.0):
    return a * (peak / max(1e-9, np.abs(a).max()))


def rate(a, r):
    """Played at another speed (lower: slower and deeper)."""
    n = int(len(a) / r)
    return np.interp(np.arange(n) * r, np.arange(len(a)), a)


def low(a, f, o=2): return sosfilt(butter(o, f, 'low', fs=SR, output='sos'), a)
def high(a, f, o=2): return sosfilt(butter(o, f, 'high', fs=SR, output='sos'), a)
def band(a, f, g, o=2): return sosfilt(butter(o, [f, g], 'band', fs=SR, output='sos'), a)


def fade(a, i=0.004, o=0.03):
    a = a.copy()
    i, o = min(len(a), int(i * SR)), min(len(a), int(o * SR))
    if i: a[:i] *= np.linspace(0, 1, i)
    if o: a[-o:] *= np.linspace(1, 0, o) ** 1.5
    return a


def mix(length, *parts):
    """(when, how loud, what)..."""
    out = np.zeros(int(length * SR))
    for at, g, a in parts:
        i = int(at * SR)
        n = min(len(a), len(out) - i)
        if n > 0: out[i:i + n] += a[:n] * g
    return out


def room(a, seconds, wet, dark=3500, pre=0.012):
    """The room it's in."""
    n = int(seconds * SR)
    tail = low(rng.standard_normal(n), dark) * np.exp(-6.0 * np.arange(n) / n)
    tail /= np.sqrt((tail ** 2).sum())
    r = fftconvolve(a, np.concatenate([np.zeros(int(pre * SR)), tail]))
    dry = np.zeros(len(r)); dry[:len(a)] = a
    return dry + r * wet


def loop(a, cross=0.5):
    """So that the end runs into the beginning."""
    n = int(cross * SR)
    k = np.linspace(0, 1, n)
    head = a[:n] * np.sqrt(k) + a[-n:] * np.sqrt(1 - k)
    return np.concatenate([head, a[n:-n]])


def soft(a, drive):
    return np.tanh(a * drive) / np.tanh(drive)


def onset(a, near, back=0.012):
    """Where a hit begins, round about there."""
    i, j = int(max(0, near - 0.25) * SR), int((near + 0.25) * SR)
    return max(0.0, (i + int(np.argmax(np.abs(a[i:j])))) / SR - back)


def save(name, a, peak_db=-1.0, q=5):
    a = norm(a, 10 ** (peak_db / 20))
    os.makedirs(OUT, exist_ok=True)
    subprocess.run(['ffmpeg', '-y', '-v', 'error', '-f', 'f32le', '-ar', str(SR), '-ac', '1', '-i', '-', '-c:a', 'libvorbis', '-q:a', str(q), OUT + name + '.ogg'],
                   input=a.astype(np.float32).tobytes(), check=True)


# ---- his static: a real radio between stations, crackling, swelling and dropping out, a mains hum under it
def static():
    n = 9.0
    hiss = norm(high(load('raw/radio_noise_loop.wav', 6, 6 + n), 250))
    crackle = np.where(np.abs(hiss) > 4.2 * hiss.std(), hiss, 0)
    t = np.arange(len(hiss)) / SR
    sway = 0.62 + 0.38 * norm(low(rng.standard_normal(len(hiss)), 1.6)) + 0.14 * norm(low(rng.standard_normal(len(hiss)), 11))
    body = hiss / hiss.std() * 0.16 * np.clip(sway, 0.15, 1.2)
    scatter = load('raw/ScatterNoise1.mp3', 4, 4 + n)
    scatter = scatter / scatter.std() * 0.05
    hum = 0.05 * np.sin(2 * np.pi * 50 * t) + 0.035 * np.sin(2 * np.pi * 100 * t) + 0.02 * np.sin(2 * np.pi * 150 * t)
    m = min(len(body), len(scatter))
    save('static_loop', loop(soft(body[:m] + scatter[:m] + crackle[:m] * 0.8 + hum[:m], 1.5), 1.0), -2.5)


# ---- the drone when something's near: a real one, dragged down, rising
def drone():
    a = norm(rate(load('raw/ambient_horror.wav', 0.5, 9.0), 0.72))
    d = norm(low(load('raw/drone58.wav', 5, 17), 420))
    e = norm(low(rate(load('raw/drone54.wav', 20, 30), 0.6), 160))
    n = 11.0
    k = np.linspace(0, 1, int(n * SR))
    a = mix(n, (0, 0.8, a), (0, 0.45, d), (0, 0.6, e)) * (0.35 + 0.65 * k ** 0.8)
    save('drone', fade(room(a, 1.6, 0.25, 900)[:int(n * SR)], 1.2, 2.2), -2.5)


# ---- you've seen him: breath sucked in backwards, then the hit
def sting():
    hit = fade(norm(load('Mid 7.wav', 0.55)), 0.003, 0); deep = fade(norm(load('Very Bassy 3.wav', 0.4)), 0.003, 0); top = fade(norm(load('High 9.wav', 0.3)), 0.003, 0)
    back = fade(norm(load('High 5.wav'))[:int(0.55 * SR)][::-1], 0.3, 0.01)
    thud = norm(low(rate(load('bfh1_hit_05.ogg'), 0.4), 220))
    a = mix(4.2, (0, 0.35, back), (0.5, 0.9, hit), (0.5, 0.8, deep), (0.5, 0.75, top), (0.5, 1.3, thud), (0.5, 0.8, norm(load('bfh1_hit_05.ogg'))))
    a = fade(soft(room(a, 1.8, 0.3, 2500)[:int(4.2 * SR)], 1.6), 0.02, 1.2)
    save('sighting_sting', a, -0.7)
    save('sighting_hit', fade(a[int(0.497 * SR):], 0.002, 0), -0.7)  # (without the breath: for when it has to land on the moment)


# ---- three knocks on a wooden door, by somebody in no hurry
def knock():
    a, b = norm(load('bfh1_wood_hit_01.ogg', 0.02)), norm(load('bfh1_wood_hit_03.ogg'))
    parts = []
    for k, (at, g, r) in enumerate([(0.0, 0.85, 0.74), (0.62, 0.9, 0.72), (1.30, 1.0, 0.70)]):
        parts += [(at, g * 0.8, rate(a, r)), (at, g * 0.5, low(rate(b, r * 0.8), 1500)), (at + 0.004, g * 0.6, low(rate(b, 0.35), 170))]
    save('knock', fade(room(mix(2.6, *parts), 0.9, 0.35, 1800)[:int(2.6 * SR)], 0, 0.5), -1.0)


# ---- the knife: through the air; into somebody
def knife():
    sw = [p for p in sorted(glob.glob(glob.escape(SRC) + 'x/swishes/**/*.wav', recursive=True)) if 'MACOSX' not in p]
    un = norm(high(load('knife-unsheathe-03.wav', 0.33, 0.62), 1800))
    for k, i in enumerate([0, len(sw) // 2, len(sw) - 1]):
        s = norm(rate(load(sw[i][len(SRC):]), 0.9 + 0.07 * k))
        save('knife_swing%d' % (k + 1), fade(mix(0.5, (0, 1.0, s), (0.02, 0.12, rate(un, 1.15))), 0.004, 0.12), -4.0)
    meat, thud = load('raw/rippingintomeat_0.mp3'), norm(load('melee sound.wav', 0.06, 0.4))
    for k, near in enumerate([7.8, 19.4, 24.3]):
        s = onset(meat, near)
        rip = norm(meat[int(s * SR):int((s + 0.55) * SR)])
        a = mix(0.75, (0, 0.8, low(rate(thud, 0.8), 1800)), (0.012, 0.95, rip), (0.10, 0.5, rate(rip, 0.62)), (0, 0.22, rate(un, 1.4)))
        save('knife_hit%d' % (k + 1), fade(soft(a, 1.8), 0.001, 0.2), -1.0)


# ---- things in your hands
def hands():
    c2, c7 = load('click.2.ogg'), load('click.7.ogg')
    s2, s7 = onset(c2, 0.1, 0.006), onset(c7, 0.1, 0.006)
    save('flashlight_on', fade(mix(0.2, (0, 1, norm(c2[int(s2 * SR):])), (0.045, 0.35, norm(c7[int(s7 * SR):])))), -5.0)
    save('flashlight_off', fade(mix(0.2, (0, 1, norm(rate(c7[int(s7 * SR):], 0.92))))), -5.0)
    rip, rustle = norm(load('Paper Ripped - 1.wav', 0.24, 0.45)), norm(load('Paper Sound - 4.wav', 0.2, 1.2))
    for k, r in enumerate((0.82, 0.7)):
        save('page_tear%d' % (k + 1), fade(mix(1.0, (0, 1, rate(rip, r)), (0.12 / r, 0.75, rate(rip, r * 1.25)), (0.3, 0.3, rustle))), -3.0)
    cam, tape = norm(high(load('Camera_03.wav', 0.2), 120)), norm(load('raw/tape_recorder_closing.wav'))
    save('camcorder', fade(mix(1.9, (0, 0.9, tape), (0.35, 0.5, cam))), -5.0)
    noise = norm(band(load('raw/radio_noise_loop.wav', 2, 4), 500, 3200))
    noise = noise / noise.std() * 0.22
    n = int(0.42 * SR)
    burst = noise[:n] * np.concatenate([np.ones(int(n * 0.8)), np.linspace(1, 0, n - int(n * 0.8))])
    click = norm(c7[int(s7 * SR):])
    save('radio_key', fade(soft(mix(0.62, (0, 0.8, click), (0.03, 0.9, burst), (0.44, 0.5, rate(click, 1.2))), 1.7)), -5.0)


# ---- the axe
def axe():
    c, w = norm(load('raw/chop-tree-fall.ogg', 0.03, 0.75)), norm(load('bfh1_wood_hit_02.ogg'))
    for k, r in enumerate((1.0, 0.92, 1.07)):
        save('axe_chop%d' % (k + 1), fade(mix(0.8, (0, 1, rate(c, r)), (0.004, 0.45, low(rate(w, 0.8 * r), 900))), 0.001, 0.3), -1.0)


# ---- the named ones: you hear who it is before you see them
def named():
    for k, (i, s, e) in enumerate(((1, 0.04, 0.36), (4, 0.42, 0.66), (7, 0.08, 0.42))):
        save('neck_crack%d' % (k + 1), fade(room(rate(norm(load('Deep Break %d.wav' % i, s, e)), 1.12), 0.35, 0.12, 4000), 0.002, 0.12), -5.0)
    tk = [norm(high(load('ticking clock - tick%d.wav' % i), 300)) for i in (1, 2, 3, 4)]
    parts = [(0.5 * i, 1.0 if i % 2 == 0 else 0.72, rate(tk[i % 4], 0.86 if i % 2 == 0 else 0.76)) for i in range(16)]
    a = room(mix(8.0, *parts), 0.4, 0.2, 3000)
    wrap = a[:int(8 * SR)].copy(); wrap[:len(a) - len(wrap)] += a[len(wrap):]
    save('ticking', wrap, -8.0)
    z, f = norm(load('raw/zipclick.flac', 0.08, 0.13)), norm(load('raw/flame_0.ogg'))
    save('lighter', fade(mix(1.5, (0, 1, z), (0.22, 0.8, rate(z, 1.25)), (0.27, 0.35, fade(low(f, 2500), 0.03, 0.2)), (1.2, 0.9, rate(z, 0.85)))), -4.0)
    laugh = load('raw/maniacal_laughter_pack_1.ogg')
    for k, (s, e, r) in enumerate(((15.48, 17.9, 0.80), (21.6, 25.2, 0.84))):
        save('jack_laugh%d' % (k + 1), fade(room(norm(rate(laugh[int(s * SR):int(e * SR)], r)), 1.6, 0.4, 2600), 0.02, 0.5), -3.0)


# ---- somebody's at supper in there: plates, forks, a chair, heard through the wall
def supper():
    k = ['Kitchen_%02d.wav' % i for i in (1, 5, 9, 18, 22)] + ['raw/fork_on_dish_01.ogg', 'raw/fork_on_dish_02.ogg', 'raw/fork_on_dish_03.ogg', 'raw/cup_on_table_01.ogg', 'raw/fork_on_dish_02.ogg']
    for v in (1, 2):
        parts, t = [], 0.3
        while t < 8.4:
            parts.append((t, rng.uniform(0.35, 0.95), rate(norm(high(load(k[rng.integers(len(k))]), 90)), rng.uniform(0.92, 1.05))))
            t += rng.uniform(0.35, 1.25)
        chair = norm(low(load('raw/creaky_door_hinge.wav', 0.25, 1.2), 1200))
        parts.append((rng.uniform(2, 6), 0.3, rate(chair, 0.6)))
        save('supper%d' % v, fade(low(room(mix(9.5, *parts), 0.8, 0.5, 1500), 1900)[:int(9.5 * SR)], 0.05, 0.8), -5.0)


for f in (static, drone, sting, knock, knife, hands, axe, named, supper):
    f()
