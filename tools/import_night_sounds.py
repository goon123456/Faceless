"""Owls and far-off wolves, for client/NightCalls. Both recordings are US federal government works (public domain),
from Wikimedia Commons. Give it the folder the downloads are in:

  python3 tools/import_night_sounds.py <folder>

  "Barred Owl, Yellowstone National Park.oga"  (National Park Service)            -> owl.oga
  "Wolf howls.ogg"                              (US Fish and Wildlife Service)     -> Wolf_howls.ogg
"""
import subprocess, sys

SRC = sys.argv[1].rstrip('/') + '/'
OUT = 'src/main/resources/assets/faceless/sounds/'


def cut(src, name, start, length, peak, tail, filters=''):
    """One mono piece, faded in over a blink and out over `tail` seconds, set to a peak level (dB)."""
    f = 'aresample=44100,pan=mono|c0=c0' + (',' + filters if filters else '')
    f += ',afade=t=in:d=0.05,afade=t=out:st=%f:d=%f' % (max(0.0, length - tail), tail)
    tmp = OUT + name + '.tmp.wav'
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-ss', str(start), '-t', str(length), '-i', SRC + src, '-af', f, '-c:a', 'pcm_s16le', tmp], check=True)
    out = subprocess.run(['ffmpeg', '-hide_banner', '-i', tmp, '-af', 'volumedetect', '-f', 'null', '-'], capture_output=True, text=True).stderr
    top = float(out.split('max_volume:')[1].split()[0])
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp, '-af', 'volume=%fdB' % (peak - top), '-c:a', 'libvorbis', '-q:a', '5', '-ac', '1', OUT + name + '.ogg'], check=True)
    subprocess.run(['rm', '-f', tmp])


# an owl in the trees: the whole call, the same bird a little deeper (another owl), and just its first notes
cut('owl.oga', 'owl1', 0.0, 5.26, -4.0, 0.6, 'highpass=f=120')
cut('owl.oga', 'owl2', 0.0, 5.26, -5.0, 0.6, 'asetrate=44100*0.86,aresample=44100,highpass=f=100')
cut('owl.oga', 'owl3', 0.0, 2.6, -5.0, 0.5, 'asetrate=44100*1.06,aresample=44100,highpass=f=120')
# wolves, far off: three stretches of the pack howling, the top taken off (distance) and a long tail of echo
far = 'lowpass=f=2400,aecho=0.8:0.6:420|900:0.25|0.15'
cut('Wolf_howls.ogg', 'howl1', 0.0, 12.5, -6.0, 3.0, far)
cut('Wolf_howls.ogg', 'howl2', 13.0, 6.8, -6.0, 2.0, far)
cut('Wolf_howls.ogg', 'howl3', 20.0, 6.2, -6.0, 2.0, far)
