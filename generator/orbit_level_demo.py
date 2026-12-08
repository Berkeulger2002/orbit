import argparse
import hashlib
import json
import random
from datetime import datetime, timezone
from collections import Counter
from functools import lru_cache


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
def freeform_template(rng, word_count, min_length=3, max_length=7, lengths=None):
    for _ in range(40):
        remaining = list(lengths) if lengths else None
        if remaining is not None:
            rng.shuffle(remaining)
        direction = rng.choice(("H", "V"))
        if remaining is None and (min_length, max_length) == (3, 7):
            length = rng.randint(3, 6 if direction == "H" else 7)
        else:
            possible = ([n for n in remaining if n <= (6 if direction == "H" else 7)]
                        if remaining is not None else
                        list(range(min_length, min(max_length, 6 if direction == "H" else 7) + 1)))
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
                if remaining is None and (min_length, max_length) == (3, 7):
                    new_length = rng.randint(3, 6 if new_direction == "H" else 7)
                else:
                    possible = ([n for n in remaining if n <= (6 if new_direction == "H" else 7)]
                                if remaining is not None else
                                list(range(min_length, min(max_length, 6 if new_direction == "H" else 7) + 1)))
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


ALL_TEMPLATES = templates()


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
    by_length = {length: [] for length in range(3, 8)}
    for item in source["words"]:
        if item.get("status", "ok") != "ok":
            continue
        word = item["word"]
        if word in excluded:
            continue
        if not 3 <= len(word) <= 7 or word in tiers:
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
             min_length=3, max_length=7, lengths=None,
             min_par=None, max_par=None, extra_moves=5,
             lexicon=None, generation_metadata=None, tiers=None,
             release=False):
    if method not in ("shuffle", "cycles", "target"):
        raise ValueError(
            "Yöntem shuffle, cycles veya target olmalı."
        )

    if family not in ("auto", "freeform", "handmade", "cross", "fork", "chain",
                      "tower", "comb", "bend", "ladder", "bridge",
                      "spine", "star", "fan", "steps"):
        raise ValueError("Geçersiz tahta biçimi.")
    if word_count is not None and not 2 <= word_count <= 6:
        raise ValueError("Kelime sayısı 2–6 arasında olmalı.")
    if not 3 <= min_length <= max_length <= 7:
        raise ValueError("Kelime uzunluğu 3–7 arasında olmalı.")
    if lengths is not None:
        if not 2 <= len(lengths) <= 6 or any(not min_length <= n <= max_length for n in lengths):
            raise ValueError("Uzunluk listesi 2–6 sayı içermeli ve aralığa uymalı.")
        if word_count is not None and word_count != len(lengths):
            raise ValueError("Uzunluk sayısı seçilen kelime sayısına eşit olmalı.")
        word_count = len(lengths)
    if (min_par is not None and min_par < 2) or (max_par is not None and max_par < 2):
        raise ValueError("Par sınırı en az 2 olmalı.")
    if min_par is not None and max_par is not None and min_par > max_par:
        raise ValueError("En küçük par, en büyük par'ı aşamaz.")
    if not 0 <= extra_moves <= 10:
        raise ValueError("Ek hamle hakkı 0–10 arasında olmalı.")
    if release and (family not in ("handmade", "freeform") or word_count not in (4, 5)
                    or min_length != 3 or max_length != 6
                    or min_par != 8 or max_par != 11 or extra_moves != 5):
        raise ValueError("Yayın üretimi GDD sınırlarını kullanmalı.")

    requested_family = family
    if lexicon is None:
        raise ValueError("Üretim için onaylı kelime kaynağı gerekli.")
    words_by_length = lexicon
    available_templates = TEMPLATES
    word_rng = random.Random(derived_seed(seed, "words"))
    if requested_family in ("auto", "freeform"):
        layout_rng = random.Random(derived_seed(seed, "layout"))
        free_count = word_count if word_count is not None else (2, 3, 4, 5, 6)[seed % 5]

        for _ in range(45):
            layout = freeform_template(layout_rng, free_count, min_length, max_length, lengths)
            if layout is None:
                continue
            board = make_board(layout, word_rng, words_by_length)
            if board is None:
                continue
            _, _, _, cells, words, solution = board
            if release and not 15 <= len(cells) <= 20:
                continue
            methods = (method,) if release else ("shuffle", "cycles", "target")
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
            raise RuntimeError("Seçilen koşullarda serbest tahta bulunamadı; sınırları genişlet veya seed değiştir.")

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
            if release and not 15 <= len(cells) <= 20:
                continue

            methods = (method,) if release else ("shuffle", "cycles", "target")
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
        "Bu şekil ve sınırlarla uygun tahta bulunamadı; uzunluk/par aralığını genişlet veya seed değiştir."
    )


