"""Real recordings for the rain, the wind, footsteps, crows and the woods, from OpenGameArt (all public domain, CC0).
These used to be synthesized. Give it the folder the downloads are in:

  python3 tools/import_weather_sounds.py <folder>

Sources (each page is https://opengameart.org/content/<slug>):
  Rain:        "Rain (loopable)" by Ylmir                                   rain-loopable
  Roof rain:   "Rain in the Gutter Loop" by Ogrebane                        rain-gutter-loop
               "Rain on Window Loop" by alxl (CC0 among its licences)       rain-on-window-loop
  Wind:        "Storm Arwen 2022" by Tsorthan Grove                         storm-arwen-2022
  Footsteps:   "Different steps on wood, stone, leaves, gravel and mud" by TinyWorlds
                                                                            different-steps-on-wood-stone-leaves-gravel-and-mud
               "Fantozzi's Footsteps (Grass/Sand & Stone)" by qubodup       fantozzis-footsteps-grasssand-stone
               "42 Snow and Gravel Footsteps" by qubodup (rec. Corsica_S)   42-snow-and-gravel-footsteps
               "Footsteps" by GboxMikeFozzy                                 footsteps-0
               "100 CC0 SFX #2" by rubberduck                               100-cc0-sfx-2
  Crows:       "Crows singing" by IgnasD                                    crows-singing
               "Crow caw" by zeroisnotnull                                  crow-caw
  Woods:       "AMB Outside 1" by Kresiek The Furry                         amb-outside-1
               "Tree Creaking" by AntumDeluge                               tree-creaking
"""
import array, subprocess, sys, wave

SRC = sys.argv[1].rstrip('/') + '/'
OUT = 'src/main/resources/assets/faceless/sounds/'
RATE = 44100


def run(args):
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error'] + args, check=True)


