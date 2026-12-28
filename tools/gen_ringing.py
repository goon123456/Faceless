"""Makes the ringing in your ears that comes with his sickness: a dull thud, then a high ringing under a muffled rush.

Run from the project root: python3 tools/gen_ringing.py (needs numpy and ffmpeg). The same every time.
"""
import os
import subprocess
import sys
import tempfile
import wave

import numpy as np

SR = 44100
OUT = "src/main/resources/assets/faceless/sounds/ear_ringing.ogg"


def env(n, attack, release):
    e = np.ones(n)
    e[:int(attack * SR)] = np.linspace(0, 1, int(attack * SR)) ** 2
    e[-int(release * SR):] = np.linspace(1, 0, int(release * SR)) ** 2
    return e


def muffled(x, cutoff):
    spectrum = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    return np.fft.irfft(spectrum / (1 + (f / cutoff) ** 4), len(x))


def ringing():
    rng = np.random.default_rng(4)
    n = int(5.5 * SR)
    t = np.arange(n) / SR

    def tone(f, phase=0):
        return np.sin(2 * np.pi * f * t + phase)

    thump = np.sin(2 * np.pi * (58 * t + 14 * (1 - np.exp(-t * 9)) / 9)) * np.exp(-t * 5)
    rush = muffled(rng.standard_normal(n), 420)
    rush /= np.abs(rush).max()
    x = .10 * (tone(4300) + .7 * tone(4311, 1) + .3 * tone(6450)) * env(n, .08, 4) + .5 * thump + .28 * rush * env(n, .05, 4.5)
    return x / np.abs(x).max() * .42


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else OUT
    with tempfile.TemporaryDirectory() as d:
        path = os.path.join(d, "ringing.wav")
        with wave.open(path, "wb") as w:
            w.setparams((1, 2, SR, 0, "NONE", ""))
            w.writeframes((ringing() * 32767).astype("<i2").tobytes())
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", path, "-ac", "1", "-ar", str(SR), "-c:a", "libvorbis", "-q:a", "5", out], check=True)