# Komut satırı seçeneklerini okuyup tek seviyeyi veya yöntem karşılaştırmasını
# JSON biçiminde standart çıktıya yazar.
def main():
    parser = argparse.ArgumentParser(
        description="Orbit karma seviye ve seeding denemesi"
    )
    parser.add_argument(
        "seed",
        nargs="?",
        type=int,
        default=42,
    )
    parser.add_argument(
        "--method",
        choices=("shuffle", "cycles", "target"),
        default="shuffle",
    )
    parser.add_argument("--word-count", type=int)
    parser.add_argument("--min-length", type=int, default=3)
    parser.add_argument("--max-length", type=int, default=7)
    parser.add_argument("--lengths", help="Virgülle ayrılmış kesin kelime uzunlukları")
    parser.add_argument("--min-par", type=int)
    parser.add_argument("--max-par", type=int)
    parser.add_argument("--extra-moves", type=int, default=5)
    parser.add_argument("--words-file", required=True,
                        help="Onaylı kelimeler ve yakın tarih dışlamaları JSON dosyası")
    parser.add_argument(
        "--compare",
        action="store_true",
    )
    parser.add_argument(
        "--family", choices=("auto", "freeform", "cross", "fork", "chain", "tower",
                             "comb", "bend", "ladder", "bridge", "spine",
                             "star", "fan", "steps"),
        default="auto",
    )
    args = parser.parse_args()
    try:
        lengths = tuple(int(n) for n in args.lengths.split(",")) if args.lengths else None
    except ValueError:
        parser.error("Uzunluklar virgülle ayrılmış tam sayılar olmalı.")
    settings = dict(word_count=args.word_count, min_length=args.min_length,
                    max_length=args.max_length, lengths=lengths,
                    min_par=args.min_par, max_par=args.max_par,
                    extra_moves=args.extra_moves)
    lexicon, tiers, version, excluded_count = load_approved_words(args.words_file)
    settings.update(lexicon=lexicon, tiers=tiers,
                    generation_metadata={
                            "wordListVersion": version,
                            "seed": args.seed,
                            "method": args.method,
                            "generatorVersion": "mixed-v4",
                            "recentWordsExcluded": excluded_count,
            "generatedAt": datetime.now(timezone.utc).isoformat(),
                    })

    if args.compare:
        levels = {
            method: generate(args.seed, method, args.family, **settings)
            for method in ("shuffle", "cycles", "target")
        }

        results = []

        for method, level in levels.items():
            kinds = letter_kinds(
                level["start"],
                level["solution"],
                level["words"],
            )
            gifts = sum(
                a == b
                for a, b in zip(
                    level["start"],
                    level["solution"],
                )
            )
            words = [
                "".join(
                    level["solution"][i]
                    for i in word["cells"]
                )
                for word in level["words"]
            ]

            results.append({
                "method": method,
                "templateId": level["templateId"],
                "words": words,
                "start": level["start"],
                "par": level["par"],
                "gifts": gifts,
                "inWord": kinds["in_word"],
                "elsewhere": kinds["elsewhere"],
            })

        print(json.dumps(
            results,
            ensure_ascii=False,
            indent=2,
        ))
    else:
        level = generate(args.seed, args.method, args.family, **settings)

        print(json.dumps(
            level,
            ensure_ascii=False,
            indent=2,
        ))


if __name__ == "__main__":
    main()
