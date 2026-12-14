#!/usr/bin/env python3
"""校验 Android strings*.xml 资源的一致性、命名规范与占位符匹配。"""
from __future__ import annotations

import argparse
import os
import re
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RES_DIR = os.path.join(ROOT, "app", "src", "main", "res")

KEY_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")
MAX_KEY_LEN = 80
CJK_RE = re.compile(r"[\u3400-\u9fff]")
# 允许在英文资源中保留特定非英文字符的 key（如语言切换入口刻意带“语言 / 繁體中文 / 日本語”）；
# 拼音纠错 / 模糊音示例演示的是中文输入结果，英文界面保留中文词（shenem → 什么）
EN_ALLOW_CJK_KEYS = {"settings_app_language", "settings_app_language_note",
                     "settings_layout_typo_transposition_note", "settings_layout_typo_extra_note",
                     "settings_layout_typo_omission_note",
                     # 笔画符号本身就是字形名称（一丨丿丶乛），英文界面照常显示
                     "settings_layout_stroke_glyph_title", "settings_layout_stroke_glyph_summary"}
EN_ALLOW_CJK_SUFFIXES = ("_example",)


def en_allows_cjk(key: str) -> bool:
    return key in EN_ALLOW_CJK_KEYS or key.endswith(EN_ALLOW_CJK_SUFFIXES)
# 匹配 printf 占位符（跳过 %% 转义）
FMT_RE = re.compile(r"(?<!%)%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z])")


@dataclass
class StringEntry:
    key: str
    kind: str  # string | plurals | string-array
    file: str
    translatable: bool
    formatted: bool
    value: str  # string 文本或代表文本
    items: dict[str, str]  # plurals: quantity -> text; array: str(idx) -> text


def extract_text(elem: ET.Element) -> str:
    """递归提取节点文本（兼容 <xliff:g> 等内联标签）。"""
    parts: list[str] = []
    if elem.text:
        parts.append(elem.text)
    for child in elem:
        parts.append(extract_text(child))
        if child.tail:
            parts.append(child.tail)
    return "".join(parts)


def extract_placeholders(text: str) -> list[tuple[int, str]]:
    """提取格式占位符并按位置排序，返回 [(pos, type), ...]。"""
    seq = 0
    out: list[tuple[int, str]] = []
    # 先去掉 %% 避免误判
    cleaned = text.replace("%%", "")
    for m in FMT_RE.finditer(cleaned):
        pos_str, conv = m.group(1), m.group(2)
        if pos_str is not None:
            pos = int(pos_str)
        else:
            seq += 1
            pos = seq
        out.append((pos, conv))
    return sorted(out)


def load_locale(locale_dir: str) -> tuple[dict[str, StringEntry], list[str]]:
    """读取指定 locale 目录下的所有 strings*.xml。"""
    entries: dict[str, StringEntry] = {}
    errors: list[str] = []
    if not os.path.isdir(locale_dir):
        return entries, [f"缺少目录: {os.path.relpath(locale_dir, ROOT)}"]

    for name in sorted(os.listdir(locale_dir)):
        if not (name.startswith("strings") and name.endswith(".xml")):
            continue
        path = os.path.join(locale_dir, name)
        rel = os.path.relpath(path, ROOT)
        try:
            tree = ET.parse(path)
        except ET.ParseError as exc:
            errors.append(f"XML 解析失败 {rel}: {exc}")
            continue
        root = tree.getroot()
        for child in root:
            if child.tag not in ("string", "plurals", "string-array"):
                continue
            key = child.attrib.get("name", "")
            if not key:
                errors.append(f"{rel}: 存在缺少 name 属性的 <{child.tag}>")
                continue
            if not KEY_PATTERN.match(key):
                errors.append(f"{rel}: key 命名不合法（仅限小写字母/数字/下划线）: {key}")
            if len(key) > MAX_KEY_LEN:
                errors.append(f"{rel}: key 过长（>{MAX_KEY_LEN}）: {key}")
            if key in entries:
                errors.append(f"{rel}: key 重复定义: {key}（此前在 {entries[key].file}）")
                continue
            translatable = child.attrib.get("translatable", "true").lower() != "false"
            formatted = child.attrib.get("formatted", "true").lower() != "false"
            if child.tag == "string":
                val = extract_text(child)
                entries[key] = StringEntry(key, "string", rel, translatable, formatted, val, {})
            elif child.tag == "plurals":
                items: dict[str, str] = {}
                for item in child.findall("item"):
                    qty = item.attrib.get("quantity", "")
                    items[qty] = extract_text(item)
                rep = items.get("other") or next(iter(items.values()), "")
                entries[key] = StringEntry(key, "plurals", rel, translatable, formatted, rep, items)
            else:
                items = {}
                for idx, item in enumerate(child.findall("item")):
                    items[str(idx)] = extract_text(item)
                entries[key] = StringEntry(key, "string-array", rel, translatable, formatted, "", items)
    return entries, errors


