#!/bin/bash
# ./sync.sh [-p] [branch...]  copy each app's source from ../Pear* into its branch folder, commit; -p pushes. Prints OK or the problem.
cd "$(dirname "$0")" || exit 1
declare -A SRC; while IFS=$'\t' read -r n d _; do [[ $n = \#* ]] || SRC[$n]=$d; done <apps.tsv; cp ../icons/*.png docs/icons/
P=; [ "$1" = -p ] && { P=1; shift; }
for b in "${@:-${!SRC[@]}}"; do for b in $b; do
 s=../${SRC[$b]}; [ -d "$s" ] || { echo "$b: no source"; exit 1; }
 [ -d "$b" ] || { if git show-ref -q "refs/heads/$b"; then git worktree add -q "$b" "$b"; else git worktree add -q --orphan -b "$b" "$b"; fi || exit 1; }
 t=$(mktemp -d); git init -q "$t"
 git --git-dir="$t/.git" --work-tree="$s" -C "$s" -c core.quotepath=false ls-files -co --exclude-standard -- . 2>/dev/null >"$t/l"
 [ -s "$t/l" ] || { (cd "$s" && git --git-dir="$t/.git" --work-tree=. -c core.quotepath=false ls-files -co --exclude-standard) >"$t/l"; }
 # never published: notes, logs, test scripts with device ids, Apple's font, upstream CI
 grep -vE '(^|/)(CLAUDE|AGENTS|GEMINI_TASKS|APPS_SPEC)\.md$|^(AG_TASK|AGENTS_BRIEF|SPEC|TASK|REPORT|PEAR)\.md$|^(OC_STATUS|opencode\.json|b\.out)$|\.apk$|^tools/dialogs/|^b\.t(xt|mp)$|\.log$|^vmtest\.sh$|SanFrancisco.*\.ttf$|(^|/)assets/wallpapers/|^\.github/|^\.gitlab' "$t/l" >"$t/k"
 find "$b" -mindepth 1 -maxdepth 1 ! -name .git ! -name README.pear.md -exec rm -rf {} +
 rsync -a --files-from="$t/k" "$s/" "$b/" || exit 1; rm -rf "$t"
 [ -f "$b/b" ] && sed -i -E 's/S=\$\{S:-[0-9a-f]+\}/S=${S:-$(adb get-serialno)}/' "$b/b"
 [ "$b" = launcher ] && { sed -i -E 's/os\.environ\.get\("S", "[0-9a-f]+"\)/os.environ["S"]/' launcher/icons.py; sed -i -E 's/(office.tracker)[|a-z]*(" to "Productivity")/\1\2/' launcher/app/src/main/java/foundation/e/blisslauncher/features/launcher/AppLibrary.kt; }
 [ "$b" = phone ] && python3 -c 'import wave; w=wave.open("phone/app/src/main/res/raw/greeting.wav","wb"); w.setparams((1,2,22050,0,"NONE","")); w.writeframes(bytes(44100))'  # silent default greeting
 if [ "$b" = app-store ]; then r=$b/app/src/main # own name and icon in the public copy
  grep -rlE '"App Store"|>App Store<' $r/res $r/java | xargs -r sed -i -E 's/"App Store"/"Pear Store"/g; s/>App Store</>Pear Store</g'
  sed -i -E 's#<path android:strokeColor="\#FFFFFF".*#<path android:fillColor="\#FFFFFF" android:pathData="M38,44h32l3,30q0,3 -3,3h-32q-3,0 -3,-3z"/><path android:strokeColor="\#FFFFFF" android:strokeWidth="4" android:strokeLineCap="round" android:pathData="M46,50v-8a8,8 0,0 1,16 0v8"/>#' $r/res/drawable/ic_launcher_foreground.xml $r/res/drawable/ic_logo_alt.xml; fi
 [ "$b" = browser ] && sed -i 's/android:label="Safari"/android:label="Pear Browser"/' browser/app/src/main/AndroidManifest.xml
 python3 readme.py "$b" || exit 1
 if [ -f .private ]; then x=$(grep -rIliEf .private "$b" --exclude=.git | while read -r q; do r=${q#"$b"/}; [ -d "$s/.git" ] && git -C "$s" diff --quiet HEAD -- "$r" 2>/dev/null && git -C "$s" ls-files --error-unmatch "$r" >/dev/null 2>&1 || echo "$q"; done | head -3)
  [ -n "$x" ] && { echo "$b: private text in $x"; exit 1; }; fi
 git -C "$b" add -A -f . && { git -C "$b" diff --cached --quiet 2>/dev/null || git -C "$b" commit -qm "${M:-Update source}"; }
 [ -n "$P" ] && { git -C "$b" push -q -u origin "$b" 2>&1 | grep -iE 'error|reject|fatal' && exit 1; }
done; done; echo OK
