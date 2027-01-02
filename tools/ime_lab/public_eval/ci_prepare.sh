#!/bin/bash
# ci_prepare.sh REPO TOOLS WORK OUT.tar.zst：编 REPO 的主机版引擎，备好用户目录（多一个小鹤双拼、14 键小鹤双拼）、评测程序和用例，打成一包。
# REPO 是要量的版本，TOOLS 是带这套评测脚本的版本（量旧版本时两个不同）。
set -eu
repo=$(cd "$1" && pwd); tools=$(cd "$2" && pwd); work=$3; out=$4
mkdir -p "$work"
bash "$tools/tools/ime_lab/host_replay/cloud_setup.sh" "$repo" "$work" || { tail -40 "$work"/build.err; grep -h -A3 "error:" "$work"/hostcache/builds/*/build.log | tail -40; exit 1; }
rm -rf "$work/tpl4"; cp -a "$work/tpl" "$work/tpl4"; rm -rf "$work/tpl4/build"
sed -i 's/^    - schema: rime_ice$/    - schema: rime_ice\n    - schema: double_pinyin_flypy\n    - schema: double_pinyin_flypy_14jian/' "$work/tpl4/default.custom.yaml"
grep -q 'schema: double_pinyin_flypy_14jian' "$work/tpl4/default.custom.yaml"
python3 -I "$tools/tools/ime_lab/public_eval/layout_schema.py" "$work/tpl4"
# 九键小鹤双拼：App 生成的方案，照 REPO 里的 DoublePinyinScheme.kt 写。
python3 -I "$tools/tools/ime_lab/public_eval/t9_double_schema.py" "$repo" "$work/tpl4"
java=$tools/tools/ime_lab; J=$work/hostcache/dependencies/javac; mkdir -p "$work/evcls"
"$J" -d "$work/evcls" "$java/android_replay/RimeEngine.java" "$java/host_replay/T9MixedLearnProbe.java" "$java/public_eval/SentenceEvalProbe.java"
libs=$(python3 -c "import json; print(':'.join(json.load(open('$work/paths.json')).values()))")
LC_ALL=C.UTF-8 LD_LIBRARY_PATH="$libs" java -Dfile.encoding=UTF-8 -cp "$work/classes" SeedReplay "${libs%%:*}" "$work/tpl4" deploy > "$work/deploy4.log" 2>&1 || { tail -30 "$work/deploy4.log"; exit 1; }
pip install -q --break-system-packages pypinyin
mkdir -p "$work/sdist"
curl -fsSL --retry 5 -o "$work/sdist/convlab-3.0.1.tar.gz" https://files.pythonhosted.org/packages/source/c/convlab/convlab-3.0.1.tar.gz
python3 "$java/public_eval/build_set.py" "$work"/sdist/convlab-*.tar.gz "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_context_set.py" "$work"/sdist/convlab-*.tar.gz "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
mkdir -p "$work/dialogs"
for name in KdConv CrossWOZ; do [ -d "$work/dialogs/$name" ] || git clone -q --depth 1 "https://github.com/thu-coai/$name" "$work/dialogs/$name"; done
python3 "$java/public_eval/build_dialog_set.py" "$work/dialogs" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_shorthand_set.py" "$work/eval/dialog-cases.tsv" "$work/chinese/build/generated/chinese-assets/rime_ice/cn_dicts/base.dict.yaml" "$work/eval/shorthand-cases.tsv"
python3 "$java/public_eval/build_pronoun_set.py" "$work/dialogs" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
curl -fsSL --retry 5 -o "$work/sdist/snownlp-0.12.3.tar.gz" https://files.pythonhosted.org/packages/source/s/snownlp/snownlp-0.12.3.tar.gz
python3 "$java/public_eval/build_stream_set.py" "$work/dialogs" "$work/sdist/snownlp-0.12.3.tar.gz" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_shop_set.py" "$work/sdist/snownlp-0.12.3.tar.gz" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_formal_set.py" "$work/formal-text" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
[ -d "$work/CPED" ] || git clone -q --depth 1 https://github.com/scutcyr/CPED "$work/CPED"
python3 "$java/public_eval/build_opener_set.py" "$work/CPED" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_spoken_set.py" "$work/CPED" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
pip install -q --break-system-packages jieba
# 发出上一条消息以后，单打第一个词（build_first_word_dialog_set.py）。
python3 "$java/public_eval/build_first_word_dialog_set.py" "$work/dialogs" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval/message-cases.tsv" --most 12 --cped "$work/CPED" --both; rm -rf "$work/CPED"
# 数字后面接着打：公开对话里的，和自己写的日常量词（unit）、数字后面不是量词的说法（other）。
python3 -I "$java/public_eval/build_number_set.py" "$work/dialogs" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
tail -n +2 "$java/fixtures/after_number_units_20270102.tsv" >> "$work/eval/number-cases.tsv"
# 一段一段打（1–6 个字一段，光标前有字）。
python3 "$java/public_eval/build_piece_set.py" "$work/dialogs" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_start_set.py" "$work/dialogs" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_first_word_set.py" "$work"/sdist/convlab-*.tar.gz "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval/first-cases.tsv"
python3 -I "$java/public_eval/build_mark_set.py" "$work/eval/start-cases.tsv" "$work/eval/first-cases.tsv" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval/mark-cases.tsv"
python3 "$java/public_eval/build_particle_set.py" "$work/formal-text" "$work/eval/spoken-cases.tsv" "$work/eval/particle-cases.tsv"; rm -rf "$work/formal-text"
# 前面已经上屏，从「的、得、地」接着打（build_de_piece_set.py）。
python3 -I "$java/public_eval/build_de_piece_set.py" "$work/eval/particle-cases.tsv" "$work/eval/formal-cases.tsv" "$work/eval/de-piece-cases.tsv"
python3 -I "$java/public_eval/build_misread_set.py" "$tools/app/data/cyime_misread.tsv" "$work/eval/misread-cases.tsv" "$work/eval/cases.tsv" "$work/eval/spoken-cases.tsv"
python3 -I "$java/public_eval/build_erhua_set.py" "$work/eval/erhua-cases.tsv" "$work/eval/spoken-cases.tsv" "$work/eval/cases.tsv"
# 回头改句子中间的一个词（build_middle_set.py）。
python3 "$java/public_eval/build_middle_set.py" --sample "$work/eval/cases.tsv" "$work/eval/spoken-cases.tsv" "$work/eval/middle-sentences.tsv"
python3 "$java/public_eval/build_middle_set.py" "$work/eval/middle-sentences.tsv" "$work/eval/middle-cases.tsv" --all
python3 "$java/public_eval/build_nova_set.py" "$work/nova" "$work/eval"; rm -rf "$work/nova"
# 日常句子（Tatoeba，build_everyday_set.py）：别的几套调了一百多次，这一套谁都没用过，拿来看有没有调偏。
pip install -q --break-system-packages opencc-python-reimplemented
curl -fsSL --retry 5 -o "$work/sdist/cmn_sentences.tsv.bz2" https://downloads.tatoeba.org/exports/per_language/cmn/cmn_sentences.tsv.bz2
python3 "$java/public_eval/build_everyday_set.py" "$work/sdist/cmn_sentences.tsv.bz2" "$work/chinese/build/generated/chinese-assets/rime_ice" "$work/eval"
python3 "$java/public_eval/build_numeral_set.py" "$work/eval"
python3 "$java/public_eval/build_thing_set.py" "$work/eval"
python3 "$java/public_eval/build_newword_set.py" "$work/eval"
python3 "$java/public_eval/build_wechat_set.py" "$work/eval"
python3 "$java/public_eval/build_life_set.py" "$work/eval"
python3 "$java/public_eval/build_season_set.py" "$work/eval"
python3 "$java/public_eval/build_desk_set.py" "$work/eval"
python3 "$java/public_eval/build_campus_set.py" "$work/eval"
python3 "$java/public_eval/build_number_talk_set.py" "$work/eval"
python3 "$java/public_eval/build_counter_set.py" "$work/eval"
python3 "$java/public_eval/build_person_set.py" "$work/eval"
# 句子里夹着专门词：药名、病名、材料、地名（build_term_set.py）。
python3 "$java/public_eval/build_term_set.py" "$work/chinese/build/generated/chinese-assets/rime_ice/cn_dicts/base.dict.yaml" "$work/eval"
python3 "$java/names/build_titles.py" "$work/eval/title-cases.tsv"
cd "$work"
engine=$(python3 -c "import json,os; print(os.path.relpath(json.load(open('paths.json'))['engine']))")
tar -I 'zstd -3 -T0' -cf "$out" paths.json tpl4 models evcls eval "$engine" hostcache/dependencies/onnxruntime-*
ls -l "$out"
