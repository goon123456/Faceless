"""The night chorus, for client/NightCalls: crickets all night long, a cricket close by, frogs at the water, a poorwill
in the trees, coyotes far off, and a second owl. Give it the folder the downloads are in:

  python3 tools/import_night_chorus.py <folder>

Sources:
  National Park Service Sound Gallery (https://www.nps.gov/subjects/sound/gallery.htm), public domain:
    nri-Cricket.mp3 (Mojave)  nri-GreenTreeFrogEvergladesNP.mp3  nri-PigFrogEvergladesNP.mp3
    nri-CommonPoorwillGRBA.mp3  nri-CoyotesMOJA.mp3  nri-SpottedOwlYOSE.mp3   (saved without the "nri-")
  OpenGameArt, CC0: "Crickets Ambient Noise - loopable" by Wolfgang_ (crickets-oneloop.mp3, crickets_1.mp3; saved as oga_*)
"""
import subprocess, sys

SRC = sys.argv[1].rstrip('/') + '/'
OUT = 'src/main/resources/assets/faceless/sounds/'


def cut(src, name, start, length, peak, tail=0.0, filters='', fade_in=0.05):
    """One mono piece set to a peak level (dB); faded in and out unless it's to loop (tail 0, fade_in 0)."""
    f = 'aresample=44100,pan=mono|c0=0.5*c0+0.5*c1' + (',' + filters if filters else '')
    if fade_in > 0:
        f += ',afade=t=in:d=%f' % fade_in
    if tail > 0:
        f += ',afade=t=out:st=%f:d=%f' % (max(0.0, length - tail), tail)
    tmp = OUT + name + '.tmp.wav'
    args = ['ffmpeg', '-y', '-loglevel', 'error']
    if start is not None:
        args += ['-ss', str(start), '-t', str(length)]
    subprocess.run(args + ['-i', SRC + src, '-af', f, '-c:a', 'pcm_s16le', tmp], check=True)
    out = subprocess.run(['ffmpeg', '-hide_banner', '-i', tmp, '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    top = float(out.split('max_volume:')[1].split()[0])
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-af', 'volume=%fdB' % (peak - top), '-c:a', 'libvorbis', '-q:a', '5', '-ac', '1', OUT + name + '.ogg'], check=True)
    subprocess.run(['rm', '-f', tmp])


# the chorus that goes all night (made to loop: no fades)
cut('oga_crickets-oneloop.mp3', 'crickets1', None, 0, -6.0, 0, 'highpass=f=1500', fade_in=0)
cut('oga_crickets_1.mp3', 'crickets2', None, 0, -6.0, 0, 'highpass=f=1500', fade_in=0)
# a cricket close by, in the grass
cut('Cricket.mp3', 'cricket1', 4.5, 10.0, -8.0, 1.0, 'highpass=f=2000')
cut('Cricket.mp3', 'cricket2', 14.5, 9.5, -8.0, 1.0, 'highpass=f=2000,asetrate=44100*1.08,aresample=44100')
# frogs at the water
cut('GreenTreeFrogEvergladesNP.mp3', 'frog1', 0.0, 5.0, -6.0, 0.8, 'highpass=f=250')
cut('GreenTreeFrogEvergladesNP.mp3', 'frog2', 5.0, 4.9, -6.0, 0.8, 'highpass=f=250')
cut('PigFrogEvergladesNP.mp3', 'frog3', 0.0, 2.1, -5.0, 0.3, 'highpass=f=80')
# a poorwill calling in the dark (and a second, a little lower)
cut('CommonPoorwillGRBA.mp3', 'poorwill1', 0.0, 6.5, -6.0, 0.8, 'highpass=f=300')
cut('CommonPoorwillGRBA.mp3', 'poorwill2', 0.0, 6.5, -7.0, 0.8, 'highpass=f=280,asetrate=44100*0.93,aresample=44100')
# coyotes, far off (the top taken off, a long echo)
far = 'lowpass=f=2600,aecho=0.8:0.6:380|850:0.25|0.15'
cut('CoyotesMOJA.mp3', 'coyotes1', 0.0, 9.9, -7.0, 2.0, far)
cut('CoyotesMOJA.mp3', 'coyotes2', 0.0, 9.9, -8.0, 2.0, far + ',asetrate=44100*0.9,aresample=44100')
# another owl: a spotted owl
cut('SpottedOwlYOSE.mp3', 'owl4', 0.0, 5.3, -5.0, 0.6, 'highpass=f=120')
