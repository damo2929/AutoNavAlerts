#!/usr/bin/env python3
# Copyright 2026 Damien Dye
# SPDX-License-Identifier: Apache-2.0
"""
Are the md files true to the code? (AGENTS.md §3.4; owner, 2026-12-30.) Called by the local git hooks:

  tools/check-docs.py                 the files as they are on disk
  tools/check-docs.py --staged        the files as they would be committed (pre-commit)
  tools/check-docs.py --message FILE  a commit message for the staged files (commit-msg)

It refuses:
  1. a Kotlin source file that DESIGN.md §3 doesn't list, and one listed there that is gone;
  2. a name in `code marks` that is nowhere in the code (tools/docs-known-names.txt lists the ones that are right);
  3. a link to a file, or a § of DESIGN.md, that isn't there;
  4. a change to the app, the core or the tools whose commit message doesn't say, for every md file, whether it was
     updated or needed no change:

       Docs-updated: DESIGN, CHANGELOG
       Docs-unchanged: AGENTS, CHECKPOINT, INSTALLATION, ISSUES, MANUAL, PRIVACY, README, SETTINGS, TESTING

It can't tell whether the words are right: whoever commits reads the sections it lists.
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(subprocess.check_output(["git", "rev-parse", "--show-toplevel"], text=True).strip())
DOCS = {p.rsplit("/", 1)[-1][:-3]: p for p in (
    "AGENTS.md", "CHANGELOG.md", "CHECKPOINT.md", "DESIGN.md", "ISSUES.md", "README.md", "TESTING.md",
    "docs/INSTALLATION.md", "docs/MANUAL.md", "docs/PRIVACY.md", "docs/SETTINGS.md")}
# CHANGELOG is a history: names in it may be gone.
HISTORY = {"CHANGELOG"}
CODE = (".kt", ".kts", ".xml", ".sh", ".py", ".toml", ".yml", ".pro", ".properties", ".txt")
KNOWN = "tools/docs-known-names.txt"
CHANGES = ("app/src/", "core/src/", "tools/", "app/build.gradle.kts", "core/build.gradle.kts", "gradle/")


def git(*args):
    return subprocess.check_output(["git", "-C", str(ROOT), *args], text=True)


def problems(base):
    out = []
    files = [f for f in git("ls-files", "-co", "--exclude-standard").splitlines() if (base / f).is_file()]
    docs = {n: (base / p).read_text("utf-8") for n, p in DOCS.items() if (base / p).is_file()}
    out += [f"{p} is gone" for n, p in DOCS.items() if n not in docs]
    design = docs.get("DESIGN", "")

    # 1. DESIGN §3 against the source tree.
    s3 = re.search(r"^## 3\..*?(?=^## 4\.)", design, re.S | re.M)
    listed = set(re.findall(r"\b(\w+)\.kt\b", s3.group(0))) if s3 else set()
    source = {Path(f).stem: f for f in files if f.endswith(".kt") and re.match(r"(app|core)/src/(main|debug)/", f)}
    out += [f"DESIGN.md §3 doesn't list {f}" for n, f in sorted(source.items()) if n not in listed]
    tests = {Path(f).stem for f in files if f.endswith(".kt")}
    out += [f"DESIGN.md §3 lists {n}.kt, which is gone" for n in sorted(listed - tests)]

    # 2. Names nowhere in the code.
    words = set()
    for f in files:
        if f.endswith(CODE) and f != KNOWN:
            words |= set(re.findall(r"\w+", (base / f).read_text("utf-8", "ignore")))
            words.add(Path(f).stem)
    known = base / KNOWN
    fine = {l.split("#")[0].strip() for l in known.read_text("utf-8").splitlines()} if known.is_file() else set()
    for n, text in docs.items():
        if n in HISTORY:
            continue
        for i, l in enumerate(text.splitlines(), 1):
            for code in re.findall(r"`([^`]+)`", l):
                for w in re.findall(r"\b[A-Z][a-z0-9]+(?:[A-Z][A-Za-z0-9]*)+\b", code):
                    if w not in words and w not in fine:
                        out.append(f"{DOCS[n]}:{i} names `{w}`, which is nowhere in the code")

    # 3. Links and sections.
    heads = set(re.findall(r"^#{2,4} (\d+(?:\.\d+)*[a-z]?)\b", design, re.M))
    heads |= set(re.findall(r"^#{2,4} \d+(?:\.\d+)*[a-z]?, (\d+(?:\.\d+)*[a-z]?)", design, re.M))
    for n, text in docs.items():
        at = (base / DOCS[n]).parent
        for i, l in enumerate(text.splitlines(), 1):
            for link in re.findall(r"\]\(([^)#\s]+)", l):
                if not re.match(r"[a-z]+:", link) and not (at / link).exists():
                    out.append(f"{DOCS[n]}:{i} links to {link}, which isn't there")
            if n in HISTORY:
                continue
            refs = re.findall(r"DESIGN(?:\.md)?\)? §(\d+(?:\.\d+)*[a-z]?)", l) if n != "DESIGN" else \
                re.findall(r"(?<![A-Z] )(?<!\.md )(?<!\.md\) )§(\d+(?:\.\d+)*[a-z]?)", l)
            out += [f"{DOCS[n]}:{i} points at DESIGN.md §{r}, which isn't there" for r in refs if r not in heads]
    return out


def staged():
    with tempfile.TemporaryDirectory() as d:
        git("checkout-index", "-a", f"--prefix={d}/")
        return problems(Path(d))


def message(path):
    changed = [f for f in git("diff", "--cached", "--name-only").splitlines()]
    code = [f for f in changed if f.startswith(CHANGES)]
    if not code:
        return []
    text = Path(path).read_text("utf-8")

    def names(word):
        found = re.findall(rf"^{word}:(.*)$", text, re.M)
        return {x.strip().removesuffix(".md").upper() for x in ",".join(found).split(",") if x.strip()} - {"NONE"}
    updated, same = names("Docs-updated"), names("Docs-unchanged")
    really = {n for n, p in DOCS.items() if p in changed}
    out = [f"{n}: say whether it was updated or needs no change" for n in sorted(set(DOCS) - updated - same)]
    out += [f"{n}: said to be updated, but it isn't in this commit" for n in sorted(updated - really)]
    out += [f"{n}: said to need no change, but it is in this commit" for n in sorted(same & really)]
    out += [f"{n}: not one of the md files" for n in sorted((updated | same) - set(DOCS))]
    if out:
        out.append("The changed code, and where the md files name it:")
        for f in code:
            stem, where = Path(f).stem, []
            for n, p in DOCS.items():
                if n in HISTORY or not (ROOT / p).is_file():
                    continue
                head = "top"
                for l in (ROOT / p).read_text("utf-8").splitlines():
                    if l.startswith("#"):
                        head = l.lstrip("# ").split(" ")[0].rstrip(".")
                    elif re.search(rf"\b{re.escape(stem)}\b", l) and f"{n} {head}" not in where:
                        where.append(f"{n} {head}")
            out.append(f"  {f}: {', '.join(where) or 'named nowhere'}")
        out.append("End the message with a Docs-updated: and a Docs-unchanged: line (see tools/check-docs.py).")
    return out


if __name__ == "__main__":
    if sys.argv[1:2] == ["--message"]:
        found = message(sys.argv[2])
    elif sys.argv[1:] == ["--staged"]:
        found = staged()
    else:
        found = problems(ROOT)
    if found:
        print("The md files are not up to date with the code:", *found, sep="\n  ", file=sys.stderr)
        sys.exit(1)
