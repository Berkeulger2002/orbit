"""Assemble and generate daily release candidates."""

from datetime import datetime, timedelta, timezone
import hashlib
import json
import random

from generator.checks import check_candidate, shape_key
from generator.fill import make_board
from generator.scramble import choose_start, derived_seed
from generator.templates import TEMPLATES, freeform_template
from generator.words import source_for_day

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
