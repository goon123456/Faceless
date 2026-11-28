"""Synthesizes the tearing sound (flesh ripping, wet snaps, splatter). Writes .ogg via ffmpeg.

Run from the project folder:  python3 tools/gen_gore_sounds.py
"""
import math, os, random, struct, subprocess, wave

SR = 44100
OUT = "src/main/resources/assets/faceless/sounds"


class Biquad:
    def __init__(self, kind, f, q):
        self.set(kind, f, q)
        self.x1 = self.x2 = self.y1 = self.y2 = 0.0

    def set(self, kind, f, q):
        w = 2 * math.pi * f / SR
        a = math.sin(w) / (2 * q)
        c = math.cos(w)
        if kind == "lp":
            b0, b1, b2 = (1 - c) / 2, 1 - c, (1 - c) / 2
        elif kind == "hp":
            b0, b1, b2 = (1 + c) / 2, -(1 + c), (1 + c) / 2
        else:  # band-pass
            b0, b1, b2 = a, 0, -a
        a0, a1, a2 = 1 + a, -2 * c, 1 - a
        self.b = (b0 / a0, b1 / a0, b2 / a0)
        self.a = (a1 / a0, a2 / a0)

    def run(self, x):
        y = self.b[0] * x + self.b[1] * self.x1 + self.b[2] * self.x2 - self.a[0] * self.y1 - self.a[1] * self.y2
        self.x2, self.x1, self.y2, self.y1 = self.x1, x, self.y1, y
        return y


def tear(seed):
    r = random.Random(seed)
    n = int(SR * 2.2)
    out = [0.0] * n
    # 1. The grab: a deep, muffled thump.
    for i in range(int(SR * 0.35)):
        t = i / SR
        out[i] += math.sin(2 * math.pi * (70 - 40 * t) * t) * math.exp(-t * 11) * 0.35
    # 2. The rip: sweeping wet noise, full of snapping fibres.
    rip_start, rip_len = int(SR * 0.08), int(SR * (0.95 + r.random() * 0.2))
    bp = Biquad("bp", 500, 1.3)
    lp = Biquad("lp", 2500, 0.7)
    wet = Biquad("bp", 320, 4.0)
    gl = Biquad("lp", 18, 0.7)
    for i in range(rip_len):
        p = i / rip_len
        if i % 64 == 0:
            bp.set("bp", 450 + 2400 * p ** 0.7 + r.random() * 300, 1.1)
        env = (min(1, p * 9)) * (1 - p) ** 0.6
        grain = min(1.0, 0.25 + abs(gl.run(r.uniform(-1, 1))) * 9)  # ragged, uneven tearing
        x = r.uniform(-1, 1)
        s = bp.run(x) * 2.6 * grain + lp.run(x) * 0.25
        if r.random() < 0.0022 + 0.004 * math.sin(math.pi * p):  # sinew snapping
            s += r.choice((-1, 1)) * (0.8 + r.random() * 0.9)
        s += wet.run(r.uniform(-1, 1)) * 2.2 * (0.4 + 0.6 * grain)  # the wet part
        out[rip_start + i] += s * env * 1.8
    # 3. The split: a loud, wet crack at the end of the rip.
    crack = rip_start + int(rip_len * 0.82)
    hp = Biquad("hp", 900, 0.7)
    for i in range(int(SR * 0.12)):
        t = i / SR
        out[crack + i] += hp.run(r.uniform(-1, 1)) * math.exp(-t * 45) * 1.6
    # 4. Splatter: heavy drops and pieces landing.
    for k in range(9 + r.randint(0, 4)):
        at = crack + int(SR * (0.1 + r.random() * 0.75))
        f = 180 + r.random() * 260
        b = Biquad("bp", f, 2.5)
        size = 0.35 + r.random() * 0.7
        for i in range(int(SR * 0.09)):
            if at + i >= n:
                break
            t = i / SR
            out[at + i] += b.run(r.uniform(-1, 1)) * math.exp(-t * (30 + r.random() * 20)) * 3.0 * size
    rms = math.sqrt(sum(v * v for v in out) / n)
    out = [math.tanh(v / (rms * 4)) for v in out]  # loud and dense, like it's right behind you
    peak = max(abs(v) for v in out)
    return [v / peak * 0.97 for v in out]


def write(name, samples):
    path = f"build/gen-sounds/{name}.wav"
    os.makedirs("build/gen-sounds", exist_ok=True)
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, v)) * 32767)) for v in samples))
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-c:a", "libvorbis", "-q:a", "5", f"{OUT}/{name}.ogg"], check=True)


if __name__ == "__main__":
    for i in (1, 2):
        write(f"tear{i}", tear(66 + i))
    print("done")
