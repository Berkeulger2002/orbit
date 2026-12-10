#!/usr/bin/env python3
"""Orbit release candidate generator and command line tool."""

import argparse
from collections import Counter
from datetime import date, datetime, timedelta, timezone
from functools import lru_cache
import hashlib
import json
import os
from pathlib import Path
import random
import sys
import urllib.error
import urllib.request
from urllib.parse import urlparse


# Aynı ana seed'den kelime seçimi ve başlangıç dizilimi için ayrı,
# tekrarlanabilir rastgelelik değerleri üretir.
def derived_seed(seed, purpose):
    data = f"orbit-mixed-v3|{seed}|{purpose}".encode("utf-8")
    return int.from_bytes(hashlib.sha256(data).digest()[:8], "big")


# Oyunun tahta sınırlarına uyan kelime yuvalarını ve şekil ailelerini kurar.
# Her yuva yönüyle birlikte sıralı (x, y) hücre koordinatları taşır.
def templates():
    result = []

    # Kısa bulmacalar: iki kelime tek bir noktada kesişir.
    for horizontal in (3, 4, 5, 6):
        for vertical in (3, 4, 5, 6, 7):
            for cross_x in sorted({1, horizontal - 2}):
                for cross_y in sorted({1, vertical - 2}):
                    slots = [
                        ("H", [(x, cross_y) for x in range(horizontal)]),
                        ("V", [(cross_x, y) for y in range(vertical)]),
                    ]
                    result.append(("cross", horizontal, vertical, slots))

    # Üç kelimeli çatal: üst yataya iki ayrı dikey kol bağlanır.
    for width in (4, 5, 6):
        for left, right in ((0, width - 1), (1, width - 1)):
            if right - left < 2:
                continue
            for first, second in ((3, 4), (4, 5), (5, 3)):
                slots = [
                    ("H", [(x, 0) for x in range(width)]),
                    ("V", [(left, y) for y in range(first)]),
                    ("V", [(right, y) for y in range(second)]),
                ]
                result.append(("fork", width, max(first, second), slots))

    # Üç kelimeli zincir: iki yatay, aradaki dikeyle bağlanır.
    for top, bottom, height in ((4, 3, 3), (5, 4, 5), (6, 5, 4),
                                (3, 5, 6), (4, 6, 7)):
        for trunk_x in (1, 2):
            if trunk_x >= top:
                continue
            slots = [
                ("H", [(x, 0) for x in range(top)]),
                ("V", [(trunk_x, y) for y in range(height)]),
                ("H", [(x, height - 1) for x in range(bottom)]),
            ]
            result.append(("chain", max(top, bottom), height, slots))

    # Yatay 5, dikey 7, yatay 4, yatay 3.
    for top_left in (0, 1):
        for trunk_x in range(1, 5):
            if not (top_left <= trunk_x < top_left + 5):
                continue

            for middle_left in range(
                    max(0, trunk_x - 3),
                    min(trunk_x, 2) + 1,
            ):
                for bottom_left in range(
                        max(0, trunk_x - 2),
                        min(trunk_x, 3) + 1,
                ):
                    slots = [
                        ("H", [(top_left + x, 0) for x in range(5)]),
                        ("V", [(trunk_x, y) for y in range(7)]),
                        ("H", [(middle_left + x, 3) for x in range(4)]),
                        ("H", [(bottom_left + x, 6) for x in range(3)]),
                    ]
                    result.append(("tower", 6, 7, slots))

    # Yatay 6 ve aşağıya uzanan 3, 4, 5 harfli kollar.
    for xs in ((0, 2, 4), (0, 2, 5), (0, 3, 5), (1, 3, 5)):
        for lengths in (
                (3, 4, 5),
                (3, 5, 4),
                (4, 3, 5),
                (4, 5, 3),
                (5, 3, 4),
                (5, 4, 3),
        ):
            slots = [("H", [(x, 0) for x in range(6)])]
            slots += [
                ("V", [(x, y) for y in range(length)])
                for x, length in zip(xs, lengths)
            ]
            result.append(("comb", 6, 5, slots))

    # Kelimelerin sırayla birbirine bağlandığı kıvrımlı şekil.
    for trunk_x in (0, 5):
        middle_left = 0 if trunk_x == 0 else 2

        for tail_x in (2, 3):
            slots = [
                ("H", [(x, 0) for x in range(6)]),
                ("V", [(trunk_x, y) for y in range(5)]),
                ("H", [(middle_left + x, 4) for x in range(4)]),
                ("V", [(tail_x, 4 + y) for y in range(3)]),
            ]
            result.append(("bend", 6, 7, slots))

    # İki yatay ve iki dikey kelimenin dört köşede kesiştiği merdiven.
    for width in (5, 6):
        for height in (4, 5, 6):
            slots = [
                ("H", [(x, 0) for x in range(width)]),
                ("V", [(0, y) for y in range(height)]),
                ("V", [(width - 1, y) for y in range(height)]),
                ("H", [(x, height - 1) for x in range(width)]),
            ]
            result.append(("ladder", width, height, slots))

    # Üst ve orta köprü kelimeleri iki dikey ayağı bağlar;
    # ayaklar köprünün altında devam eder.
    for height in (5, 6):
        for middle_y in (2, 3):
            slots = [
                ("H", [(x, 0) for x in range(6)]),
                ("V", [(0, y) for y in range(height)]),
                ("V", [(5, y) for y in range(height)]),
                ("H", [(x, middle_y) for x in range(6)]),
            ]
            result.append(("bridge", 6, height, slots))

    # Dikey gövdeye üç ayrı yatay dal bağlanır.
    for right in (False, True):
        for lengths in ((3, 4, 5), (5, 3, 4), (4, 5, 3)):
            trunk_x = 5 if right else 0
            slots = [("V", [(trunk_x, y) for y in range(6)])]
            slots += [
                ("H", [(6 - length + x if right else x, y)
                       for x in range(length)])
                for y, length in zip((0, 2, 5), lengths)
            ]
            # Okuma sırası: en üst yatay, gövde, diğer yataylar.
            slots = [slots[1], slots[0], *slots[2:]]
            result.append(("spine", 6, 6, slots))

    # Beş kelime: dikey gövde ve birbirinden ayrı dört yatay dal.
    for trunk_x in (1, 2, 3, 4):
        for lengths in ((3, 4, 5, 6), (6, 3, 4, 5),
                        (5, 6, 3, 4), (4, 5, 6, 3)):
            slots = [("V", [(trunk_x, y) for y in range(7)])]
            for y, length in zip((0, 2, 4, 6), lengths):
                left = min(max(0, trunk_x - length // 2), 6 - length)
                slots.append(("H", [(left + x, y) for x in range(length)]))
            result.append(("star", 6, 7, slots))

    # Yeni iki şekil: karşılıklı kollar ve beş kelimelik basamak.
    for mirror in (False, True):
        flip = (lambda x: 5 - x) if mirror else (lambda x: x)
        fan = [
            ("H", [(x, 3) for x in range(6)]),
            ("V", [(flip(0), y) for y in range(1, 4)]),
            ("V", [(flip(2), y) for y in range(3, 8)]),
            ("V", [(flip(5), y) for y in range(4)]),
        ]
        result.append(("fan", 6, 8, fan))
        steps = [
            ("H", [(flip(x), 0) for x in range(4)]),
            ("V", [(flip(3), y) for y in range(4)]),
            ("H", [(flip(x), 3) for x in range(3, 6)]),
            ("V", [(flip(5), y) for y in range(3, 7)]),
            ("H", [(flip(x), 6) for x in range(2, 6)]),
        ]
        if mirror:
            steps = [(d, list(reversed(c)) if d == "H" else c) for d, c in steps]
        result.append(("steps", 6, 7, steps))

    return result


# Serbest yerleşimde yanlışlıkla oluşan bitişik hücreleri ve aynı yönde
# üst üste binen kelimeleri reddeder; böylece backend sözleşmesine uyar.
def shape_valid(slots):
    occupied = set()
    directional = set()
    edges = set()

    for direction, coords in slots:
        for point in coords:
            if (direction, point) in directional:
                return False
            directional.add((direction, point))
            occupied.add(point)
        edges.update(
            frozenset((first, second))
            for first, second in zip(coords, coords[1:])
        )

    for x, y in occupied:
        for neighbour in ((x + 1, y), (x, y + 1)):
            if (neighbour in occupied
                    and frozenset(((x, y), neighbour)) not in edges):
                return False
    return True


# Her çağrıda kelime konumlarını sıfırdan kurar. Yeni kelime en az bir
# öncekine kesişir; şekil bitince boş kenarları kırparak tahta boyutunu bulur.
def freeform_template(rng, word_count, min_length=3, max_length=6, lengths=None):
    for _ in range(40):
        remaining = list(lengths) if lengths else None
        if remaining is not None:
            rng.shuffle(remaining)
        direction = rng.choice(("H", "V"))
        possible = ([n for n in remaining if n <= 6] if remaining is not None
                    else list(range(min_length, max_length + 1)))
        if not possible:
            continue
        length = rng.choice(possible)
        if remaining is not None:
            remaining.remove(length)
        x = rng.randrange(7 - length) if direction == "H" else rng.randrange(6)
        y = rng.randrange(8) if direction == "H" else rng.randrange(9 - length)
        first = [
            (x + index, y) if direction == "H" else (x, y + index)
            for index in range(length)
        ]
        slots = [(direction, first)]

        for _ in range(word_count - 1):
            occupied = sorted({point for _, coords in slots for point in coords})
            occupied_set = set(occupied)
            used = {
                (existing_direction, point)
                for existing_direction, coords in slots
                for point in coords
            }
            for _ in range(220):
                new_direction = rng.choice(("H", "V"))
                anchors = [
                    point for point in occupied
                    if (new_direction, point) not in used
                ]
                if not anchors:
                    continue

                anchor_x, anchor_y = rng.choice(anchors)
                possible = ([n for n in remaining if n <= 6] if remaining is not None
                            else list(range(min_length, max_length + 1)))
                if not possible:
                    continue
                new_length = rng.choice(possible)
                crossing_at = rng.randrange(new_length)
                start_x = anchor_x - crossing_at if new_direction == "H" else anchor_x
                start_y = anchor_y if new_direction == "H" else anchor_y - crossing_at
                end_x = start_x + (new_length - 1 if new_direction == "H" else 0)
                end_y = start_y + (new_length - 1 if new_direction == "V" else 0)
                if start_x < 0 or start_y < 0 or end_x >= 6 or end_y >= 8:
                    continue

                coords = [
                    (start_x + index, start_y) if new_direction == "H"
                    else (start_x, start_y + index)
                    for index in range(new_length)
                ]
                new_cells = set(coords) - occupied_set
                if len(new_cells) < 2 or not shape_valid(
                        [*slots, (new_direction, coords)]):
                    continue
                slots.append((new_direction, coords))
                if remaining is not None:
                    remaining.remove(new_length)
                break
            else:
                break
        else:
            points = [point for _, coords in slots for point in coords]
            left = min(x for x, _ in points)
            top = min(y for _, y in points)
            normalised = [
                (direction, [(x - left, y - top) for x, y in coords])
                for direction, coords in slots
            ]
            cols = max(x for _, coords in normalised for x, _ in coords) + 1
            rows = max(y for _, coords in normalised for _, y in coords) + 1
            return "freeform", cols, rows, normalised

    return None


ALL_TEMPLATES = [template for template in templates()
                 if 4 <= len(template[3]) <= 5
                 and all(3 <= len(coords) <= 6 for _, coords in template[3])
                 and 15 <= len({point for _, coords in template[3]
                                for point in coords}) <= 20]


# Başlangıç harflerini çözüme ulaştıran en az takas sayısını hesaplar.
# Aynı harf birden fazla kez geçebildiği için olası eşleşmeleri karşılaştırır.
def exact_par(start, solution):
    target = tuple(solution)

    # İlk yanlış hücreye doğru harfi getiren takasları özyinelemeli dener;
    # önbellek aynı tahta durumunun yeniden çözülmesini önler.
    @lru_cache(maxsize=None)
    def solve(board):
        wrong = next(
            (
                i for i, letter in enumerate(board)
                if letter != target[i]
            ),
            None,
        )

        if wrong is None:
            return 0

        options = []

        for other in range(wrong + 1, len(board)):
            if board[other] != target[wrong]:
                continue
            if board[other] == target[other]:
                continue

            changed = list(board)
            changed[wrong], changed[other] = (
                changed[other],
                changed[wrong],
            )
            options.append(1 + solve(tuple(changed)))

        return min(options)

    return solve(tuple(start))


# Bir şeklin kelime yuvalarını sözlükteki kelimelerle doldurur.
# Kesişen hücrelerde aynı harfin bulunmasını şart koşar; dolmazsa None döner.
def make_board(template, rng, words_by_length):
    family, cols, rows, slots = template
    chosen = [None] * len(slots)
    letters = {}

    # Sıradaki yuvaya uygun kelimeyi dener; devamı tıkanırsa seçimi geri alır.
    def fill(index):
        if index == len(slots):
            return True

        _, coords = slots[index]
        options = list(words_by_length.get(len(coords), ()))
        rng.shuffle(options)

        for word in options:
            if word in chosen:
                continue

            if any(
                    point in letters and letters[point] != letter
                    for point, letter in zip(coords, word)
            ):
                continue

            added = [
                point for point in coords
                if point not in letters
            ]

            for point, letter in zip(coords, word):
                letters[point] = letter

            chosen[index] = word

            if fill(index + 1):
                return True

            chosen[index] = None

            for point in added:
                del letters[point]

        return False

    if not fill(0):
        return None

    positions = sorted(
        letters,
        key=lambda point: (point[1], point[0]),
    )
    ids = {
        point: index
        for index, point in enumerate(positions)
    }

    cells = [
        {"id": ids[point], "x": point[0], "y": point[1]}
        for point in positions
    ]

    words = [
        {
            "dir": direction,
            "cells": [ids[point] for point in coords],
        }
        for direction, coords in slots
    ]
    words.sort(key=lambda word: (
        word["cells"][0], word["dir"] == "V"
    ))
    for index, word in enumerate(words):
        word["id"] = index

    solution = [letters[point] for point in positions]

    return family, cols, rows, cells, words, solution


TEMPLATES = list(enumerate(ALL_TEMPLATES))


# Yanlış yerdeki harfleri, ait olduğu kelimede gerekenler ve başka yerde
# gerekenler olarak sayar; başlangıç zorluğunu ölçmekte kullanılır.
def letter_kinds(start, solution, words):
    missing = [
        Counter(
            solution[i]
            for i in word["cells"]
            if start[i] != solution[i]
        )
        for word in words
    ]

    counts = Counter()

    for i, letter in enumerate(start):
        if letter == solution[i]:
            continue

        owning = [
            w for w, word in enumerate(words)
            if i in word["cells"]
        ]
        owning.sort(
            key=lambda w: words[w]["dir"] != "H"
        )

        if any(missing[w][letter] > 0 for w in owning):
            counts["in_word"] += 1

            for w in owning:
                if missing[w][letter] > 0:
                    missing[w][letter] -= 1
                    break
        else:
            counts["elsewhere"] += 1

    return counts


# Harf konumlarını 2–4 hücreli döngülere ayırıp her döngüyü kaydırarak
# çözümle aynı harf çokluğunu koruyan yeni bir başlangıç oluşturur.
def cyclic_shuffle(solution, rng):
    indices = list(range(len(solution)))
    rng.shuffle(indices)

    chunks = []
    offset = 0

    while offset < len(indices):
        remaining = len(indices) - offset
        sizes = [
            size for size in (2, 3, 4)
            if size <= remaining and remaining - size != 1
        ]
        size = rng.choice(sizes)
        chunks.append(indices[offset:offset + size])
        offset += size

    start = list(solution)

    for chunk in chunks:
        for i, source in enumerate(chunk):
            destination = chunk[(i + 1) % len(chunk)]
            start[destination] = solution[source]

    return start


# Bir başlangıcın hediye harf, çözülmüş kelime, harf dağılımı ve
# tahta büyüklüğüne göre par koşullarını sağlayıp sağlamadığını denetler.
def valid_start(start, solution, words, min_par=None, max_par=None):
    gifts = round(len(solution) * 0.25)

    correct = {
        i for i, letter in enumerate(start)
        if letter == solution[i]
    }

    if len(correct) != gifts:
        return None

    if any(
            all(start[i] == solution[i] for i in word["cells"])
            for word in words
    ):
        return None

    if any(
            len(correct.intersection(word["cells"]))
            > len(word["cells"]) // 2
            for word in words
    ):
        return None

    kinds = letter_kinds(start, solution, words)

    minimum_in_word = 1 if len(solution) <= 11 else (
        2 if len(solution) <= 15 else 3
    )
    minimum_elsewhere = 1 if len(solution) <= 11 else 2
    if (kinds["in_word"] < minimum_in_word
            or kinds["elsewhere"] < minimum_elsewhere):
        return None

    par = exact_par(start, solution)

    minimum_par = max(2, round(len(solution) * 0.38))
    maximum_par = min(len(solution) - 1, round(len(solution) * 0.75))
    if min_par is not None:
        minimum_par = max(minimum_par, min_par)
    if max_par is not None:
        maximum_par = min(maximum_par, max_par)
    return (start, par, kinds) if minimum_par <= par <= maximum_par else None


# Seçilen karıştırma yöntemiyle aday başlangıçlar üretir.
# target yöntemi geçerli adaylar arasından hedef par'a yakın olanı seçer.
def choose_start(solution, words, seed, method, min_par=None, max_par=None):
    rng = random.Random(derived_seed(seed, f"start:{method}"))
    best = None
    attempts = 2500 if method != "target" else 3000

    for index in range(attempts):
        use_cycles = (
                method == "cycles"
                or (method == "target" and index % 2)
        )

        start = (
            cyclic_shuffle(solution, rng)
            if use_cycles
            else rng.sample(solution, len(solution))
        )

        candidate = valid_start(start, solution, words, min_par, max_par)

        if candidate is None:
            continue

        if method != "target":
            return candidate[0], candidate[1]

        _, par, kinds = candidate
        target_par = ((min_par + max_par) / 2 if min_par is not None and max_par is not None
                      else min_par if min_par is not None else max_par if max_par is not None
        else round(len(solution) * 0.55))
        score = (
            -abs(par - target_par),
            kinds["in_word"],
            kinds["elsewhere"],
        )

        if best is None or score > best[0]:
            best = (score, candidate)

    if best is None:
        return None

    return best[1][0], best[1][1]


# Tahta ve başlangıç dizilimini backend'in beklediği JSON sözleşmesine dönüştürür.
def level_payload(board, start, par, template_id, extra_moves=5):
    _, cols, rows, cells, words, solution = board
    return {
        "schemaVersion": 1,
        "puzzleId": 1,
        "date": "2026-12-01",
        "langCode": "tr",
        "revision": 1,
        "templateId": template_id,
        "cols": cols,
        "rows": rows,
        "cells": cells,
        "words": words,
        "solution": solution,
        "start": start,
        "par": par,
        "budget": par + extra_moves,
    }


def load_approved_words(path):
    with open(path, encoding="utf-8") as handle:
        source = json.load(handle)
    excluded = set(source.get("excluded", ()))
    tiers = {}
    by_length = {length: [] for length in range(3, 7)}
    for item in source["words"]:
        if item.get("status", "ok") != "ok":
            continue
        word = item["word"]
        if word in excluded:
            continue
        if not 3 <= len(word) <= 6 or word in tiers:
            continue
        tiers[word] = item.get("tier") or 3
        by_length[len(word)].append(word)
    for values in by_length.values():
        values.sort()
    if not any(by_length.values()):
        raise ValueError("Onaylı ve tekrar kuralına uygun kelime bulunamadı.")
    return by_length, tiers, source["wordListVersion"], len(excluded)


def attach_generation(level, metadata, tiers):
    if metadata is not None:
        chosen = ["".join(level["solution"][cell] for cell in word["cells"])
                  for word in level["words"]]
        level["generation"] = {
            **metadata,
            "avgTier": sum(tiers[word] for word in chosen) / len(chosen),
            "words": chosen,
        }
    return level


# Seed'e göre önce serbest yerleşim dener; gerekirse hazır ailelere döner.
# Aynı tahtanın üç başlangıç yöntemiyle de oynanabilir olmasını sağlar.
def generate(seed, method="shuffle", family="auto", word_count=None,
             min_length=3, max_length=6, lengths=None,
             min_par=8, max_par=11, extra_moves=5,
             lexicon=None, generation_metadata=None, tiers=None):
    if method not in ("shuffle", "cycles", "target"):
        raise ValueError(
            "Yöntem shuffle, cycles veya target olmalı."
        )

    if family not in ("auto", "freeform", "handmade", "cross", "fork", "chain",
                      "tower", "comb", "bend", "ladder", "bridge",
                      "spine", "star", "fan", "steps"):
        raise ValueError("Geçersiz tahta biçimi.")
    if word_count is None:
        word_count = len(lengths) if lengths is not None else 4
    if word_count not in (4, 5):
        raise ValueError("Kelime sayısı 4–5 arasında olmalı.")
    if (min_length, max_length) != (3, 6):
        raise ValueError("Kelime uzunluğu 3–6 arasında olmalı.")
    if lengths is not None:
        if len(lengths) not in (4, 5) or any(not 3 <= n <= 6 for n in lengths):
            raise ValueError("Uzunluk listesi 4–5 sayı içermeli ve 3–6 aralığında olmalı.")
        if word_count is not None and word_count != len(lengths):
            raise ValueError("Uzunluk sayısı seçilen kelime sayısına eşit olmalı.")
        word_count = len(lengths)
    if (min_par, max_par, extra_moves) != (8, 11, 5):
        raise ValueError("Yayın üretimi GDD sınırlarını kullanmalı.")

    requested_family = family
    if lexicon is None:
        raise ValueError("Üretim için onaylı kelime kaynağı gerekli.")
    words_by_length = lexicon
    available_templates = TEMPLATES
    word_rng = random.Random(derived_seed(seed, "words"))
    if requested_family in ("auto", "freeform"):
        layout_rng = random.Random(derived_seed(seed, "layout"))
        free_count = word_count

        for _ in range(45):
            layout = freeform_template(layout_rng, free_count, min_length, max_length, lengths)
            if layout is None:
                continue
            board = make_board(layout, word_rng, words_by_length)
            if board is None:
                continue
            _, _, _, cells, words, solution = board
            if not 15 <= len(cells) <= 20:
                continue
            methods = (method,)
            starts = {
                name: choose_start(solution, words, seed, name, min_par, max_par)
                for name in methods
            }
            if not all(item is not None for item in starts.values()):
                continue
            start, par = starts[method]
            signature = hashlib.sha256(
                repr(layout[3]).encode("utf-8")
            ).hexdigest()[:8]
            suffix = "words"
            level = level_payload(
                board, start, par,
                f"freeform-{free_count}-{signature}-{suffix}", extra_moves
            )
            return attach_generation(level, generation_metadata, tiers)

        if requested_family == "freeform":
            raise RuntimeError("Seçilen koşullarda serbest tahta bulunamadı; seed değiştir veya kelime havuzunu genişlet.")

    # Eski ailelerin seed sırasını yeni şekiller eklense de koru.
    order = [i for i, (_, template) in enumerate(available_templates)
             if template[0] not in ("fan", "steps")]
    if not order:
        raise RuntimeError("Uygun tahta şablonu bulunamadı.")
    random.Random(2026).shuffle(order)

    offset = seed % len(order)
    order = order[offset:] + order[:offset]
    order.extend(i for i, (_, template) in enumerate(available_templates)
                 if template[0] in ("fan", "steps"))
    if requested_family == "auto":
        families = ("cross", "fork", "chain", "tower", "comb",
                    "bend", "ladder", "bridge", "spine", "star", "fan", "steps")
        preferred = families[seed % len(families)]
        order.sort(key=lambda index: available_templates[index][1][0] != preferred)

    for candidate in order:
        shape_id, template = available_templates[candidate]
        if requested_family not in ("auto", "handmade") and template[0] != requested_family:
            continue
        slot_lengths = [len(coords) for _, coords in template[3]]
        if word_count is not None and len(slot_lengths) != word_count:
            continue
        if any(not min_length <= n <= max_length for n in slot_lengths):
            continue
        if lengths is not None and sorted(slot_lengths) != sorted(lengths):
            continue

        for _ in range(5):
            board = make_board(template, word_rng, words_by_length)

            if board is None:
                continue

            board_family, cols, rows, cells, words, solution = board
            if not 15 <= len(cells) <= 20:
                continue

            methods = (method,)
            starts = {name: choose_start(solution, words, seed, name, min_par, max_par)
                      for name in methods}
            if all(item is not None for item in starts.values()):
                break
        else:
            continue

        start, par = starts[method]

        suffix = "words"
        level = level_payload(board, start, par,
                              f"{board_family}-{shape_id + 1:02d}-{suffix}", extra_moves)
        return attach_generation(level, generation_metadata, tiers)

    raise RuntimeError(
        "Bu şekil ve sınırlarla uygun tahta bulunamadı; seed değiştir veya kelime havuzunu genişlet."
    )



def mongo_snapshot(uri, first_day, days):
    if not uri:
        raise ValueError("Mongo okumak için ORBIT_MONGODB_URI gerekli")
    try:
        from pymongo import MongoClient
        from pymongo.errors import PyMongoError
    except ImportError as error:
        raise RuntimeError("Mongo okumak için PyMongo kurulmalı: pip install -r generator/requirements.txt") from error

    since = (first_day - timedelta(days=59)).isoformat()
    until = (first_day + timedelta(days=days)).isoformat()
    try:
        with MongoClient(uri, serverSelectionTimeoutMS=5000) as client:
            database = client.get_default_database()
            words = list(database["words"].find(
                {"langCode": "tr", "status": "ok", "length": {"$gte": 3, "$lte": 6}},
                {"word": 1, "tier": 1, "status": 1, "_id": 0}))
            levels = list(database["levels"].find(
                {"langCode": "tr", "date": {"$gte": since, "$lt": until},
                 "status": {"$in": ["APPROVED", "RETIRED"]}},
                {"date": 1, "words": 1, "solution": 1, "_id": 0}))
            return {"words": words, "levels": levels}
    except PyMongoError as error:
        raise RuntimeError("MongoDB kelimeleri ve seviyeleri okunamadı") from error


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
    if not shape_valid(slots):
        raise ValueError("Tahta şablonunun komşuluk kuralı geçersiz")
    words = board_words(level)
    if level.get("generation") and level["generation"].get("words") != words:
        raise ValueError("Kaydedilen kelime listesi tahta çözümüyle eşleşmiyor")
    cells = len(level["cells"])
    if not 4 <= len(words) <= 5 or any(not 3 <= len(word) <= 6 for word in words):
        raise ValueError("Aday 4–5 adet, 3–6 harfli kelime içermeli")
    if not 15 <= cells <= 20:
        raise ValueError("Tahta 15–20 hücre içermeli")
    par = exact_par(level["start"], level["solution"])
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
                    level = generate(seed, method="target", family=family,
                                            word_count=word_count,
                                            min_length=3, max_length=6,
                                            min_par=8, max_par=11, extra_moves=5,
                                            lexicon=lexicon, tiers=tiers,
                                            generation_metadata=metadata)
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
