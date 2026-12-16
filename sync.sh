#!/bin/bash
# ./sync.sh [-p] [branch...]  copy each app's source from ../Pear* into its branch folder, commit; -p pushes. Prints OK or the problem.
cd "$(dirname "$0")" || exit 1
declare -A SRC=([launcher]=PearLauncher [phone]=PearPhone [messages]=PearMessages [settings]=PearSettings [camera]=PearCamera
 [journal]=PearJournal [utilities]=PearApps [app-store]=PearStore [keyboard]=PearKeyboard)
P=; [ "$1" = -p ] && { P=1; shift; }
for b in "${@:-${!SRC[@]}}"; do for b in $b; do
 s=../${SRC[$b]}; [ -d "$s" ] || { echo "$b: no source"; exit 1; }
 [ -d "$b" ] || { if git show-ref -q "refs/heads/$b"; then git worktree add -q "$b" "$b"; else git worktree add -q --orphan -b "$b" "$b"; fi || exit 1; }
 t=$(mktemp -d); git init -q "$t"
 git --git-dir="$t/.git" --work-tree="$s" -C "$s" ls-files -co --exclude-standard -- . 2>/dev/null >"$t/l"
 [ -s "$t/l" ] || { (cd "$s" && git --git-dir="$t/.git" --work-tree=. ls-files -co --exclude-standard) >"$t/l"; }
 # never published: notes, logs, test scripts with device ids, Apple's font, upstream CI
 grep -vE '(^|/)(CLAUDE|GEMINI_TASKS|APPS_SPEC)\.md$|^b\.t(xt|mp)$|\.log$|^vmtest\.sh$|SanFrancisco.*\.ttf$|^\.github/|^\.gitlab' "$t/l" >"$t/k"
 find "$b" -mindepth 1 -maxdepth 1 ! -name .git ! -name README.pear.md -exec rm -rf {} +
 rsync -a --files-from="$t/k" "$s/" "$b/" || exit 1; rm -rf "$t"
 [ -f "$b/b" ] && sed -i -E 's/S=\$\{S:-[0-9a-f]+\}/S=${S:-$(adb get-serialno)}/' "$b/b"
 [ "$b" = launcher ] && { sed -i -E 's/os\.environ\.get\("S", "[0-9a-f]+"\)/os.environ["S"]/' launcher/icons.py; sed -i -E 's/(office.tracker)[|a-z]*(" to "Productivity")/\1\2/' launcher/app/src/main/java/foundation/e/blisslauncher/features/launcher/AppLibrary.kt; }
 [ "$b" = phone ] && python3 -c 'import wave; w=wave.open("phone/app/src/main/res/raw/greeting.wav","wb"); w.setparams((1,2,22050,0,"NONE","")); w.writeframes(bytes(44100))'  # silent default greeting
 [ -f .private ] && x=$(grep -rIliEf .private "$b" --exclude=.git | head -3) && [ -n "$x" ] && { echo "$b: private text in $x"; exit 1; }
 git -C "$b" add -A -f . && { git -C "$b" diff --cached --quiet 2>/dev/null || git -C "$b" commit -qm "${M:-Update source}"; }
 [ -n "$P" ] && { git -C "$b" push -q -u origin "$b" 2>&1 | grep -iE 'error|reject|fatal' && exit 1; }
done; done; echo OK
