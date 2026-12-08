import json
import subprocess
import sys
import tempfile
import unittest
from collections import deque
from datetime import date, timedelta
from itertools import permutations
from pathlib import Path

import orbit_level_demo as engine
from generator.cli import (check_candidate, generate_days, push_staging,
                           shape_key, source_for_day)


def brute_force_par(start, target):
    start, target = tuple(start), tuple(target)
    queue = deque([(start, 0)])
    seen = {start}
    while queue:
        board, moves = queue.popleft()
        if board == target:
            return moves
        for left in range(len(board)):
            for right in range(left + 1, len(board)):
                changed = list(board)
                changed[left], changed[right] = changed[right], changed[left]
                value = tuple(changed)
                if value not in seen:
                    seen.add(value)
                    queue.append((value, moves + 1))
    raise AssertionError("Çözüm bulunamadı")


class GeneratorCliTest(unittest.TestCase):
    def setUp(self):
        fixture = Path(__file__).resolve().parents[2] / "backend" / "test-fixtures" / "demo-words.json"
        words = json.loads(fixture.read_text(encoding="utf-8"))["words"]
        self.snapshot = {"words": [
            {"word": word, "tier": 1} for word in words if len(word) <= 6
        ], "levels": []}

    def test_three_release_candidates_follow_gdd_and_repeat_rule(self):
        day = date(2026, 12, 5)
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            files = generate_days(day, 1, self.snapshot, output)
            self.assertEqual(3, len(files))
            for filename in files:
                level = json.loads((output / filename).read_text(encoding="utf-8"))
                self.assertEqual(day.isoformat(), level["date"])
                self.assertEqual(5, level["budget"] - level["par"])
                self.assertEqual("mixed-v4", level["generation"]["generatorVersion"])
                self.assertEqual(level["generation"]["words"], check_candidate(level))

            # Üretim zamanı değişebilir; aynı kaynak aynı tahtaları ve başlangıçları verir.
            with tempfile.TemporaryDirectory() as second_directory:
                second = Path(second_directory)
                generate_days(day, 1, self.snapshot, second)
                for filename in files:
                    first_level = json.loads((output / filename).read_text(encoding="utf-8"))
                    second_level = json.loads((second / filename).read_text(encoding="utf-8"))
                    self.assertEqual(first_level["solution"], second_level["solution"])
                    self.assertEqual(first_level["start"], second_level["start"])

    def test_generate_and_check_commands(self):
        day = date(2026, 12, 5)
        cli = Path(__file__).resolve().parents[1] / "cli.py"
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            snapshot = root / "snapshot.json"
            snapshot.write_text(json.dumps(self.snapshot, ensure_ascii=False), encoding="utf-8")
            result = subprocess.run([sys.executable, str(cli), "generate",
                "--from", day.isoformat(), "--days", "1", "--snapshot",
                str(snapshot), "--output", str(root / "output")],
                capture_output=True, text=True, check=False)
            self.assertEqual(0, result.returncode, result.stderr)
            candidates = sorted((root / "output").glob("*.json"))
            self.assertEqual(3, len(candidates))
            checked = subprocess.run([sys.executable, str(cli), "check",
                *(str(path) for path in candidates)], capture_output=True,
                text=True, check=False)
            self.assertEqual(0, checked.returncode, checked.stderr)

    def test_variation_generates_distinct_shapes(self):
        day = date(2026, 12, 5)
        batches = []
        with tempfile.TemporaryDirectory() as directory:
            for index, variation in enumerate(("shapes-a", "shapes-a", "shapes-b")):
                output = Path(directory) / str(index)
                files = generate_days(day, 1, self.snapshot, output, variation)
                levels = [json.loads((output / name).read_text(encoding="utf-8"))
                          for name in files]
                shapes = [tuple((cell["x"], cell["y"]) for cell in level["cells"])
                          for level in levels]
                self.assertEqual(3, len(set(shapes)))
                self.assertGreaterEqual(sum(level["templateId"].startswith("freeform-")
                                            for level in levels), 2)
                for level in levels:
                    check_candidate(level)
                batches.append([(level["templateId"], shape)
                                for level, shape in zip(levels, shapes)])
        self.assertEqual(batches[0], batches[1])
        self.assertNotEqual(batches[0], batches[2])

    def test_next_batch_excludes_previous_shapes(self):
        day = date(2026, 12, 5)
        with tempfile.TemporaryDirectory() as directory:
            first_output = Path(directory) / "first"
            first_files = generate_days(day, 1, self.snapshot, first_output, "first")
            first = [json.loads((first_output / name).read_text(encoding="utf-8"))
                     for name in first_files]
            previous = [[[cell["x"], cell["y"]] for cell in level["cells"]]
                        for level in first]
            second_output = Path(directory) / "second"
            second_files = generate_days(day, 1, self.snapshot, second_output,
                                         "second", previous)
            second = [json.loads((second_output / name).read_text(encoding="utf-8"))
                      for name in second_files]
        first_shapes = {shape_key(shape) for shape in previous}
        second_shapes = [shape_key((cell["x"], cell["y"]) for cell in level["cells"])
                         for level in second]
        self.assertEqual(3, len(set(second_shapes)))
        self.assertTrue(first_shapes.isdisjoint(second_shapes))
        self.assertEqual(shape_key(((0, 0), (1, 0), (1, 1))),
                         shape_key(((0, 0), (0, 1), (1, 0))))

    def test_recent_published_words_are_excluded(self):
        day = date(2026, 12, 5)
        self.snapshot["words"].append({"word": "ZOR", "tier": 1,
                                       "status": "pending"})
        self.snapshot["levels"] = [{"date": (day - timedelta(days=2)).isoformat(),
            "solution": ["A", "N", "A"],
            "words": [{"cells": [0, 1, 2]}]}]
        lexicon, _, _, count = source_for_day(self.snapshot, day)
        self.assertNotIn("ANA", lexicon[3])
        self.assertNotIn("ZOR", lexicon[3])
        self.assertEqual(1, count)

    def test_push_rejects_non_staging_destination_before_network(self):
        with self.assertRaisesRegex(ValueError, "staging"):
            push_staging([], "https://api.example.com", "token")

    def test_exact_par_matches_independent_bfs_with_repeated_letters(self):
        cases = [
            ("AAB", "ABA"), ("AABB", "BBAA"),
            ("ABACA", "CAAAB"), ("AABCBC", "CBCAAB"),
            ("İİPEK", "PEKİİ"),
        ]
        for start, target in cases:
            with self.subTest(start=start, target=target):
                self.assertEqual(brute_force_par(start, target),
                                 engine.exact_par(start, target))
        for target in ("AABC", "AABBC", "AABBCC"):
            for start in set(permutations(target)):
                with self.subTest(start=start, target=target):
                    self.assertEqual(brute_force_par(start, target),
                                     engine.exact_par(start, target))


if __name__ == "__main__":
    unittest.main()
