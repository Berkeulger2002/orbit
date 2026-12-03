import sys
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
from orbit_approve_reviewed_words import mongo_script, reviewed_words


class ReviewedWordsTest(unittest.TestCase):
    def test_review_covers_entire_curated_source(self):
        source, approved, pending = reviewed_words(
            ROOT / "words" / "orbit-curated-v1.tsv",
            ROOT / "words" / "orbit-curated-v1-review.json")
        self.assertEqual("orbit-curated-v1", source)
        self.assertEqual(617, len(approved) + len(pending))
        self.assertEqual(590, len(approved))
        self.assertEqual(27, len(pending))

    def test_approval_only_targets_pending_words_from_same_source(self):
        script = mongo_script("orbit-curated-v1", ["İPEK"], True)
        self.assertIn("status:'pending'", script)
        self.assertIn("source,word:{$in:approved}", script)
        self.assertIn("status:'ok'", script)


if __name__ == "__main__":
    unittest.main()
