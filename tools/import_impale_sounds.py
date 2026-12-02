"""The impaling (haunt/Impaling): something heavy dragged over the ground in the dark, then the wet sound of the branch
going through. Give it the folder the downloads are in:

  python3 tools/import_impale_sounds.py <folder>

Sources (OpenGameArt, CC0):
  "Scrapes" by AntumDeluge                   scrape-1.ogg .. scrape-8.ogg   (something dragged over cinder block)
  "Squish Sounds Effects" by EZduzziteh      squishsplat_impact.mp3, squish_03.mp3, squish_05.mp3
"""
import subprocess, sys

SRC = sys.argv[1].rstrip('/') + '/'
OUT = 'src/main/resources/assets/faceless/sounds/'


def make(name, inputs, filter_complex, peak):
    tmp = OUT + name + '.tmp.wav'
    args = ['ffmpeg', '-y', '-loglevel', 'error']
    for i in inputs:
        args += ['-i', SRC + i]
    subprocess.run(args + ['-filter_complex', filter_complex, '-ac', '1', '-ar', '44100', '-c:a', 'pcm_s16le', tmp], check=True)
    out = subprocess.run(['ffmpeg', '-hide_banner', '-i', tmp, '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    top = float(out.split('max_volume:')[1].split()[0])
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-af', 'volume=%fdB' % (peak - top), '-c:a', 'libvorbis', '-q:a', '5', OUT + name + '.ogg'], check=True)
    subprocess.run(['rm', '-f', tmp])


# dragged: four scrapes one after another, slowed and darkened (a body, not a crate), a pause between pulls
def drag(name, picks, rate):
    parts, labels = [], []
    for k, (i, gap) in enumerate(picks):
        parts.append('[%d]aresample=44100,pan=mono|c0=c0,asetrate=44100*%f,aresample=44100,lowpass=f=1800,apad=pad_dur=%f[d%d]' % (k, rate, gap, k))
        labels.append('[d%d]' % k)
    fc = ';'.join(parts) + ';' + ''.join(labels) + 'concat=n=%d:v=0:a=1,afade=t=in:d=0.1,afade=t=out:st=3.6:d=0.6,atrim=0:4.2' % len(picks)
    make(name, ['scrape-%d.ogg' % i for i, _ in picks], fc, -6.0)


drag('impale_drag1', [(2, 0.25), (5, 0.35), (3, 0.2), (7, 0.1)], 0.72)
drag('impale_drag2', [(4, 0.3), (1, 0.2), (8, 0.3), (6, 0.1)], 0.66)
# the branch going through: two wet impacts on top of each other, slowed, and a low thump under them
make('impale_stab1', ['squishsplat_impact.mp3', 'squish_03.mp3'],
     '[0]aresample=44100,pan=mono|c0=c0,asetrate=44100*0.72,aresample=44100[a];'
     '[1]aresample=44100,pan=mono|c0=c0,asetrate=44100*0.8,aresample=44100,adelay=40[b];'
     'sine=f=55:d=0.35,afade=t=out:st=0.05:d=0.3,volume=0.8[c];[a][b][c]amix=inputs=3:normalize=0,apad=pad_dur=0.4', -1.0)
make('impale_stab2', ['squishsplat_impact.mp3', 'squish_05.mp3'],
     '[0]aresample=44100,pan=mono|c0=c0,asetrate=44100*0.66,aresample=44100[a];'
     '[1]aresample=44100,pan=mono|c0=c0,asetrate=44100*0.75,aresample=44100,adelay=60[b];'
     'sine=f=48:d=0.4,afade=t=out:st=0.05:d=0.35,volume=0.8[c];[a][b][c]amix=inputs=3:normalize=0,apad=pad_dur=0.4', -1.0)
