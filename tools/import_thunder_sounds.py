"""Real thunder, from OpenGameArt (all public domain, CC0), cut for client/Thunder: a crack and a boom from close by,
a boom that rolls from the middle distance, a long low rumble from far off. Give it the folder the downloads are in:

  python3 tools/import_thunder_sounds.py <folder>

Sources (each page is https://opengameart.org/content/<slug>):
  "Rain + Long Thunder" by wuxiascrub          rain-long-thunder     (one real strike: the crack, the boom, the long roll after)
  "100 CC0 SFX #2" by rubberduck               100-cc0-sfx-2         (sfx100v2_thunder_01: a boom and a second rumble)
  "rain and thunders" by kindland              rain-and-thunders     (a storm: its booms and far rolls)
The recordings have rain under them; it's filtered down (thunder is nearly all low sound) and the game's own rain covers the rest.
"""
import subprocess, sys

SRC = sys.argv[1].rstrip('/') + '/'
OUT = 'src/main/resources/assets/faceless/sounds/'
A = 'rain-long-thunder/rain-thunder.ogg'
B = '100-cc0-sfx-2/sfx100v2_thunder_01.ogg'
C = 'rain-and-thunders/Dark_Rainy_Night(ambience).ogg'


def cut(src, name, start, length, peak, tail, filters=''):
    """One mono piece, faded in over a blink and out over `tail` seconds, set to a peak level (dB)."""
    f = 'aresample=44100,pan=mono|c0=0.5*c0+0.5*c1' + (',' + filters if filters else '')
    f += ',afade=t=in:d=0.04,afade=t=out:st=%f:d=%f' % (max(0.0, length - tail), tail)
    tmp = OUT + name + '.tmp.wav'
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-ss', str(start), '-t', str(length), '-i', SRC + src, '-af', f, '-c:a', 'pcm_s16le', tmp], check=True)
    out = subprocess.run(['ffmpeg', '-hide_banner', '-i', tmp, '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    top = float(out.split('max_volume:')[1].split()[0])
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-af', 'volume=%fdB' % (peak - top), '-c:a', 'libvorbis', '-q:a', '5', '-ac', '1', OUT + name + '.ogg'], check=True)
    subprocess.run(['rm', '-f', tmp])


# close by: the crack, the boom on its heels, and the start of the roll (the rain hiss taken down above 5 kHz only: the crack needs its edge)
cut(A, 'thunder_close1', 21.0, 10.5, -1.0, 3.0, 'lowpass=f=5000')
# ... and the same stroke a shade lower and slower (there's only the one real crack to be had), so two strikes running don't sound alike
cut(A, 'thunder_close2', 21.0, 8.0, -1.0, 2.5, 'asetrate=44100*0.88,aresample=44100,lowpass=f=4200')
# the middle distance: a boom, and it rolls
cut(B, 'thunder_mid1', 0.3, 4.9, -2.5, 1.2, 'lowpass=f=2200')
cut(C, 'thunder_mid2', 32.6, 6.2, -2.5, 1.8, 'lowpass=f=1400')
cut(C, 'thunder_mid3', 50.6, 6.6, -2.5, 1.8, 'lowpass=f=1400')
# far off: only the low end gets this far, and it goes on
cut(A, 'thunder_far1', 31.5, 12.5, -5.0, 4.0, 'lowpass=f=420')
cut(C, 'thunder_far2', 18.2, 4.4, -5.0, 1.6, 'lowpass=f=300')
cut(C, 'thunder_far3', 58.2, 5.8, -5.0, 1.8, 'lowpass=f=300')
cut(C, 'thunder_far4', 78.6, 6.8, -5.0, 2.0, 'lowpass=f=300')
