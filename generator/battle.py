#!/usr/bin/env python3
"""Generate and validate local Orbit Battle candidates from approved words."""

import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import random
import sys
import unicodedata

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from generator.checks import shape_key
from generator.fill import make_board
from generator.par import exact_par
from generator.scramble import choose_start, derived_seed
from generator.templates import freeform_template, shape_valid

ALPHABET = set("ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZ")
TURKISH_UPPER = str.maketrans({"i": "İ", "ı": "I"})
RULE_VERSION = "battle-v1"


@dataclass(frozen=True)
class BattleConfig:
    max_width: int = 6
    max_height: int = 6
    min_word_length: int = 2
    max_word_length: int = 6
    min_words: int = 5
    max_words: int = 7
    min_active: int = 18
    max_active: int = 25
    max_two_letter_words: int = 2
    min_par: int = 6
    max_par: int = 14
    layout_attempts: int = 240
    candidate_count: int = 6
    exact_6x6: bool = False

    def __post_init__(self):
        if not (2 <= self.min_word_length <= self.max_word_length <= 6
                and 1 <= self.max_width <= 6 and 1 <= self.max_height <= 6
                and 2 <= self.min_words <= self.max_words <= 7
                and 1 <= self.min_active <= self.max_active <= 25
                and 0 <= self.max_two_letter_words <= 2
                and 1 <= self.min_par <= self.max_par
                and self.layout_attempts > 0 and self.candidate_count > 0):
            raise ValueError("Battle üretim sınırları geçersiz")


def approved_word_pool(snapshot, config=BattleConfig()):
    """Use only explicitly approved local/Mongo words; never fetch a live dictionary."""
    if not isinstance(snapshot, dict) or not isinstance(snapshot.get("words"), list):
        raise ValueError("Onaylı kelimeleri içeren snapshot gerekli")
    tiers = {}
    by_length = defaultdict(list)
    for item in snapshot["words"]:
        if not isinstance(item, dict) or item.get("status") != "ok":
            continue
        value = item.get("word")
        if not isinstance(value, str):
            continue
        word = unicodedata.normalize("NFC", value.strip().translate(TURKISH_UPPER).upper())
        if (not config.min_word_length <= len(word) <= config.max_word_length
                or any(letter not in ALPHABET for letter in word) or word in tiers):
            continue
        tier = item.get("tier") or 3
        if not isinstance(tier, int) or not 1 <= tier <= 3:
            continue
        tiers[word] = tier
        by_length[len(word)].append(word)
    if not tiers:
        raise ValueError("Battle için onaylı 2–6 harfli kelime yok")
    for words in by_length.values():
        words.sort()
    version = hashlib.sha256("".join(
        f"{word}:{tiers[word]}\n" for word in sorted(tiers)
    ).encode()).hexdigest()[:16]
    return dict(by_length), tiers, f"battle-words-{version}"


def mongo_word_snapshot(uri):
    if not uri:
        raise ValueError("ORBIT_MONGODB_URI gerekli")
    try:
        from pymongo import MongoClient
    except ImportError as error:
        raise RuntimeError("PyMongo gerekli: pip install -r generator/requirements.txt") from error
    with MongoClient(uri, serverSelectionTimeoutMS=5000) as client:
        words = list(client.get_default_database()["words"].find(
            {"langCode": "tr", "status": "ok", "length": {"$gte": 2, "$lte": 6}},
            {"word": 1, "tier": 1, "status": 1, "_id": 0}))
    return {"words": words}


def _digest(value):
    return hashlib.sha256(json.dumps(value, ensure_ascii=False, sort_keys=True,
                                    separators=(",", ":")).encode("utf-8")).hexdigest()


def identities(level):
    """Shape ignores reflection; puzzle ignores scrambling; level includes it."""
    cells = level["cells"]
    solution = level["solution"]
    start = level["start"]
    left = min(cell["x"] for cell in cells)
    top = min(cell["y"] for cell in cells)
    points = {cell["id"]: (cell["x"] - left, cell["y"] - top) for cell in cells}
    solved = sorted([*points[id], solution[id]] for id in points)
    initial = sorted([*points[id], start[id]] for id in points)
    words = sorted((word["dir"], [list(points[id]) for id in word["cells"]])
                   for word in level["words"])
    shape_hash = _digest(shape_key(points.values()))
    puzzle_hash = _digest([level["langCode"], solved, words])
    level_hash = _digest([puzzle_hash, initial, level["par"], RULE_VERSION])
    return {"shapeHash": shape_hash, "puzzleHash": puzzle_hash,
            "levelHash": level_hash}


