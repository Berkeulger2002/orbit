import json
import unittest
from collections import Counter
from pathlib import Path

from generator.cli import letter_kinds


CASES = json.loads(
    (Path(__file__).resolve().parents[2] / "backend" / "test-fixtures" / "state-cases.json")
    .read_text(encoding="utf-8")
)


class SharedStateCasesTest(unittest.TestCase):
    def test_generator_uses_the_same_word_state_counts_as_the_frontend(self):
        for case in CASES:
            with self.subTest(case=case["name"]):
                expected = Counter(case["states"])
                actual = letter_kinds(
                    case["start"], case["solution"], case["words"]
                )
                self.assertEqual(expected["IN_WORD"], actual["in_word"])
                self.assertEqual(expected["ELSEWHERE"], actual["elsewhere"])


if __name__ == "__main__":
    unittest.main()
