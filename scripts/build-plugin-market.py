"""Regenerate the optional CyIME catalog and its versioned XIPKs (requires PyYAML).

插件改了（plugins/<名>/ 里的 manifest.yaml 升版本号）以后跑一遍，把新包和 store/plugins/index.yaml 一起提交：
安装包和商店带的都是这里的包，不跑的话用户拿到的一直是旧版（1.16.8～1.16.14 的翻译就是这样，#1352）。
没升版本号却改了内容会报错；旧版本留在目录里，还能下载。`--check` 只查不写，PluginPackagesCurrentTest 也会查。
"""
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo
import hashlib
import io
import sys
import yaml

ROOT = Path(__file__).resolve().parents[1]
STORE = ROOT / "store/plugins"
PUBLIC = "https://raw.githubusercontent.com/Cyletix/CyIME/main/store/plugins/packages"
# 语言不是插件（12-14）：日语在「语言与方案」开关，词库在模型目录，见 settings/LanguagePacks.kt。
PLUGINS = ("ai-reply", "ai-rewrite", "translate", "caption", "transcribe")


# 宿主自带的 Lua 模块。安卓 1.16.12 起内置，有它就不看包里的；电脑版的插件宿主只认包里的 libs/，
# 不带的话 AI 回复装到电脑上一打开就报「包里没有模块」。所以用到的一起放进包。
SHARED = {"cyime_ai": ROOT / "plugin-core/src/main/resources/com/kingzcheung/xime/plugin/core/builtin/cyime_ai.lua"}


def sources(name):
    """包里的路径 → 文件。"""
    source = ROOT / "plugins" / name
    files = {f.relative_to(source).as_posix(): f for f in source.rglob("*") if f.is_file() and not f.name.startswith(".")}
    script = (source / "main.lua").read_text(encoding="utf-8")
    for module, file in SHARED.items():
        if f'require("{module}")' in script:
            files[f"libs/{module}.lua"] = file
    return dict(sorted(files.items()))


def archive(name):
    """源码打成的 xipk：条目时间、权限固定，同样的源码每次打出来的内容一样。"""
    out = io.BytesIO()
    with ZipFile(out, "w") as zipped:
        for path, file in sources(name).items():
            entry = ZipInfo(path)
            entry.create_system = 3
            data = file.read_bytes()
            if file.suffix in {".lua", ".yaml"}:
                data = data.replace(b"\r\n", b"\n")
            zipped.writestr(entry, data, compress_type=ZIP_DEFLATED)
    return out.getvalue()


def contents(data):
    """解开比，不比压缩后的字节：不同的 zlib 压出来不一样长。"""
    with ZipFile(io.BytesIO(data)) as zipped:
        return {i.filename: zipped.read(i) for i in zipped.infolist() if not i.is_dir()}


def package(name, previous, check):
    manifest = yaml.safe_load((ROOT / "plugins" / name / "manifest.yaml").read_text(encoding="utf-8"))
    version = str(manifest["version"])
    path = STORE / "packages" / f"{name}-{version}.xipk"
    built = archive(name)
    if path.is_file():
        # 已经发出去的包不改：用户手机上装的、目录里的校验值都对着它
        if contents(path.read_bytes()) != contents(built):
            raise SystemExit(f"{name} {version} 已经有包，但源码又改过：先升 manifest.yaml 里的 version")
    elif check:
        raise SystemExit(f"{name} {version} 还没打包：跑一遍 python3 scripts/build-plugin-market.py")
    else:
        path.write_bytes(built)
    entry = {"version": version, "downloadUrl": [{
        "url": f"{PUBLIC}/{path.name}", "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
    }]}
    older = [v for v in previous.get(manifest["id"], []) if str(v["version"]) != version]
    return {
        "id": manifest["id"], "name": manifest["name"], "description": manifest["description"],
        "pluginType": manifest["type"], "appVersion": ">=" + manifest["minHostVersion"],
        "currentVersion": version, "versions": [entry] + older,
    }


def main(check):
    index = STORE / "index.yaml"
    old = index.read_text(encoding="utf-8") if index.is_file() else ""
    previous = {p["id"]: p["versions"] for p in (yaml.safe_load(old) or {}).get("plugins", [])}
    (STORE / "packages").mkdir(parents=True, exist_ok=True)
    catalog = {"index_version": 1, "plugins": [package(name, previous, check) for name in PLUGINS]}
    text = yaml.safe_dump(catalog, allow_unicode=True, sort_keys=False, width=4096)
    if check:
        if yaml.safe_load(old) != catalog:
            raise SystemExit("store/plugins/index.yaml 和插件对不上：跑一遍 python3 scripts/build-plugin-market.py")
        return
    index.write_text(text, encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main(check="--check" in sys.argv[1:])