def check_battle_candidate(level, config=BattleConfig()):
    if not isinstance(level, dict) or level.get("gameType") != "BATTLE":
        raise ValueError("Battle seviyesi gerekli")
    if (level.get("schemaVersion") != 1 or level.get("langCode") != "tr"
            or level.get("ruleVersion") != RULE_VERSION):
        raise ValueError("Battle seviye sürümü veya dili geçersiz")
    cols, rows = level.get("cols"), level.get("rows")
    if (type(cols) is not int or type(rows) is not int
            or not 1 <= cols <= config.max_width
            or not 1 <= rows <= config.max_height):
        raise ValueError("Battle tahtası en çok 6×6 olmalı")
    cells, words = level.get("cells"), level.get("words")
    if (not isinstance(cells, list) or not isinstance(words, list)
            or not config.min_active <= len(cells) <= config.max_active
            or not config.min_words <= len(words) <= config.max_words):
        raise ValueError("Battle hücre veya kelime sayısı sınır dışında")
    positions = []
    for index, cell in enumerate(cells):
        if (not isinstance(cell, dict) or cell.get("id") != index
                or type(cell.get("x")) is not int or type(cell.get("y")) is not int
                or not 0 <= cell["x"] < cols or not 0 <= cell["y"] < rows):
            raise ValueError("Hücre kimliği veya koordinatı geçersiz")
        positions.append((cell["x"], cell["y"]))
    if (len(set(positions)) != len(positions)
            or positions != sorted(positions, key=lambda point: (point[1], point[0]))
            or min(x for x, _ in positions) != 0
            or min(y for _, y in positions) != 0
            or max(x for x, _ in positions) + 1 != cols
            or max(y for _, y in positions) + 1 != rows):
        raise ValueError("Battle hücreleri benzersiz ve okuma sıralı olmalı")
    solution, start = level.get("solution"), level.get("start")
    if (not isinstance(solution, list) or not isinstance(start, list)
            or len(solution) != len(cells) or len(start) != len(cells)
            or any(not isinstance(letter, str) or len(letter) != 1
                   or letter not in ALPHABET for letter in [*solution, *start])
            or Counter(solution) != Counter(start) or solution == start):
        raise ValueError("Battle başlangıcı çözüm harflerinin karışımı olmalı")
    slots = []
    word_texts = []
    covered = set()
    edges = defaultdict(set)
    for index, word in enumerate(words):
        if (not isinstance(word, dict) or word.get("id") != index
                or word.get("dir") not in ("H", "V")
                or not isinstance(word.get("cells"), list)
                or not config.min_word_length <= len(word["cells"]) <= config.max_word_length
                or any(type(id) is not int or not 0 <= id < len(cells)
                       for id in word["cells"])):
            raise ValueError("Battle kelime hücreleri geçersiz")
        ids = word["cells"]
        coords = [positions[id] for id in ids]
        for a, b in zip(coords, coords[1:]):
            if ((word["dir"] == "H" and b != (a[0] + 1, a[1]))
                    or (word["dir"] == "V" and b != (a[0], a[1] + 1))):
                raise ValueError("Kelime hücreleri bitişik ve sıralı olmalı")
        text = "".join(solution[id] for id in ids)
        word_texts.append(text)
        covered.update(ids)
        slots.append((word["dir"], coords))
        for a, b in zip(ids, ids[1:]):
            edges[a].add(b)
            edges[b].add(a)
    if (len(covered) != len(cells) or len(set(word_texts)) != len(word_texts)
            or sum(len(word) == 2 for word in word_texts) > config.max_two_letter_words
            or any(all(start[id] == solution[id] for id in word["cells"])
                   for word in words)
            or not shape_valid(slots)):
        raise ValueError("Battle kelimeleri veya komşulukları geçersiz")
    seen = {0}
    pending = [0]
    while pending:
        for neighbour in edges[pending.pop()]:
            if neighbour not in seen:
                seen.add(neighbour)
                pending.append(neighbour)
    if len(seen) != len(cells):
        raise ValueError("Battle tahtası bağlantısız")
    par = level.get("par")
    if (type(par) is not int or not config.min_par <= par <= config.max_par
            or par != exact_par(start, solution)):
        raise ValueError("Battle par değeri gerçek en az takas olmalı")
    if identities(level) != {key: level.get(key) for key in
                             ("shapeHash", "puzzleHash", "levelHash")}:
        raise ValueError("Battle seviye kimlikleri uyuşmuyor")
    return word_texts


def _quality(level, tiers):
    words = ["".join(level["solution"][id] for id in word["cells"])
             for word in level["words"]]
    occupied = [id for word in level["words"] for id in word["cells"]]
    directions = Counter(word["dir"] for word in level["words"])
    return (len(set(occupied)) - abs(len(level["cells"]) - 22)
            + 3 * min(directions.values())
            + 2 * len({len(word) for word in words})
            - sum(tiers[word] for word in words) / len(words)
            - sum(count - 1 for count in Counter(level["solution"]).values()) / 4)


