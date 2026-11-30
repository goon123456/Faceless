"""Rain, wind and footstep sounds, made from nothing (no recordings): python3 tools/gen_weather_sounds.py
Needs numpy and ffmpeg. Writes .ogg files into assets/faceless/sounds/."""
import numpy as np, wave, subprocess, os, tempfile

R = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'resources', 'assets', 'faceless', 'sounds')


def band(x, lo, hi, soft=True):
    spec = np.fft.rfft(x); fr = np.fft.rfftfreq(len(x), 1 / R)
    if soft:
        centre, width = (lo + hi) / 2, (hi - lo) / 1.7
        spec *= np.exp(-((fr - centre) / width) ** 2)
    else:
        spec *= ((fr > lo) & (fr < hi))
    return np.fft.irfft(spec, len(x))


def norm(x, peak=0.8):
    return x / (np.abs(x).max() + 1e-9) * peak


def save(name, x, q=4):
    x = np.clip(x, -1, 1)
    tmp = os.path.join(tempfile.gettempdir(), name.replace('/', '_') + '.wav')
    with wave.open(tmp, 'w') as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes((x * 32767).astype('<i2').tobytes())
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-c:a', 'libvorbis', '-q:a', str(q), '-ac', '1', os.path.join(OUT, name + '.ogg')], check=True)
    os.remove(tmp)


def drops(n, per_second, rng, lo=1800, hi=8000, hard=1.0):
    """Lots of single drops landing: each a few milliseconds of ringing at its own pitch."""
    x = np.zeros(n)
    for _ in range(int(per_second * n / R)):
        at = rng.integers(0, n - 800)
        m = rng.integers(60, 420)
        t = np.arange(m) / R
        f = rng.uniform(lo, hi)
        d = np.sin(2 * np.pi * f * t + rng.uniform(0, 6)) * np.exp(-t * rng.uniform(250, 900)) * rng.uniform(0.05, 1.0) ** 2 * hard
        x[at:at + m] += d
    return x


def rain(seed, seconds=3.2, heavy=1.0):
    """Rain on ground and leaves, heard out in it: a wash of hiss with thousands of drops over it."""
    rng = np.random.default_rng(seed); n = int(R * seconds)
    hiss = band(rng.normal(0, 1, n), 900, 9000) * 0.5 + band(rng.normal(0, 1, n), 200, 1200) * 0.25
    t = np.arange(n) / R
    hiss *= 0.8 + 0.2 * np.sin(2 * np.pi * t / seconds * 2 + seed)   # it comes in sheets
    x = norm(hiss, 0.45) + norm(drops(n, 900 * heavy, rng), 0.5) + norm(drops(n, 60, rng, 500, 1500, 1.5), 0.2)  # (the big ones, on something broad)
    fade = int(R * 0.25)
    x[:fade] *= np.linspace(0, 1, fade) ** 2; x[-fade:] *= np.linspace(1, 0, fade) ** 2
    return norm(x, 0.7)


def rain_above(seed, seconds=3.2):
    """Rain on the roof over your head: dull, drumming, the hiss gone."""
    rng = np.random.default_rng(seed); n = int(R * seconds)
    x = band(rng.normal(0, 1, n), 80, 900) * 0.7
    patter = np.zeros(n)
    for _ in range(int(140 * seconds)):
        at = rng.integers(0, n - 3000); m = rng.integers(600, 2600); t = np.arange(m) / R
        patter[at:at + m] += np.sin(2 * np.pi * rng.uniform(140, 520) * t) * np.exp(-t * rng.uniform(60, 180)) * rng.uniform(0.1, 1) ** 2
    x = norm(x, 0.5) + norm(patter, 0.5)
    fade = int(R * 0.25)
    x[:fade] *= np.linspace(0, 1, fade) ** 2; x[-fade:] *= np.linspace(1, 0, fade) ** 2
    return norm(x, 0.7)


def wind(seconds=22):
    """Wind, with nothing in it: rising and falling, a low moan now and then. Loops without a seam."""
    rng = np.random.default_rng(5); n = R * seconds; t = np.arange(n) / R; k = 2 * np.pi / seconds
    low = band(rng.normal(0, 1, n), 60, 500); mid = band(rng.normal(0, 1, n), 300, 1600)
    gust = 0.5 + 0.28 * np.sin(k * t + 1) + 0.16 * np.sin(k * 3 * t + 2.2) + 0.1 * np.sin(k * 7 * t + 0.3)
    whistle = band(rng.normal(0, 1, n), 700, 1100) * np.clip(gust - 0.6, 0, 1) ** 2 * 3
    return norm(norm(low) * gust * 0.8 + norm(mid) * gust ** 2 * 0.35 + norm(whistle) * 0.12, 0.6)


