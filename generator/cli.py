#!/usr/bin/env python3
"""Standalone Orbit candidate tool. The backend never starts this process."""

import argparse
from collections import Counter
import hashlib
import json
import os
import subprocess
import sys
import urllib.request
import urllib.error
from datetime import date, timedelta, datetime, timezone
from pathlib import Path
from urllib.parse import urlparse

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import orbit_level_demo as engine


def mongo_snapshot(container, database, first_day, days):
    if not database.replace("_", "").isalnum():
        raise ValueError("database yalnızca harf, sayı ve alt çizgi içermeli")
    since = (first_day - timedelta(days=59)).isoformat()
    until = (first_day + timedelta(days=days)).isoformat()
    script = """
const words = db.getCollection('words').find({langCode:'tr',status:'ok',
  length:{$gte:3,$lte:6}}, {word:1,tier:1,status:1,_id:0}).toArray();
const levels = db.getCollection('levels').find({langCode:'tr',
  date:{$gte:%s,$lt:%s},status:{$in:['APPROVED','RETIRED']}},
  {date:1,words:1,solution:1,_id:0}).toArray();
print(JSON.stringify({words,levels}));
""" % (json.dumps(since), json.dumps(until))
    result = subprocess.run(["docker", "exec", "-i", container, "mongosh",
                             database, "--quiet", "--file", "/dev/stdin"],
                            input=script, text=True, capture_output=True,
                            check=False)
    if result.returncode:
        raise RuntimeError(result.stderr.strip() or result.stdout.strip())
    return json.loads(result.stdout.strip().splitlines()[-1])


def board_words(level):
    solution = level["solution"]
    return ["".join(solution[index] for index in word["cells"])
            for word in level["words"]]


def shape_key(points):
    """Treat a board and its rotations/reflections as the same silhouette."""
    points = tuple(points)
    variants = []
    for swap in (False, True):
        for x_sign in (-1, 1):
            for y_sign in (-1, 1):
                rotated = [(x_sign * (y if swap else x),
                            y_sign * (x if swap else y)) for x, y in points]
                left = min(x for x, _ in rotated)
                top = min(y for _, y in rotated)
                variants.append(tuple(sorted((x - left, y - top) for x, y in rotated)))
    return min(variants)


def parse_excluded_shapes(raw):
    shapes = json.loads(raw)
    if not isinstance(shapes, list) or len(shapes) > 3:
        raise ValueError("Dışlanan şekiller en fazla üç tahta içermeli")
    for shape in shapes:
        if (not isinstance(shape, list) or not 15 <= len(shape) <= 20
                or any(not isinstance(point, list) or len(point) != 2
                       or any(type(value) is not int or not 0 <= value <= 7
                              for value in point) for point in shape)):
            raise ValueError("Dışlanan şekil koordinatları geçersiz")
    return shapes


def source_for_day(snapshot, day):
    lower = (day - timedelta(days=59)).isoformat()
    excluded = set()
    for level in snapshot.get("levels", []):
        if lower <= level.get("date", "") < day.isoformat():
            excluded.update(board_words(level))
    approved = sorted((item for item in snapshot["words"]
                       if item.get("status", "ok") == "ok"
                       and 3 <= len(item["word"]) <= 6),
                      key=lambda item: item["word"])
    version_data = "".join(f"{item['word']}:{item.get('tier') or 3}\n"
                           for item in approved)
    version = "words-" + hashlib.sha256(version_data.encode()).hexdigest()[:16]
    available = {length: [] for length in range(3, 7)}
    tiers = {}
    for item in approved:
        word = item["word"]
        if word in excluded or word in tiers:
            continue
        available[len(word)].append(word)
        tiers[word] = item.get("tier") or 3
    if not tiers:
        raise ValueError(f"{day}: onaylı ve tekrar kuralına uygun kelime yok")
    return {length: tuple(words) for length, words in available.items()}, tiers, version, len(excluded)


