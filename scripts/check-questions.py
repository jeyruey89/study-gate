#!/usr/bin/env python3
"""Checks questions/*.json with the same rules the app applies (QuestionBank.fromJson), plus a few more.

Usage: python scripts/check-questions.py        (run from anywhere; exits 1 if any problem is found)
"""
import json
import sys
from pathlib import Path

SUBJECTS = {"math", "chinese", "english", "malay", "science", "general", "geography"}
LANGS = ("zh", "en", "ms")
NEED = {"chinese": {"zh"}, "english": {"en"}, "malay": {"ms"}}   # other subjects: zh + en
BILINGUAL = {"zh", "en"}


def texts(o):
    return {k: v.strip() for k, v in o.items() if k in LANGS and isinstance(v, str) and v.strip()}


def check(q, where):
    errs = []
    for key in ("id", "subject", "age", "answer", "q", "options"):
        if key not in q:
            return [f"{where}: missing '{key}'"]
    if q["subject"] not in SUBJECTS:
        errs.append(f"{where}: unknown subject '{q['subject']}'")
    if not isinstance(q["answer"], int) or not 0 <= q["answer"] <= 3:
        errs.append(f"{where}: answer must be 0-3")
    opts = q["options"]
    if not isinstance(opts, list) or len(opts) != 4:
        return errs + [f"{where}: needs exactly 4 options"]
    tx = [texts(o) for o in opts]
    if len({json.dumps(t, sort_keys=True, ensure_ascii=False) for t in tx}) != 4:
        errs.append(f"{where}: the 4 options are not all different")
    need = NEED.get(q["subject"], BILINGUAL)
    for label, t in [("q", texts(q["q"]))] + [(f"option {i}", t) for i, t in enumerate(tx)]:
        if not need <= set(t):
            errs.append(f"{where}: {label} lacks {sorted(need - set(t))}")
        if any(len(v) > 160 for v in t.values()):
            errs.append(f"{where}: {label} is longer than 160 characters")
    return errs


def main():
    root = Path(__file__).resolve().parent.parent / "questions"
    files = sorted(root.glob("*.json"))
    if not files:
        print("no question files found in", root)
        return 1
    errors, ids, count = [], {}, 0
    for f in files:
        try:
            data = json.loads(f.read_text(encoding="utf-8"))
        except ValueError as e:
            errors.append(f"{f.name}: not valid JSON ({e})")
            continue
        for i, q in enumerate(data):
            count += 1
            where = f"{f.name}[{i}] {q.get('id', '?')}"
            errors += check(q, where)
            qid = q.get("id")
            if qid in ids:
                errors.append(f"{where}: duplicate id (also in {ids[qid]})")
            ids[qid] = f.name
    for e in errors:
        print("ERROR", e)
    print(f"{count} questions in {len(files)} files, {len(errors)} problems")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
