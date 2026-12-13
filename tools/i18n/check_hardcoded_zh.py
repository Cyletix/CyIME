#!/usr/bin/env python3
"""检查已迁移的 Kotlin 文件是否新增了用户可见的中文字面量。"""
from __future__ import annotations

import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(__file__))
import extract_ui_strings as extractor  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
DEFAULT_LIST = os.path.join(os.path.dirname(__file__), "migrated_files.txt")

EXTRA_SKIP_RE = re.compile(
    r"(?:\btestTag\s*\([^)]*$|//\s*i18n-allow\b|SettingsAnchors\.|\bLog\.[vdiwe]\b)"
)


def load_migrated_files(list_path: str) -> list[str]:
    """读取已迁移文件白名单。"""
    files: list[str] = []
    if not os.path.exists(list_path):
        return files
    with open(list_path, encoding="utf-8") as fh:
        for raw in fh:
            line = raw.strip()
            if not line or line.startswith("#"):
                continue
            files.append(line)
    return files


def check_file(rel_path: str) -> list[str]:
    """扫描单个已迁移文件，返回违规描述列表。"""
    abs_path = os.path.join(ROOT, rel_path)
    if not os.path.exists(abs_path):
        return [f"{rel_path}: 文件不存在"]
    with open(abs_path, encoding="utf-8") as fh:
        src = fh.read()
    lines = src.splitlines()
    violations: list[str] = []
    seen_spans: set[tuple[int, int]] = set()
    for lit in extractor.join_concat(src, extractor.scan(src)):
        if (lit.start, lit.end) in seen_spans:
            continue
        seen_spans.add((lit.start, lit.end))
        if not extractor.shown(abs_path, src, lit):
            continue
        line_text = lines[lit.line - 1] if 0 < lit.line <= len(lines) else ""
        if "// i18n-allow" in line_text or EXTRA_SKIP_RE.search(line_text[: line_text.find('"') + 1] if '"' in line_text else line_text):
            continue
        violations.append(f"{rel_path}:{lit.line}\t{extractor.esc(lit.value)}")
    return violations


def main() -> int:
    ap = argparse.ArgumentParser(description="检查已迁移文件是否存在硬编码中文字面量")
    ap.add_argument("--list", default=DEFAULT_LIST, help="migrated_files.txt 路径")
    args = ap.parse_args()

    files = load_migrated_files(args.list)
    if not files:
        print("migrated_files.txt 为空，跳过硬编码中文检查。")
        return 0

    all_violations: list[str] = []
    for rel_path in files:
        all_violations.extend(check_file(rel_path))

    if all_violations:
        for item in all_violations:
            print(f"ERROR: {item}", file=sys.stderr)
        print(f"硬编码中文检查失败：共 {len(all_violations)} 处。", file=sys.stderr)
        return 1

    print(f"硬编码中文检查通过：已扫描 {len(files)} 个已迁移文件。")
    return 0


if __name__ == "__main__":
    sys.exit(main())
