#!/usr/bin/env python3
"""对 values/strings*.xml 与 values-en/strings*.xml 做文案质量审计，输出 TSV 报告。"""
from __future__ import annotations

import argparse
import os
import re
import sys

sys.path.insert(0, os.path.dirname(__file__))
import check_resources as cr  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
DEFAULT_REPORT = os.path.join(ROOT, "build", "i18n", "copy-audit.tsv")

LLM_MARKERS = [
    "建议", "请注意", "即可", "请先", "请确保", "避免", "以免", "如需",
    "您可以", "将会", "需要注意的是", "总的来说", "实际上", "通常", "尽可能",
]

CJK_RE = re.compile(r"[\u3400-\u9fff]")


def han_count(text: str) -> int:
    """统计中文汉字数量（去掉格式占位符）。"""
    stripped = re.sub(r"%\d+\$[sd]|%[sd]", "", text)
    return len(CJK_RE.findall(stripped))


def audit_entries(
    base: dict[str, cr.StringEntry],
    en: dict[str, cr.StringEntry],
) -> list[tuple[str, str, str, str]]:
    """返回 [(key, rule, zh, detail), ...]。"""
    findings: list[tuple[str, str, str, str]] = []
    zh_to_keys: dict[str, list[str]] = {}

    for key, entry in base.items():
        if entry.kind != "string" or not entry.translatable:
            continue
        zh = entry.value.strip()
        zh_to_keys.setdefault(zh, []).append(key)

        count = han_count(zh)
        if key.endswith("_title") and count > 8:
            findings.append((key, "title_too_long", zh, f"汉字数 {count} > 8"))
        if key.endswith(("_action", "_confirm", "_cancel")) and count > 4:
            findings.append((key, "action_too_long", zh, f"汉字数 {count} > 4"))
        if key.endswith("_summary") and count > 30:
            findings.append((key, "summary_too_long", zh, f"汉字数 {count} > 30"))
        if key.endswith("_summary") and (zh.count("；") >= 2 or zh.count("。") >= 3):
            findings.append((key, "summary_too_many_clauses", zh, "分号>=2 或句号>=3"))

        for marker in LLM_MARKERS:
            if marker in zh:
                findings.append((key, "llm_marker", zh, f"包含「{marker}」"))
        if "您" in zh:
            findings.append((key, "polite_pronoun", zh, "包含「您」，应统一为「你」或省略主语"))

        if key in en:
            en_val = en[key].value.strip()
            if en_val == zh and CJK_RE.search(zh):
                findings.append((key, "en_equals_zh", zh, f"en={en_val}"))
            elif CJK_RE.search(en_val) and key not in cr.EN_ALLOW_CJK_KEYS:
                findings.append((key, "en_contains_cjk", zh, f"en={en_val}"))
            if entry.formatted:
                b_ph = cr.extract_placeholders(entry.value)
                e_ph = cr.extract_placeholders(en[key].value)
                if b_ph != e_ph:
                    findings.append((key, "placeholder_mismatch", zh, f"{b_ph} vs {e_ph}"))

    for zh, keys in zh_to_keys.items():
        if len(keys) > 1 and CJK_RE.search(zh):
            findings.append((",".join(keys), "duplicate_zh", zh, f"被 {len(keys)} 个 key 共用"))

    return findings


def main() -> int:
    ap = argparse.ArgumentParser(description="生成 CyIME 文案审计报告")
    ap.add_argument("--res-dir", default=cr.RES_DIR, help="Android res 目录")
    ap.add_argument("--report", default=DEFAULT_REPORT, help="输出 TSV 报告路径")
    ap.add_argument("--strict", action="store_true", help="发现问题时返回非零退出码")
    args = ap.parse_args()

    base, _ = cr.load_locale(os.path.join(args.res_dir, "values"))
    en, _ = cr.load_locale(os.path.join(args.res_dir, "values-en"))
    findings = audit_entries(base, en)

    os.makedirs(os.path.dirname(os.path.abspath(args.report)), exist_ok=True)
    with open(args.report, "w", encoding="utf-8") as fh:
        fh.write("key\trule\tzh\tdetail\n")
        for key, rule, zh, detail in findings:
            clean_zh = zh.replace("\t", " ").replace("\n", "\\n")
            fh.write(f"{key}\t{rule}\t{clean_zh}\t{detail}\n")

    print(f"文案审计完成：共 {len(findings)} 条提示，报告已写入 {os.path.relpath(args.report, ROOT)}")
    return 1 if (args.strict and findings) else 0


if __name__ == "__main__":
    sys.exit(main())