def burst(rng, ms, lo, hi, attack=0.006, decay=30.0):
    m = int(R * ms / 1000); t = np.arange(m) / R
    return band(rng.normal(0, 1, m), lo, hi) * np.minimum(1, t / attack) * np.exp(-t * decay)


def thud(ms, f, decay=45.0, amp=1.0):
    m = int(R * ms / 1000); t = np.arange(m) / R
    return np.sin(2 * np.pi * f * t * (1 - 0.3 * t / (ms / 1000))) * np.exp(-t * decay) * amp


def mix(length_ms, *parts):
    x = np.zeros(int(R * length_ms / 1000))
    for at_ms, p in parts:
        a = int(R * at_ms / 1000); p = p[:len(x) - a]; x[a:a + len(p)] += p
    return x


def step(kind, seed):
    """What a foot adds to a step, by what's underfoot (laid over the game's own step sound)."""
    rng = np.random.default_rng(seed)
    if kind == 'grass':   # the swish of blades, then them springing back
        return norm(mix(230, (0, norm(burst(rng, 150, 1800, 7000, 0.018, 22)) * 0.8), (70, norm(burst(rng, 120, 3000, 9000, 0.02, 30)) * 0.35),
                        (0, thud(60, 80, 70) * 0.25)), 0.55)
    if kind == 'gravel':  # the grind of stones under a boot
        parts = [(0, thud(70, 95, 60) * 0.5)]
        for _ in range(rng.integers(16, 26)):
            parts.append((float(rng.uniform(0, 1) ** 1.6 * 170), norm(burst(rng, rng.uniform(4, 14), 900, 6500, 0.001, rng.uniform(250, 600))) * rng.uniform(0.2, 0.9)))
        return norm(mix(240, *parts), 0.6)
    if kind == 'wood':    # a heel on a board: the knock, the hollow under it, the board giving
        m = int(R * 0.14); t = np.arange(m) / R
        creak = np.sin(2 * np.pi * np.cumsum(np.linspace(rng.uniform(520, 700), rng.uniform(380, 480), m)) / R) * (np.sign(np.sin(2 * np.pi * 38 * t)) * 0.5 + 0.5) \
            * np.sin(np.pi * t / 0.14) ** 2
        return norm(mix(260, (0, thud(120, rng.uniform(95, 130), 32)), (0, thud(90, rng.uniform(200, 260), 50) * 0.5), (0, norm(burst(rng, 12, 1500, 5000, 0.0005, 500)) * 0.5),
                        (60, creak * 0.1 * rng.uniform(0, 1))), 0.6)
    if kind == 'wet':     # into a puddle
        m = int(R * 0.2); t = np.arange(m) / R
        slosh = band(rng.normal(0, 1, m), 300, 3500) * np.minimum(1, t / 0.008) * np.exp(-t * 16)
        return norm(mix(260, (0, norm(slosh) * 0.8), (0, thud(60, 120, 60) * 0.3), (30, norm(drops(int(R * 0.2), 160, rng, 1200, 5000)) * 0.4)), 0.5)
    # stone: the click of a sole, a scuff after it
    return norm(mix(200, (0, norm(burst(rng, 9, 1200, 7000, 0.0004, 600)) * 0.9), (0, thud(45, rng.uniform(130, 180), 80) * 0.6), (12, norm(burst(rng, 80, 2000, 6000, 0.01, 45)) * 0.2)), 0.55)


if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    for i in range(4):
        save('rain%d' % (i + 1), rain(20 + i, heavy=0.8 + 0.2 * i))
    for i in range(3):
        save('rain_above%d' % (i + 1), rain_above(40 + i))
    save('wind', wind(), q=3)
    for kind in ('grass', 'gravel', 'wood', 'stone', 'wet'):
        for i in range(3):
            save('step_%s%d' % (kind, i + 1), step(kind, 100 + i * 7 + len(kind)))
    print('rain, wind and footsteps written')
