#!/usr/bin/env python3
"""Approve only explicitly reviewed, still-pending words from one source."""

import argparse
import csv
import json
import subprocess
import sys
from pathlib import Path

from orbit_import_words import normalize_word


def reviewed_words(source_path, review_path):
    with source_path.open(encoding="utf-8") as handle:
        source_rows = list(csv.DictReader(handle, delimiter="\t"))
    review = json.loads(review_path.read_text(encoding="utf-8"))
    source = review["source"]
    if not source or any(row["source"] != source for row in source_rows):
        raise ValueError("Kaynak kimliği uyuşmuyor")
    available = {normalize_word(row["word"]) for row in source_rows}
    approved = [normalize_word(word) for word in review["approved"]]
    pending = [normalize_word(word) for word in review["pendingReview"]]
    if (len(approved) != len(set(approved))
            or len(pending) != len(set(pending))
            or set(approved) & set(pending)
            or set(approved) | set(pending) != available):
        raise ValueError("İnceleme listesi kaynak kelimeleri tam ve benzersiz kapsamalı")
    return source, approved, pending


def mongo_script(source, approved, apply):
    source_json = json.dumps(source, ensure_ascii=True)
    words_json = json.dumps(approved, ensure_ascii=True)
    return """
const source = %s, approved = %s;
const words = db.getCollection('words');
const filter = {langCode:'tr',source,word:{$in:approved},status:'pending'};
const eligible = words.countDocuments(filter);
let modified = 0;
if (%s && eligible) {
  modified = words.updateMany(filter, {$set:{status:'ok',blockReason:null,
    updatedAt:new Date()}}).modifiedCount;
}
printjson({reviewed:approved.length,eligible,modified,apply:%s});
""" % (source_json, words_json, str(apply).lower(), str(apply).lower())


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, required=True)
    parser.add_argument("--review", type=Path, required=True)
    parser.add_argument("--apply", action="store_true")
    parser.add_argument("--database", default="orbit")
    parser.add_argument("--container", default="orbit-mongo-rs")
    args = parser.parse_args(argv)
    if not args.database.replace("_", "").isalnum():
        parser.error("database yalnızca harf, sayı ve alt çizgi içermeli")
    try:
        source, approved, pending = reviewed_words(args.source, args.review)
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError) as error:
        parser.error(str(error))
    print(json.dumps({"source": source, "reviewed": len(approved),
                      "pendingReview": len(pending), "apply": args.apply},
                     ensure_ascii=False))
    command = ["docker", "exec", "-i", args.container, "mongosh",
               args.database, "--quiet", "--file", "/dev/stdin"]
    result = subprocess.run(command, input=mongo_script(source, approved,
                            args.apply), text=True, capture_output=True,
                            check=False)
    if result.returncode:
        print(result.stderr or result.stdout, file=sys.stderr)
    else:
        print(result.stdout.strip())
    return result.returncode


if __name__ == "__main__":
    sys.exit(main())
