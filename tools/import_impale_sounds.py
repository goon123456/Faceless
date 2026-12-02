"""The impaling (haunt/Impaling): something heavy dragged over leafy ground in the dark, pull by pull, then the wet
sound of the branch going through. Give it the folder the downloads are in:

  python3 tools/import_impale_sounds.py <folder>

Sources (OpenGameArt, CC0):
  "Sound Effects Pack" by OwlishMedia (Owlish Media Sound Effects.zip, unzipped as owlish/): grass_footsteps.wav,
      blanket-movement-1.wav, fruit1.wav, fruit3.wav, slap2.wav
  "Different steps on wood, stone, leaves, gravel and mud" ([kdd]DifferentSteps_0.zip, unzipped as steps/): leaves01/02.ogg, mud02.ogg
  "Impact" by qubodup (qubodupImpact.7z, unpacked as impact/): qubodupImpactMeat01/02.ogg
  and the mod's own tear1.ogg (the wet tearing from his tearing people apart)
"""
import subprocess, sys

SRC = sys.argv[1].rstrip('/') + '/'
OUT = 'src/main/resources/assets/faceless/sounds/'
GRASS = 'owlish/Footsteps/grass_footsteps.wav'
CLOTH = 'owlish/Cloth, Rustle/320137__owlstorm__blanket-movement-1.wav'


def make(name, inputs, fc, peak):
    tmp = OUT + name + '.tmp.wav'
    args = ['ffmpeg', '-y', '-loglevel', 'error']
    for i in inputs:
        args += ['-i', i if i.startswith(OUT) else SRC + i]
    subprocess.run(args + ['-filter_complex', fc, '-ac', '1', '-ar', '44100', '-c:a', 'pcm_s16le', tmp], check=True)
    out = subprocess.run(['ffmpeg', '-hide_banner', '-i', tmp, '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    top = float(out.split('max_volume:')[1].split()[0])
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-af', 'volume=%fdB' % (peak - top), '-c:a', 'libvorbis', '-q:a', '5', OUT + name + '.ogg'], check=True)
    subprocess.run(['rm', '-f', tmp])


def drag(name, pulls):
    """A body pulled over leaves and dirt: each pull a swell of crushed leaves, grass and cloth sliding, then a stop."""
    inputs, parts, labels = [], [], []
    for k, (g0, c0, leaf, start, length) in enumerate(pulls):
        base = len(inputs)
        inputs += [GRASS, CLOTH, 'steps/leaves0%d.ogg' % leaf]
        env = 'afade=t=in:d=%f,afade=t=out:st=%f:d=0.3' % (length * 0.45, length - 0.3)
        parts.append('[%d]atrim=%f:%f,asetpts=PTS-STARTPTS,aresample=44100,pan=mono|c0=c0,asetrate=44100*0.8,aresample=44100,lowpass=f=3000,%s,adelay=%d[g%d]'
                     % (base, g0, g0 + length / 0.8, env, int(start * 1000), k))
        parts.append('[%d]atrim=%f:%f,asetpts=PTS-STARTPTS,aresample=44100,pan=mono|c0=c0,asetrate=44100*0.7,aresample=44100,lowpass=f=2200,volume=0.8,%s,adelay=%d[c%d]'
                     % (base + 1, c0, c0 + length / 0.7, env, int(start * 1000), k))
        parts.append('[%d]aresample=44100,pan=mono|c0=c0,asetrate=44100*0.55,aresample=44100,lowpass=f=2500,adelay=%d[l%d]'
                     % (base + 2, int((start + length * 0.3) * 1000), k))
        labels += ['[g%d]' % k, '[c%d]' % k, '[l%d]' % k]
    fc = ';'.join(parts) + ';' + ''.join(labels) + 'amix=inputs=%d:normalize=0,atrim=0:4.2,afade=t=out:st=3.8:d=0.4' % len(labels)
    make(name, inputs, fc, -6.0)


drag('impale_drag1', [(0.0, 0.5, 1, 0.0, 1.0), (1.1, 3.0, 2, 1.35, 1.1), (2.2, 6.0, 1, 2.85, 1.2)])
drag('impale_drag2', [(0.6, 1.5, 2, 0.1, 1.2), (1.6, 4.5, 1, 1.65, 0.9), (2.4, 7.5, 2, 2.9, 1.2)])


def stab(name, meat, fruit, rate):
    """Through: a heavy wet thud of meat, a squash, and the tearing after it, all slowed and dark."""
    fc = ('[0]aresample=44100,pan=mono|c0=c0,asetrate=44100*%f,aresample=44100[m];'
          '[1]aresample=44100,pan=mono|c0=c0,asetrate=44100*%f,aresample=44100,adelay=30,volume=0.9[f];'
          '[2]aresample=44100,pan=mono|c0=c0,asetrate=44100*0.62,aresample=44100,adelay=50,volume=0.6[s];'
          '[3]atrim=0:1.1,asetpts=PTS-STARTPTS,aresample=44100,pan=mono|c0=c0,asetrate=44100*0.85,aresample=44100,adelay=120,volume=0.7,afade=t=out:st=0.9:d=0.5[t];'
          '[m][f][s][t]amix=inputs=4:normalize=0,lowpass=f=6000,apad=pad_dur=0.3' % (rate, rate * 0.9))
    make(name, ['impact/qubodupImpact/%s.ogg' % meat, 'owlish/Impacts/%s.wav' % fruit, 'owlish/Impacts/slap2.wav', OUT + 'tear1.ogg'], fc, -1.0)


stab('impale_stab1', 'qubodupImpactMeat01', 'fruit1', 0.7)
stab('impale_stab2', 'qubodupImpactMeat02', 'fruit3', 0.62)