def generate_battle(seed, snapshot, config=BattleConfig(), exclude_shapes=()):
    if type(seed) is not int or not 0 <= seed < (1 << 63):
        raise ValueError("Battle seed 0 ile 2^63 arasında tam sayı olmalı")
    lexicon, tiers, version = approved_word_pool(snapshot, config)
    lengths = [length for length in range(max(3, config.min_word_length),
                                          config.max_word_length + 1)
               if lexicon.get(length)]
    if not lengths:
        raise ValueError("Battle için yeterli onaylı kelime uzunluğu yok")
    rng = random.Random(derived_seed(seed, "battle-layout"))
    word_rng = random.Random(derived_seed(seed, "battle-words"))
    best = None
    accepted = 0
    excluded = set(exclude_shapes)
    for attempt in range(config.layout_attempts):
        count = rng.randint(config.min_words, config.max_words)
        chosen_lengths = [rng.choice(lengths) for _ in range(count)]
        if lexicon.get(2) and config.max_two_letter_words:
            for _ in range(rng.randint(0, min(config.max_two_letter_words,
                                               len(lexicon[2]), count - 1))):
                chosen_lengths[rng.randrange(count)] = 2
        layout = freeform_template(rng, count, config.min_word_length,
                                   config.max_word_length, chosen_lengths,
                                   max_rows=config.max_height)
        if layout is None or layout[1] > config.max_width:
            continue
        active = len({point for _, coords in layout[3] for point in coords})
        if not config.min_active <= active <= config.max_active:
            continue
        board = make_board(layout, word_rng, lexicon)
        if board is None:
            continue
        _, cols, rows, cells, words, solution = board
        if config.exact_6x6 and (cols != 6 or rows != 6):
            continue
        shuffled = choose_start(solution, words,
                                derived_seed(seed, f"battle-start:{attempt}"),
                                "shuffle", config.min_par, config.max_par)
        if shuffled is None:
            continue
        start, par = shuffled
        level = {"schemaVersion": 1, "gameType": "BATTLE", "langCode": "tr",
                 "ruleVersion": RULE_VERSION, "cols": cols, "rows": rows,
                 "cells": cells, "words": words, "solution": solution,
                 "start": start, "par": par,
                 "generation": {"seed": seed, "wordListVersion": version,
                                "generatorVersion": "battle-v1"}}
        level.update(identities(level))
        if level["shapeHash"] in excluded:
            continue
        check_battle_candidate(level, config)
        quality = _quality(level, tiers)
        level["quality"] = round(quality, 3)
        if best is None or quality > best[0]:
            best = (quality, level)
        accepted += 1
        if accepted >= config.candidate_count:
            break
    if best is None:
        raise RuntimeError("6×6 Battle adayı bulunamadı; kelime havuzunu veya seed'i değiştir")
    return best[1]


def generate_batch(seed, snapshot, count, config=BattleConfig()):
    if not 1 <= count <= 30:
        raise ValueError("Bir seferde 1–30 Battle seviyesi üretilebilir")
    levels = []
    shapes = set()
    puzzles = set()
    for attempt in range(count * 40):
        candidate_seed = derived_seed(seed, f"battle-pool:{attempt}") & ((1 << 63) - 1)
        try:
            level = generate_battle(candidate_seed, snapshot, config, shapes)
        except RuntimeError:
            continue
        if level["puzzleHash"] in puzzles:
            continue
        levels.append(level)
        shapes.add(level["shapeHash"])
        puzzles.add(level["puzzleHash"])
        if len(levels) == count:
            return levels
    raise RuntimeError("İstenen sayıda farklı Battle şekli bulunamadı")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    generate = commands.add_parser("generate")
    generate.add_argument("--seed", type=int, required=True)
    generate.add_argument("--count", type=int, default=3)
    generate.add_argument("--snapshot", type=Path)
    generate.add_argument("--output", type=Path, default=Path("generated-battle"))
    generate.add_argument("--exact-6x6", action="store_true")
    check = commands.add_parser("check")
    check.add_argument("files", type=Path, nargs="+")
    args = parser.parse_args(argv)
    try:
        if args.command == "generate":
            snapshot = (json.loads(args.snapshot.read_text(encoding="utf-8"))
                        if args.snapshot else mongo_word_snapshot(
                            os.environ.get("ORBIT_MONGODB_URI")))
            config = BattleConfig(min_word_length=3, max_two_letter_words=0,
                                  layout_attempts=600, exact_6x6=True) if args.exact_6x6 else BattleConfig()
            levels = generate_batch(args.seed, snapshot, args.count, config)
            args.output.mkdir(parents=True, exist_ok=True)
            for level in levels:
                path = args.output / f"{level['levelHash'][:16]}.json"
                path.write_text(json.dumps(level, ensure_ascii=False, indent=2) + "\n",
                                encoding="utf-8")
                print(path)
        else:
            for path in args.files:
                level = json.loads(path.read_text(encoding="utf-8"))
                check_battle_candidate(level)
                print(f"{path}: OK")
    except (OSError, ValueError, RuntimeError, KeyError, IndexError) as error:
        parser.exit(1, f"Hata: {error}\n")


if __name__ == "__main__":
    main()
