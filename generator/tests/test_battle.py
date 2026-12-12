import copy
import csv
import json
from collections import Counter
from itertools import combinations
from pathlib import Path
import subprocess
import sys
import tempfile
from types import ModuleType
import unittest
from unittest.mock import MagicMock, patch

from generator.battle import (BattleConfig, approved_word_pool,
                              check_battle_candidate, generate_batch,
                              generate_battle, identities, mongo_word_snapshot)


ROOT = Path(__file__).resolve().parents[2]


def reviewed_snapshot():
    approved = set(json.loads((ROOT / "words/orbit-curated-v1-review.json")
                              .read_text(encoding="utf-8"))["approved"])
    with (ROOT / "words/orbit-curated-v1.tsv").open(
            encoding="utf-8-sig", newline="") as handle:
        words = [{"word": row["word"], "tier": int(row["tier"]),
                  "status": "ok" if row["word"] in approved else "pending"}
                 for row in csv.DictReader(handle, delimiter="\t")]
    return {"words": words}


class BattleGeneratorTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.snapshot = reviewed_snapshot()

    def test_local_batch_is_diverse_reproducible_and_playable(self):
        first = generate_batch(42, self.snapshot, 3)
        second = generate_batch(42, self.snapshot, 3)
        approved = set(approved_word_pool(self.snapshot)[1])
        self.assertEqual(first, second)
        self.assertEqual(3, len({level["shapeHash"] for level in first}))
        self.assertEqual(3, len({level["puzzleHash"] for level in first}))
        for level in first:
            with self.subTest(hash=level["levelHash"][:8]):
                self.assertLessEqual(level["cols"], 6)
                self.assertLessEqual(level["rows"], 6)
                self.assertTrue(18 <= len(level["cells"]) <= 25)
                self.assertTrue(5 <= len(level["words"]) <= 7)
                self.assertTrue(set(check_battle_candidate(level)) <= approved)

    def test_admin_batch_requires_exact_six_by_six(self):
        config = BattleConfig(min_word_length=3, max_two_letter_words=0,
                              layout_attempts=600, exact_6x6=True)
        level = generate_batch(42, self.snapshot, 1, config)[0]
        self.assertEqual((6, 6), (level["cols"], level["rows"]))
        self.assertTrue(18 <= len(level["cells"]) <= 25)
        self.assertTrue(5 <= len(level["words"]) <= 7)
        check_battle_candidate(level, config)

    def test_packaged_demo_pool_is_valid_and_has_unique_puzzles(self):
        files = sorted((ROOT / "backend/src/main/resources/battle/pool").glob("*.json"))
        self.assertEqual(len(files), 100)
        puzzles = set()
        shapes = set()
        word_sets = []
        word_usage = Counter()
        approved = set(approved_word_pool(self.snapshot)[1])
        for path in files:
            package = json.loads(path.read_text(encoding="utf-8"))
            level = {**package["level"], "gameType": "BATTLE",
                     "ruleVersion": "battle-v1", "generation": {}}
            self.assertEqual((6, 6), (level["cols"], level["rows"]))
            level.update(identities(level))
            self.assertEqual(package["puzzleHash"], level["puzzleHash"])
            self.assertEqual(package["shapeHash"], level["shapeHash"])
            words = set(check_battle_candidate(level))
            self.assertTrue(words <= approved)
            word_sets.append(words)
            word_usage.update(words)
            puzzles.add(level["puzzleHash"])
            shapes.add(level["shapeHash"])
        self.assertEqual(len(files), len(puzzles))
        self.assertEqual(len(files), len(shapes))
        self.assertLessEqual(max(len(a & b) for a, b in combinations(word_sets, 2)), 2)
        self.assertLessEqual(max(word_usage.values()), 10)

    def test_puzzle_identity_ignores_scramble_and_seed(self):
        level = generate_battle(7, self.snapshot)
        variant = copy.deepcopy(level)
        variant["start"][0], variant["start"][1] = (
            variant["start"][1], variant["start"][0])
        variant["generation"]["seed"] = 987
        original_hashes = identities(level)
        variant_hashes = identities(variant)
        self.assertEqual(original_hashes["shapeHash"], variant_hashes["shapeHash"])
        self.assertEqual(original_hashes["puzzleHash"], variant_hashes["puzzleHash"])
        self.assertNotEqual(original_hashes["levelHash"], variant_hashes["levelHash"])

        shifted = copy.deepcopy(level)
        for cell in shifted["cells"]:
            cell["x"] += 2
            cell["y"] += 3
        self.assertEqual(original_hashes, identities(shifted))
        changed = copy.deepcopy(level)
        changed["solution"][0] = "Z" if level["solution"][0] != "Z" else "A"
        self.assertNotEqual(original_hashes["puzzleHash"], identities(changed)["puzzleHash"])

    def test_two_letter_words_are_supported_but_limited(self):
        snapshot = copy.deepcopy(self.snapshot)
        snapshot["words"].extend({"word": word, "tier": 1, "status": "ok"}
                                 for word in ("AT", "SU", "İL", "EL", "ON", "BU", "OZ"))
        found = None
        for seed in range(12):
            level = generate_battle(seed, snapshot)
            if any(len(word["cells"]) == 2 for word in level["words"]):
                found = level
                break
        self.assertIsNotNone(found)
        self.assertLessEqual(sum(len(word["cells"]) == 2
                                 for word in found["words"]), 2)
        check_battle_candidate(found)

    def test_invalid_grid_par_or_identity_is_rejected(self):
        level = generate_battle(8, self.snapshot)
        bad = copy.deepcopy(level)
        bad["rows"] = 7
        with self.assertRaisesRegex(ValueError, "6×6"):
            check_battle_candidate(bad)
        bad = copy.deepcopy(level)
        bad["par"] += 1
        with self.assertRaisesRegex(ValueError, "par"):
            check_battle_candidate(bad)
        bad = copy.deepcopy(level)
        bad["puzzleHash"] = "wrong"
        with self.assertRaisesRegex(ValueError, "kimlikleri"):
            check_battle_candidate(bad)

    def test_only_approved_normalized_words_enter_the_pool(self):
        by_length, tiers, version = approved_word_pool({"words": [
            {"word": "il", "status": "ok", "tier": 1},
            {"word": "İL", "status": "ok", "tier": 2},
            {"word": "şehir", "status": "pending", "tier": 1},
            {"word": "a b", "status": "ok", "tier": 1},
        ]})
        self.assertEqual(["İL"], by_length[2])
        self.assertEqual(1, tiers["İL"])
        self.assertTrue(version.startswith("battle-words-"))

    def test_mongo_snapshot_reads_approved_two_to_six_letter_words(self):
        pymongo = ModuleType("pymongo")
        pymongo.MongoClient = MagicMock()
        words = pymongo.MongoClient.return_value.__enter__.return_value\
            .get_default_database.return_value.__getitem__.return_value
        words.find.return_value = [{"word": "İL", "status": "ok", "tier": 1}]
        with patch.dict(sys.modules, {"pymongo": pymongo}):
            snapshot = mongo_word_snapshot("mongodb://example.invalid/orbit")
        self.assertEqual("İL", snapshot["words"][0]["word"])
        self.assertEqual({"$gte": 2, "$lte": 6},
                         words.find.call_args.args[0]["length"])
        self.assertEqual("ok", words.find.call_args.args[0]["status"])

    def test_cli_generates_and_checks_local_candidates(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            snapshot = root / "words.json"
            snapshot.write_text(json.dumps(self.snapshot, ensure_ascii=False),
                                encoding="utf-8")
            output = root / "levels"
            cli = ROOT / "generator/battle.py"
            generated = subprocess.run([sys.executable, str(cli), "generate",
                    "--seed", "42", "--count", "2", "--snapshot", str(snapshot),
                    "--output", str(output)], capture_output=True, text=True)
            self.assertEqual(0, generated.returncode, generated.stderr)
            files = sorted(output.glob("*.json"))
            self.assertEqual(2, len(files))
            checked = subprocess.run([sys.executable, str(cli), "check",
                                      *(str(path) for path in files)],
                                     capture_output=True, text=True)
            self.assertEqual(0, checked.returncode, checked.stderr)


if __name__ == "__main__":
    unittest.main()