def check_candidate(level):
    cells_by_id = {cell["id"]: (cell["x"], cell["y"]) for cell in level["cells"]}
    if set(cells_by_id) != set(range(len(level["cells"]))) or len(set(cells_by_id.values())) != len(cells_by_id):
        raise ValueError("Hücre kimlikleri veya koordinatları geçersiz")
    if (len(level["solution"]) != len(cells_by_id)
            or len(level["start"]) != len(cells_by_id)
            or Counter(level["start"]) != Counter(level["solution"])):
        raise ValueError("Başlangıç ve çözüm harfleri uyuşmuyor")
    slots = []
    for word in level["words"]:
        coords = [cells_by_id[index] for index in word["cells"]]
        if word["dir"] == "H":
            if any(y != coords[0][1] for _, y in coords) or any(
                    b[0] - a[0] != 1 for a, b in zip(coords, coords[1:])):
                raise ValueError("Yatay kelime hücreleri bitişik değil")
        elif word["dir"] == "V":
            if any(x != coords[0][0] for x, _ in coords) or any(
                    b[1] - a[1] != 1 for a, b in zip(coords, coords[1:])):
                raise ValueError("Dikey kelime hücreleri bitişik değil")
        else:
            raise ValueError("Kelime yönü geçersiz")
        slots.append((word["dir"], coords))
    if not engine.shape_valid(slots):
        raise ValueError("Tahta şablonunun komşuluk kuralı geçersiz")
    words = board_words(level)
    if level.get("generation") and level["generation"].get("words") != words:
        raise ValueError("Kaydedilen kelime listesi tahta çözümüyle eşleşmiyor")
    cells = len(level["cells"])
    if not 4 <= len(words) <= 5 or any(not 3 <= len(word) <= 6 for word in words):
        raise ValueError("Aday 4–5 adet, 3–6 harfli kelime içermeli")
    if not 15 <= cells <= 20:
        raise ValueError("Tahta 15–20 hücre içermeli")
    par = engine.exact_par(level["start"], level["solution"])
    if level["par"] != par or not 8 <= par <= 11:
        raise ValueError("Par 8–11 aralığında ve gerçek en az takasa eşit olmalı")
    if level["budget"] != par + 5:
        raise ValueError("Hamle hakkı par + 5 olmalı")
    gifts = sum(a == b for a, b in zip(level["start"], level["solution"]))
    if gifts != round(cells * 0.25):
        raise ValueError("Hediye hücre oranı yaklaşık %25 olmalı")
    if len(set(words)) != len(words):
        raise ValueError("Aynı kelime bir tahtada iki kez kullanılamaz")
    return words


def generate_days(first_day, days, snapshot, output, variation="", excluded_shapes=()):
    manifest = []
    pending = []
    for offset in range(days):
        day = first_day + timedelta(days=offset)
        lexicon, tiers, version, excluded_count = source_for_day(snapshot, day)
        seen_boards = set()
        seen_shapes = {shape_key(shape) for shape in excluded_shapes}
        daily = []
        # Beş kelimelik adaylar mevcut hücre sınırında az sayıda şekle sığıyor.
        # Yeni serilerin bir kısmında üçüncü adayı dört kelimelik tut.
        five_word_candidate = (not variation or hashlib.sha256(
            f"{day}:{variation}".encode()).digest()[0] % 3 == 0)
        for candidate_number in range(1, 4):
            word_count = 5 if candidate_number == 3 and five_word_candidate else 4
            for attempt in range(200):
                seed_input = (f"{day}:{variation}:{candidate_number}:{attempt}"
                              if variation else f"{day}:{candidate_number}:{attempt}")
                seed = int.from_bytes(hashlib.sha256(
                    seed_input.encode()).digest()[:4], "big") % 1_000_001
                metadata = {"wordListVersion": version, "seed": seed,
                            "method": "target", "generatorVersion": "mixed-v4",
                            "recentWordsExcluded": excluded_count,
                            "generatedAt": datetime.now(timezone.utc).isoformat()}
                try:
                    family = ("freeform" if candidate_number != 2 and attempt < 40
                              else "handmade")
                    level = engine.generate(seed, method="target", family=family,
                                            word_count=word_count,
                                            min_length=3, max_length=6,
                                            min_par=8, max_par=11, extra_moves=5,
                                            lexicon=lexicon, tiers=tiers,
                                            generation_metadata=metadata,
                                            release=True)
                    level["date"] = day.isoformat()
                    check_candidate(level)
                except (RuntimeError, ValueError):
                    continue
                signature = (tuple(level["solution"]), tuple(level["start"]))
                if signature in seen_boards:
                    continue
                shape = shape_key((cell["x"], cell["y"]) for cell in level["cells"])
                if shape in seen_shapes:
                    continue
                seen_boards.add(signature)
                seen_shapes.add(shape)
                filename = f"{day}-candidate-{candidate_number}.json"
                daily.append((filename, level))
                break
            else:
                raise RuntimeError(f"{day}: önceki seriden farklı üç şekil bulunamadı")
        pending.extend(daily)
    output.mkdir(parents=True, exist_ok=True)
    for filename, level in pending:
        (output / filename).write_text(json.dumps(level, ensure_ascii=False,
                                               indent=2) + "\n", encoding="utf-8")
        manifest.append(filename)
    return manifest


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
        kinds = engine.letter_kinds(level["start"], level["solution"], level["words"])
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
    generate.add_argument("--container", default="orbit-mongo-rs")
    generate.add_argument("--database", default="orbit")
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
                        if args.snapshot else mongo_snapshot(args.container, args.database,
                                                             args.first_day, args.days))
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
