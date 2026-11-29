"""Real recordings for his whispers and his breath, from OpenGameArt (public domain, CC0).

  Whispers: "Voices of Madness" by eugeneloza  https://opengameart.org/content/voices-of-madness
            (someone whispering Lorem Ipsum at 2 a.m. for a Lovecraftian game; the menacing takes)
  Breath:   "Ghost breath" by qubodup          https://opengameart.org/content/ghost-breath

Downloads them (once), cuts the phrases below, takes out the hiss and rumble, evens the loudness out
and writes Minecraft-ready mono OGGs into the mod's sounds folder.

Needs ffmpeg. Run from the repository root:  python3 tools/import_oga_sounds.py [cache-dir]
"""
import json, os, subprocess, sys, urllib.request, zipfile

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..')
SOUNDS = os.path.join(ROOT, 'src', 'main', 'resources', 'assets', 'faceless', 'sounds')
CACHE = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, 'build', 'oga-cache')

MADNESS = 'https://opengameart.org/sites/default/files/sounds-of-madness-ogg.zip'
BREATH = 'https://opengameart.org/sites/default/files/ghostbreath.flac'

# (take, start s, length s): whispered phrases, chosen for having almost no voiced sound in them.
WHISPERS = [
    ('b1-menacing.ogg', 46.67, 3.33),
    ('b1-menacing.ogg', 59.33, 2.19),
    ('b1-menacing.ogg', 43.02, 2.31),
    ('a3-menacing.ogg', 44.64, 1.62),
    ('a3-menacing.ogg', 0.03, 2.01),
    ('a5-menacing.ogg', 56.48, 1.44),
]
WHISPER_LUFS = -20.0   # as loud as the old whispers were
BREATH_LUFS = -17.0
CLEAN = 'highpass=f=110,lowpass=f=12000,afftdn=nf=-44:nr=12'


def fetch(url, name):
    os.makedirs(CACHE, exist_ok=True)
    path = os.path.join(CACHE, name)
    if not os.path.exists(path):
        print('downloading', url)
        urllib.request.urlretrieve(url, path)
    return path


def ffmpeg(*args):
    return subprocess.run(['ffmpeg', '-hide_banner', '-nostdin', '-y', *args], check=True, capture_output=True, text=True)


def loudnorm_measure(src, filters, target):
    """First pass of two-pass loudness normalisation: what the clip measures after `filters`."""
    out = subprocess.run(['ffmpeg', '-hide_banner', '-nostdin', '-i', src, '-af',
                          f'{filters},loudnorm=I={target}:TP=-1.5:LRA=11:print_format=json', '-f', 'null', '-'],
                         check=True, capture_output=True, text=True).stderr
    return json.loads(out[out.rindex('{'):out.rindex('}') + 1])


def render(src, dst, pre, target, fade_out):
    """Clean, level (linearly, so the whisper keeps its shape), fade and encode."""
    m = loudnorm_measure(src, pre, target)
    norm = (f'loudnorm=I={target}:TP=-1.5:LRA=11:linear=true:measured_I={m["input_i"]}:measured_TP={m["input_tp"]}'
            f':measured_LRA={m["input_lra"]}:measured_thresh={m["input_thresh"]}:offset={m["target_offset"]}')
    dur = float(subprocess.run(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', src],
                               check=True, capture_output=True, text=True).stdout)
    chain = f'{pre},{norm},afade=t=in:d=0.02,afade=t=out:st={max(0.0, dur - fade_out):.3f}:d={fade_out}'
    ffmpeg('-i', src, '-af', chain, '-ac', '1', '-ar', '44100', '-c:a', 'libvorbis', '-q:a', '5', dst)


def main():
    madness = zipfile.ZipFile(fetch(MADNESS, 'sounds-of-madness-ogg.zip'))
    work = os.path.join(CACHE, 'work')
    os.makedirs(work, exist_ok=True)
    for i, (take, start, length) in enumerate(WHISPERS, 1):
        take_path = os.path.join(work, take)
        if not os.path.exists(take_path):
            with open(take_path, 'wb') as f:
                f.write(madness.read(take))
        cut = os.path.join(work, f'whisper{i}.wav')
        # a little air before and after the phrase
        ffmpeg('-ss', f'{max(0.0, start - 0.08):.2f}', '-t', f'{length + 0.23:.2f}', '-i', take_path, '-ac', '1', cut)
        render(cut, os.path.join(SOUNDS, f'whisper{i}.ogg'), CLEAN, WHISPER_LUFS, 0.12)
        print('whisper', i, 'from', take, start)
    breath = fetch(BREATH, 'ghostbreath.flac')
    cut = os.path.join(work, 'breath.wav')
    ffmpeg('-i', breath, '-ac', '1', '-ar', '48000', cut)
    render(cut, os.path.join(SOUNDS, 'breath.ogg'), 'highpass=f=60,afftdn=nf=-50:nr=8', BREATH_LUFS, 0.3)
    print('breath')


if __name__ == '__main__':
    main()
