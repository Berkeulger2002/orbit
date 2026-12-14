#!/usr/bin/env python3
"""Orbit release candidate generator and command line tool."""

import argparse
from collections import Counter
from datetime import date
import json
import os
from pathlib import Path
import sys
import urllib.error
import urllib.request
from urllib.parse import urlparse

# Allow both `python3 generator/cli.py` and `from generator import cli`.
if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from generator.checks import check_candidate, parse_excluded_shapes, shape_key
from generator.fill import make_board
from generator.par import exact_par
from generator.release import attach_generation, generate, generate_days, level_payload
from generator.scramble import (choose_start, cyclic_shuffle, derived_seed,
                                letter_kinds, valid_start)
from generator.templates import (ALL_TEMPLATES, TEMPLATES, freeform_template,
                                 shape_valid, templates)
from generator.words import (board_words, load_approved_words, mongo_snapshot,
                             source_for_day)

def push_staging(paths, staging_url, token):
    host = urlparse(staging_url).hostname or ""
    if not host.startswith("staging.") and ".staging." not in host:
        raise ValueError("push yalnız staging alan adına izin verir")
    if not staging_url.startswith("https://") or not token:
        raise ValueError("HTTPS staging URL ve ORBIT_ADMIN_TOKEN gerekli")
    for path in paths:
        level = json.loads(path.read_text(encoding="utf-8"))
        check_candidate(level)
        generation = level["generation"]
        body = {key: level[key] for key in ("langCode", "schemaVersion", "templateId",
                "cols", "rows", "cells", "words", "solution", "start", "par", "budget")}
        kinds = letter_kinds(level["start"], level["solution"], level["words"])
        repeated = sum(count - 1 for count in Counter(level["solution"]).values())
        body.update(difficulty={"par": level["par"], "cells": len(level["cells"]),
                                "avgTier": generation["avgTier"],
                                "elsewhereAtStart": kinds["elsewhere"],
                                "repeatedLetters": repeated},
                    wordListVersion=generation["wordListVersion"], seed=generation["seed"],
                    generation={key: generation[key] for key in ("method", "generatorVersion",
                                "recentWordsExcluded", "generatedAt")})
        body["generation"]["targetDate"] = level["date"]
        request = urllib.request.Request(staging_url.rstrip("/") + "/api/admin/levels/standby",
                data=json.dumps(body, ensure_ascii=False).encode(), method="POST",
                headers={"Content-Type": "application/json", "X-Orbit-Admin-Token": token})
        with urllib.request.urlopen(request, timeout=20) as response:
            print(f"{path.name}: HTTP {response.status}")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    generate = sub.add_parser("generate")
    generate.add_argument("--from", dest="first_day", type=date.fromisoformat, required=True)
    generate.add_argument("--days", type=int, required=True)
    generate.add_argument("--output", type=Path, default=Path("generated"))
    generate.add_argument("--snapshot", type=Path)
    generate.add_argument("--variation", default="",
                          help="Aynı gün için farklı ama tekrar üretilebilir aday serisi")
    generate.add_argument("--exclude-shapes", default="[]",
                          help="Önceki serinin JSON hücre koordinatları")
    check = sub.add_parser("check")
    check.add_argument("files", type=Path, nargs="+")
    push = sub.add_parser("push")
    push.add_argument("files", type=Path, nargs="+")
    push.add_argument("--staging-url", required=True)
    args = parser.parse_args(argv)
    try:
        if args.command == "generate":
            if not 1 <= args.days <= 30:
                raise ValueError("days 1–30 arasında olmalı")
            snapshot = (json.loads(args.snapshot.read_text(encoding="utf-8"))
                        if args.snapshot else mongo_snapshot(
                            os.environ.get("ORBIT_MONGODB_URI"), args.first_day, args.days))
            for filename in generate_days(args.first_day, args.days, snapshot,
                                          args.output, args.variation,
                                          parse_excluded_shapes(args.exclude_shapes)):
                print(args.output / filename)
        elif args.command == "check":
            for path in args.files:
                level = json.loads(path.read_text(encoding="utf-8"))
                check_candidate(level)
                print(f"{path}: OK")
        else:
            push_staging(args.files, args.staging_url,
                         os.environ.get("ORBIT_ADMIN_TOKEN", ""))
    except (OSError, ValueError, RuntimeError, KeyError, IndexError,
            urllib.error.URLError) as error:
        parser.exit(1, f"Hata: {error}\n")

if __name__ == "__main__":
    main()