def cut(src, name, start, length, peak=-3.5, fade=0.05, extra='', loop=0.0):
    """One mono piece of a recording, faded at both ends (or, with `loop`, its end blended into its start), set to a peak level."""
    take = length + loop
    f = 'aresample=%d,pan=mono|c0=0.5*c0+0.5*c1' % RATE if channels(src) > 1 else 'aresample=%d' % RATE
    if extra: f += ',' + extra
    tmp = OUT + name + '.tmp.wav'
    run(['-ss', str(start), '-t', str(take), '-i', SRC + src, '-af', f, '-c:a', 'pcm_s16le', tmp])
    if loop:
        # the tail fades out over the head fading in: no click where it comes round
        with wave.open(tmp) as w:
            pcm = array.array('h', w.readframes(w.getnframes()))
        n, body = int(loop * RATE), int(length * RATE)
        pcm.extend([0] * max(0, n + body - len(pcm)))
        for i in range(n):
            k = i / n
            pcm[i] = int(pcm[i] * k + pcm[body + i] * (1 - k))
        with wave.open(OUT + name + '.tmp2.wav', 'wb') as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(RATE)
            w.writeframes(pcm[:body].tobytes())
    else:
        run(['-i', tmp, '-af', 'afade=t=in:d=%f,afade=t=out:st=%f:d=%f' % (min(fade, 0.01) if length < 1 else fade, length - fade, fade), OUT + name + '.tmp2.wav'])
    out = subprocess.run(['ffmpeg', '-hide_banner', '-i', OUT + name + '.tmp2.wav', '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    top = float(out.split('max_volume:')[1].split()[0])
    run(['-i', OUT + name + '.tmp2.wav', '-af', 'volume=%fdB' % (peak - top), '-c:a', 'libvorbis', '-q:a', '4', '-ac', '1', OUT + name + '.ogg'])
    subprocess.run(['rm', '-f', tmp, OUT + name + '.tmp2.wav'])


def channels(src):
    return int(subprocess.check_output(['ffprobe', '-v', 'error', '-select_streams', 'a:0', '-show_entries', 'stream=channels', '-of', 'csv=p=0', SRC + src]).split()[0])


def loudest(src, length, count):
    """Where the `count` loudest stretches of `length` seconds start (apart from each other): for picking calls out of a longer recording."""
    raw = subprocess.check_output(['ffmpeg', '-loglevel', 'error', '-i', SRC + src, '-ac', '1', '-ar', '8000', '-f', 's16le', '-'])
    a = array.array('h', raw)
    step, win = 400, int(length * 8000)
    scores = [(sum(abs(v) for v in a[i:i + win:8]), i / 8000) for i in range(0, max(1, len(a) - win), step)]
    picked = []
    for score, t in sorted(scores, reverse=True):
        if all(abs(t - p) > length for p in picked):
            picked.append(t)
            if len(picked) == count: break
    return picked


# the rain: four short pieces the game plays over and over, all around you
for i, (f, at) in enumerate([('rain/Rain OGG/1.ogg', 4), ('rain/Rain OGG/2.ogg', 6), ('rain/Rain OGG/3.ogg', 12), ('rain/Rain OGG/4.ogg', 9)], 1):
    cut(f, 'rain%d' % i, at, 3.2, peak=-6, fade=0.4)
# ... and under a roof
cut('rain_roof/rain-gutter-loop_0.mp3', 'rain_above1', 8, 3.2, peak=-6, fade=0.4)
cut('rain_roof/rain_on_window_loop.wav', 'rain_above2', 2, 3.2, peak=-6, fade=0.4, extra='lowpass=f=3500')
cut('rain_roof/rain-gutter-loop_0.mp3', 'rain_above3', 30, 3.2, peak=-6, fade=0.4)
# wind: one long loop
cut('wind/storm_arwen_2022.flac', 'wind', 40, 22, peak=-5, loop=2.0, extra='highpass=f=60')
# footsteps, laid over the game's own
P = 'steps_gravel/[kdd]DifferentSteps_0/'
F = 'steps_grass/Fantozzi-footsteps/Fantozzi-footsteps/ogg/'
C = 'steps_gravel/corsica_s-walking_in_snow/Corsica_S-Walking_in_Snow/'
steps = {
    'grass': [P + 'leaves01.ogg', P + 'leaves02.ogg', F + 'Fantozzi-SandL1.ogg'],
    'gravel': [P + 'gravel.ogg', C + 'Corsica_S-Walking_on_snow_covered_gravel_03.flac', C + 'Corsica_S-Walking_on_snow_covered_gravel_09.flac'],
    'wood': [P + 'wood01.ogg', P + 'wood02.ogg', P + 'wood03.ogg'],
    'stone': ['steps_stone/01-footstep.ogg', 'steps_stone/03-footstep.ogg', 'steps_stone/05-footstep.ogg'],
    'wet': ['steps_stone/sfx_100_v2/sfx100v2_footstep_wet_0%d.ogg' % n for n in (1, 2, 3)],
}
for kind, files in steps.items():
    for i, f in enumerate(files, 1):
        d = float(subprocess.check_output(['ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', SRC + f]))
        cut(f, 'step_%s%d' % (kind, i), 0, min(d, 0.6), peak=-6, fade=0.03)
# crows
cut('crow/crow_caw.wav', 'crow1', 0, 0.5, peak=-3.5, fade=0.03)
t = loudest('crow/Crows.ogg', 1.8, 1)[0]
cut('crow/Crows.ogg', 'crow2', t, 1.8, peak=-3.5, fade=0.12)
# his woods: a still evening outside, a tree creaking somewhere, the air moving a long way off
cut('forest_night/amb_outdoor1_loop.ogg', 'woods_base', 2, 24, peak=-8, loop=2.0, extra='lowpass=f=6000')
cut('wind/tree_creak.flac', 'woods_creak', 0, 6.5, peak=-14, fade=0.3)
cut('wind/storm_arwen_2022.flac', 'woods_air', 90, 24, peak=-14, loop=2.0, extra='lowpass=f=900')
run(['-i', OUT + 'woods_base.ogg', '-i', OUT + 'woods_creak.ogg', '-i', OUT + 'woods_air.ogg', '-filter_complex',
     '[1:a]adelay=9000[c];[0:a][c][2:a]amix=inputs=3:normalize=0:duration=first[o]', '-map', '[o]', '-c:a', 'libvorbis', '-q:a', '4', '-ac', '1', OUT + 'woods_ambience.ogg'])
subprocess.run(['rm', '-f', OUT + 'woods_base.ogg', OUT + 'woods_creak.ogg', OUT + 'woods_air.ogg'])
