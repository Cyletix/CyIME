#!/bin/bash
# cloud_setup.sh REPO WORK
# Builds the Linux host engine and a deployed-ready rime_ice user directory in WORK, on a plain cloud container
# (no Android SDK, no device). About 20 minutes the first time. Prints the paths to use at the end.
#   REPO: a CyIME checkout (submodules are fetched here). WORK: scratch directory outside the repo.
# Needs: python3, java 17+ (javac module), git, curl, unzip, a C++ toolchain; network to github.com, pypi, api.nuget.org.
set -eu
repo=$(cd "$1" && pwd); mkdir -p "$2"; work=$(cd "$2" && pwd)
cache=$work/hostcache
cd "$repo"
git submodule update --init --recursive --depth 1 >/dev/null

# 1. onnxruntime headers (gitignored in the repo; github.com/microsoft is blocked in some sandboxes): nuget package.
inc=app/src/main/jni/onnxruntime/include
if [ ! -f "$inc/onnxruntime_c_api.h" ]; then
  tmp=$(mktemp -d)
  curl -sSL -o "$tmp/ort.nupkg" https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/1.28.0/microsoft.ml.onnxruntime.1.28.0.nupkg
  (cd "$tmp" && unzip -q -o ort.nupkg 'build/native/include/*')
  mkdir -p "$inc"; cp "$tmp"/build/native/include/* "$inc/"; rm -rf "$tmp"
fi

# 2. Host engine. The first configure downloads boost; its headers are then put on CPATH (the build needs them all).
build() { python3 -I tools/ime_lab/host_replay/build_host.py --repo "$repo" --cache "$cache" > "$work/build.json" 2> "$work/build.err"; }
if ! build; then
  boost=$(ls -d "$cache"/sources/*/boost | head -1)
  CPATH=$(ls -d "$boost"/libs/*/include "$boost"/libs/numeric/*/include 2>/dev/null | tr '\n' ':') build
fi
lib=$(python3 -c "import json,sys;print(json.loads(open('$work/build.json').read().strip().splitlines()[-1])['library_dir'])")
ort=$(ls -d "$cache"/dependencies/onnxruntime-*/onnxruntime/capi | head -1)

# 3. Chinese dictionaries (rime-ice): codeload.github.com is blocked in some sandboxes, git is not. The zip made by
#    git archive has another checksum, so a temporary copy of the Gradle task gets that checksum (the repo is not changed).
chg=$work/chinese; rm -rf "$chg"; mkdir -p "$chg/.gradle/chinese-data"
rev=$(sed -n 's/^val chineseRevision = "\(.*\)"/\1/p' app/build-logic/tasks-chinese.gradle.kts)
want=$(sed -n 's/^val chineseArchiveSha = "\(.*\)"/\1/p' app/build-logic/tasks-chinese.gradle.kts)
git_tmp=$(mktemp -d); (cd "$git_tmp" && git init -q && git fetch -q --depth 1 https://github.com/iDvel/rime-ice "$rev" &&
  git archive --format=zip --prefix="rime-ice-$rev/" -o "$chg/.gradle/chinese-data/$rev.zip" FETCH_HEAD); rm -rf "$git_tmp"
got=$(sha256sum "$chg/.gradle/chinese-data/$rev.zip" | cut -d' ' -f1)
ln -s "$repo/app/src" "$chg/src"; ln -s "$repo/app/data" "$chg/data"; cp -r "$repo/app/build-logic" "$chg/build-logic"
sed -i "s/$want/$got/" "$chg/build-logic/tasks-chinese.gradle.kts"
echo 'rootProject.name="chinese"' > "$chg/settings.gradle.kts"; echo 'apply(from = "build-logic/tasks-chinese.gradle.kts")' > "$chg/build.gradle.kts"
(cd "$chg" && ${GRADLE:-gradle} -q --no-daemon prepareChineseDictionaries)

# 4. Sentence models from the models release (gh release download goes through GraphQL, which may be refused).
mkdir -p "$work/models"
for f in t9_ngram-model-v10d-p1e-08.c3.lm t9_rerank-dr5-pro.onnx; do
  [ -s "$work/models/$f" ] || curl -sSL -o "$work/models/$f" "https://github.com/Cyletix/CyIME/releases/download/models/$f"
done

# 5. User directory template (deployed by the first probe run) and probe classes.
python3 -I tools/ime_lab/touch_sim/mk_tpl.py "$repo" "$chg/build/generated/chinese-assets/rime_ice" "$work/models" "$work/tpl"
mkdir -p "$work/classes"
"$cache/dependencies/javac" -d "$work/classes" tools/ime_lab/android_replay/RimeEngine.java tools/ime_lab/host_replay/TouchProbe.java
echo "LIBDIR=$lib:$ort"
echo "TEMPLATE=$work/tpl"
echo "PROBE_CLASSES=$work/classes"
