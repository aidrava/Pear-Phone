#!/usr/bin/env python3
"""readme.py: main README from apps.tsv. readme.py BRANCH: that branch's README and pear/ pictures. Pictures: docs/icons, docs/screens (NAME.png, NAME-2.png...)."""
import glob, os, shutil, sys
os.chdir(os.path.dirname(os.path.abspath(__file__)))
REPO = "https://github.com/aidrava/Pear-Phone"
NOTE = open("notice.md").read().strip()
rows = [(l.rstrip("\n") + "\t" * 6).split("\t")[:6] for l in open("apps.tsv") if l.strip() and l[0] != "#"]
rows = [(b, s, [a.split(":") for a in ap.split(",")], d, f.split("|") if f else None, u) for b, s, ap, d, f, u in rows]
shots = lambda n: sorted(glob.glob(f"docs/screens/{n}.png") + glob.glob(f"docs/screens/{n}-[0-9].png"))
def img(p, w, alt): return f'<img src="{p}" width="{w}" alt="{alt}">'
def main():
    o = ["# Pear Phone", "", NOTE, "", "iOS-style apps for Android, built for a Samsung Galaxy J6 (Android 10). Each app has its own branch.", "",
         "| Icon | App | Branch | What it does | Forked from |", "|---|---|---|---|---|"]
    for b, _, ap, d, f, _ in rows:
        for n, t in ap:
            o.append(f"| {img(f'docs/icons/{n}.png', 56, t)} | **{t}** | [`{b}`](../../tree/{b}) | {d if len(ap) == 1 else ''} | {f'[{f[0]}]({f[1]}) ({f[2]})' if f else ''} |")
    o += ["", "Apps with something under *Forked from* are modified versions (December 2026) of those projects; their licences and copyright notices are in their branches. The icons are our own drawings.",
          "", "## Screenshots", "", "<table>"]
    cells = [(n, t) for _, _, ap, *_ in rows for n, t in ap if shots(n)]
    for i in range(0, len(cells), 4):
        o.append("<tr>" + "".join(f'<td align="center">{img(shots(n)[0], 180, t + " screenshot")}<br>{img(f"docs/icons/{n}.png", 24, "")} <b>{t}</b></td>' for n, t in cells[i:i+4]) + "</tr>")
    o += ["</table>", "", open("build.md").read().strip(), ""]
    open("README.md", "w").write("\n".join(o))
def branch(b):
    _, _, ap, d, f, u = next(r for r in rows if r[0] == b)
    old = next((x for x in os.listdir(b) if x.lower() == "readme.md"), None) if f else None
    text = open(f"{b}/{old}").read() if old else ""
    os.makedirs(f"{b}/pear", exist_ok=True); o = []
    for n, t in ap:
        shutil.copy(f"docs/icons/{n}.png", f"{b}/pear/{n}-icon.png")
        for s in shots(n): shutil.copy(s, f"{b}/pear/")
    if len(ap) == 1: o += [img(f"pear/{ap[0][0]}-icon.png", 96, ap[0][1]), "", f"# {ap[0][1]}", "", d + "."]
    else: o += [f"# Pear Phone: {b}", "", d + "."]
    if f: o += ["", f"**Forked from [{f[0]}]({f[1]})** by {f[3]}, licence {f[2]}. Modified for Pear Phone in December 2026; the original README follows below."]
    if u: o += ["", "Uses: " + u + "."]
    o += ["", "## Screenshots" if len(ap) == 1 else "## Apps", "", "<table><tr>"]
    for n, t in ap:
        for k, s in enumerate(shots(n)):
            cap = f'<br>{img(f"pear/{n}-icon.png", 32, "")} <b>{t}</b>' if len(ap) > 1 else ""
            o.append(f'<td align="center">{img("pear/" + os.path.basename(s), 220, t + " screenshot")}{cap}</td>')
            if len(ap) > 1 and (n == ap[2][0]): o.append("</tr><tr>")
    o += ["</tr></table>", "", NOTE, "", f"Overview of all apps: {REPO}", ""]
    if text: o += ["---", "", text]
    open(f"{b}/{old or 'README.md'}", "w").write("\n".join(o))
main() if len(sys.argv) < 2 else branch(sys.argv[1])