def check_parity(
    base: dict[str, StringEntry],
    other: dict[str, StringEntry],
    locale_name: str,
    require_complete: bool,
) -> list[str]:
    """检查目标语言与默认语言资源的一致性。"""
    errors: list[str] = []
    if require_complete:
        for key, entry in base.items():
            if not entry.translatable:
                continue
            if key not in other:
                errors.append(f"[{locale_name}] 缺少 key: {key}（来源 {entry.file}）")
    for key, o_entry in other.items():
        if key not in base:
            errors.append(f"[{locale_name}] 存在默认资源中没有的孤立 key: {key}（{o_entry.file}）")
            continue
        b_entry = base[key]
        if not b_entry.translatable:
            errors.append(f"[{locale_name}] 不应翻译 translatable=false 的 key: {key}（{o_entry.file}）")
            continue
        if b_entry.kind != o_entry.kind:
            errors.append(f"[{locale_name}] 类型不一致 {key}: {b_entry.kind} vs {o_entry.kind}")
            continue
        if b_entry.kind == "string":
            if require_complete and not o_entry.value.strip():
                errors.append(f"[{locale_name}] 空译文: {key}")
            if require_complete and CJK_RE.search(o_entry.value) and locale_name == "values-en":
                if not en_allows_cjk(key):
                    errors.append(f"[{locale_name}] 英文译文包含中文字符: {key} -> {o_entry.value}")
            if b_entry.formatted:
                b_ph = extract_placeholders(b_entry.value)
                o_ph = extract_placeholders(o_entry.value)
                if b_ph != o_ph:
                    errors.append(f"[{locale_name}] 占位符不一致 {key}: 默认 {b_ph} vs {o_ph}")
        elif b_entry.kind == "plurals":
            if require_complete and "other" not in o_entry.items:
                errors.append(f"[{locale_name}] plurals 缺少 other 项: {key}")
            if b_entry.formatted:
                b_ph = extract_placeholders(b_entry.value)
                for qty, text in o_entry.items.items():
                    o_ph = extract_placeholders(text)
                    if b_ph != o_ph:
                        errors.append(f"[{locale_name}] plurals[{qty}] 占位符不一致 {key}: 默认 {b_ph} vs {o_ph}")
        elif b_entry.kind == "string-array":
            if len(b_entry.items) != len(o_entry.items):
                errors.append(
                    f"[{locale_name}] string-array 长度不一致 {key}: {len(b_entry.items)} vs {len(o_entry.items)}"
                )
    return errors


def main() -> int:
    ap = argparse.ArgumentParser(description="检查 Android strings*.xml 资源完整性与一致性")
    ap.add_argument("--res-dir", default=RES_DIR, help="Android res 目录路径")
    args = ap.parse_args()

    errors: list[str] = []
    base, base_errs = load_locale(os.path.join(args.res_dir, "values"))
    errors.extend(base_errs)

    en_entries, en_errs = load_locale(os.path.join(args.res_dir, "values-en"))
    errors.extend(en_errs)
    errors.extend(check_parity(base, en_entries, "values-en", require_complete=True))

    for partial_locale in ("values-ja", "values-b+zh+Hant"):
        p_dir = os.path.join(args.res_dir, partial_locale)
        if os.path.isdir(p_dir):
            p_entries, p_errs = load_locale(p_dir)
            errors.extend(p_errs)
            errors.extend(check_parity(base, p_entries, partial_locale, require_complete=False))

    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        print(f"资源检查失败：共 {len(errors)} 个问题。", file=sys.stderr)
        return 1

    print(
        f"资源检查通过：values={len(base)} 条, values-en={len(en_entries)} 条"
        f"（translatable={sum(1 for e in base.values() if e.translatable)}）。"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
