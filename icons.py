#!/usr/bin/env python3
"""Copy icons for the phone's apps out of icon-pack APKs (read as zip data, never installed).
Usage: icons.py PACK.apk [PACK2.apk ...]   Private use: icons go to the phone only, never the repo."""
import re, subprocess, sys, tempfile, zipfile, os
S = os.environ["S"]; DST = "/sdcard/Android/data/xyz.pearos.launcher/files/icons/"
# Samsung/Google apps whose components packs often miss -> words to look for
HINT = {"com.sec.android.app.camera": "camera", "com.samsung.android.messaging": "messages", "com.samsung.android.dialer": "phone",
 "com.samsung.android.contacts": "contacts", "com.samsung.android.app.contacts": "contacts", "com.samsung.android.calendar": "calendar", "com.sec.android.app.myfiles": "files",
 "com.sec.android.gallery3d": "photos", "com.sec.android.app.clockpackage": "clock", "com.android.settings": "settings",
 "com.sec.android.app.popupcalculator": "calculator", "com.sec.android.app.fm": "radio", "com.sec.android.app.samsungapps": "galaxy_store",
 "com.google.android.calculator": "calculator", "com.android.vending": "play_store", "xyz.pearos.store": "app_store", "com.google.android.keep": "notes"}
# Always these names, whatever the pack says about the package: ready apps standing in for Apple's (xyz.pearos.* use their own icons)
FORCE = {"net.thunderbird.android": "email", "app.organicmaps": "maps", "de.danoeh.antennapod": "podcasts", "com.foobnix.pro.pdf.reader": "ibooks",
 "com.github.premnirmal.tickerwidget": "stocks", "com.kunzisoft.keepass.libre": "passwords", "com.bnyro.translate": "translator",
 "com.jarsilio.android.magnifica": "magnifier", "org.woheller69.level": "measure"}
adb = lambda *a: subprocess.run(["adb", "-s", S, *a], capture_output=True, text=True)
out = adb("shell", "cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER").stdout
apps = {}
for c in re.findall(r"^\s*([\w.]+)/([\w.$]+)\s*$", out, re.M):
    apps.setdefault(c[0], []).append(c[1] if c[1][0] != "." else c[0] + c[1])
tmp = tempfile.mkdtemp(); got = {}
for pack in sys.argv[1:]:
    z = zipfile.ZipFile(pack); img = {}
    for i in z.infolist():
        m = re.match(r"res/(?:drawable|mipmap)[^/]*/([^/.]+)\.(png|webp)$", i.filename)
        if m and i.file_size > img.get(m[1], (0,))[0]: img[m[1]] = (i.file_size, i)
    # the whole pack as one zip: Settings > App Icons > Choose from Icon Sets
    name = re.split(r"[ _-]v\d", os.path.basename(pack))[0].replace("-", " ").replace("ios", "iOS"); zp = f"{tmp}/{name}.zip"
    with zipfile.ZipFile(zp, "w") as o:
        for n in sorted(img):
            if not re.match(r"abc_|mtrl_|material_|notification_|design_|common_|btn_|test_", n): o.writestr(n + "." + img[n][1].filename.rsplit(".", 1)[1], z.read(img[n][1]))
    adb("shell", "mkdir -p " + DST.replace("/icons/", "/packs/")); adb("push", zp, DST.replace("/icons/", "/packs/")); os.remove(zp)
    comp, pkg = {}, {}
    for p, a, d in re.findall(r'ComponentInfo\{([^/}]+)/([^}]+)\}"\s+drawable="([^"]+)"', z.read("assets/appfilter.xml").decode("utf8", "ignore")):
        if d in img: comp[p + "/" + a] = d; pkg.setdefault(p, d)
    for p, d in FORCE.items():
        if p not in got and d in img: got[p] = d; open(f"{tmp}/{p}.png", "wb").write(z.read(img[d][1]))
    for p, acts in apps.items():
        if p.startswith("xyz.pearos.") or p in got: continue
        d = next((comp[p + "/" + a] for a in acts if p + "/" + a in comp), None) or pkg.get(p)
        h = HINT.get(p)
        if not d and h: d = next((n for n in (h, "ios_" + h, "apple_" + h, h + "_ios", h + "_1") if n in img), None)
        if d:
            got[p] = d; open(f"{tmp}/{p}.png", "wb").write(z.read(img[d][1]))
if not got: sys.exit("no matches")
adb("shell", "mkdir -p " + DST); r = adb("push", tmp + "/.", DST)
if r.returncode: sys.exit(r.stderr[-200:])
print(f"OK {len(got)}/{len(apps)}; missing:", " ".join(sorted(set(apps) - set(got))))
