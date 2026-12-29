#!/bin/bash
# write.sh WORK [KOTLINC]：把 App 生成的其他双拼方案写进 WORK/tpl4（public_eval/README.md「怎么跑」备好的用户目录）、加进方案列表并部署，
# 编码表写到 WORK/eval/codes.tsv。以前整句评测里双拼只有小鹤，自然码、微软、乱序十七从来没量过（2026-12-28）。
# KOTLINC：Kotlin 编译器，没有就从 https://github.com/JetBrains/kotlin/releases 下 kotlin-compiler-2.2.20.zip。
set -eu
work=$(cd "$1" && pwd); kotlinc=${2:-kotlinc}; here=$(cd "$(dirname "$0")" && pwd); repo=$(cd "$here/../../.." && pwd)
mkdir -p "$work/eval"
"$kotlinc" "$here" "$repo/app/src/main/java/com/kingzcheung/xime/settings/DoublePinyinScheme.kt" -include-runtime -d "$work/double.jar" 2>"$work/double.log" || { cat "$work/double.log"; exit 1; }
rm -rf "$work/tpl4/build"
for id in $(java -cp "$work/double.jar" com.kingzcheung.xime.settings.MainKt "$work/tpl4" "$work/eval/codes.tsv"); do
  for name in "$id" "${id}_14jian"; do
    [ -f "$work/tpl4/$name.schema.yaml" ] || continue
    grep -q "schema: $name$" "$work/tpl4/default.custom.yaml" || sed -i "s/^    - schema: rime_ice$/&\n    - schema: $name/" "$work/tpl4/default.custom.yaml"
  done
done
libs=$(python3 -c "import json; print(':'.join(json.load(open('$work/paths.json')).values()))")
LC_ALL=C.UTF-8 LD_LIBRARY_PATH="$libs" java -Dfile.encoding=UTF-8 -cp "$work/classes" SeedReplay "${libs%%:*}" "$work/tpl4" deploy > "$work/deploy4.log" 2>&1 || { tail -20 "$work/deploy4.log"; exit 1; }
