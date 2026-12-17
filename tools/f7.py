#!/usr/bin/env python3
"""f7.py fetch  -> tools/f7/f7_<name>.xml ; f7.py apply -> overwrite drawables per tools/f7_map.txt"""
import os, re, sys, tarfile, tempfile, urllib.request
import xml.etree.ElementTree as ET
H = os.path.dirname(os.path.abspath(__file__)); OUT = os.path.join(H, 'f7')
ROOT = os.path.dirname(os.path.dirname(H))
URL = 'https://github.com/framework7io/framework7-icons/archive/refs/heads/master.tar.gz'

def vec(svg, color='#FFFFFFFF', size='24dp'):
    r = ET.fromstring(svg); vb = r.get('viewBox').replace(',', ' ').split()
    paths = []
    for p in r.iter('{http://www.w3.org/2000/svg}path'):
        eo = ' android:fillType="evenOdd"' if 'evenodd' in (p.get('fill-rule', '') + p.get('clip-rule', '')) else ''
        paths.append('  <path\n      android:fillColor="%s"%s\n      android:pathData="%s"/>' % (color, eo, re.sub(r'\s+', ' ', p.get('d')).strip()))
    return ('<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="%s"\n    android:height="%s"\n'
            '    android:viewportWidth="%s"\n    android:viewportHeight="%s">\n%s\n</vector>\n' % (size, size, vb[2], vb[3], '\n'.join(paths)))

def fetch():
    os.makedirs(OUT, exist_ok=True); n = 0
    with tempfile.TemporaryDirectory() as t:
        tp = os.path.join(t, 'a.tgz'); urllib.request.urlretrieve(URL, tp)
        with tarfile.open(tp) as tf:
            for m in tf:
                b = os.path.basename(m.name)
                if m.name.endswith('/LICENSE'):
                    open(os.path.join(OUT, 'LICENSE'), 'wb').write(tf.extractfile(m).read())
                elif '/src/sf/' in m.name and b.endswith('.svg'):
                    open(os.path.join(OUT, 'f7_%s.xml' % b[:-4]), 'w').write(vec(tf.extractfile(m).read().decode()))
                    n += 1
    print('OK', n)

def apply():
    bad = 0
    for ln in open(os.path.join(H, 'f7_map.txt')):
        ln = ln.split('#')[0].split()
        if len(ln) != 2: continue
        proj, name = ln[0].split('/'); f7 = os.path.join(OUT, 'f7_%s.xml' % ln[1])
        tgt = os.path.join(ROOT, proj, 'app/src/main/res/drawable', name + '.xml')
        if not (os.path.exists(f7) and os.path.exists(tgt)): print('MISSING', ln); bad += 1; continue
        old = open(tgt).read(); new = open(f7).read()
        c = re.search(r'android:fillColor="([^"]+)"', old)
        sz = re.search(r'android:width="([^"]+)"', old)
        if c and not re.match('#00.{6}$', c.group(1)): new = new.replace('#FFFFFFFF', c.group(1))
        if sz: new = new.replace('android:width="24dp"', 'android:width="%s"' % sz.group(1)).replace('android:height="24dp"', 'android:height="%s"' % sz.group(1))
        open(tgt, 'w').write(new)
    print('OK' if not bad else 'DONE with %d missing' % bad)

{'fetch': fetch, 'apply': apply}[sys.argv[1] if len(sys.argv) > 1 else 'fetch']()
