#!/usr/bin/env python3
"""Import local word files without replacing an editor's status or block reason.

Dry run by default. --apply writes to the selected MongoDB database through
the local Docker Mongo container's mongosh. Input order defines source priority.
"""

import argparse
import csv
import json
import subprocess
import sys
import unicodedata
from pathlib import Path

ALPHABET = set("ABCÇDEFGĞHIİJKLMNOÖPRSŞTUÜVYZ")
TURKISH_UPPER = str.maketrans({"i": "İ", "ı": "I"})


def normalize_word(value):
    if not isinstance(value, str):
        raise ValueError("word metin olmalı")
    word = unicodedata.normalize("NFC", value.strip().translate(TURKISH_UPPER).upper())
    if not 2 <= len(word) <= 32 or any(letter not in ALPHABET for letter in word):
        raise ValueError("Geçersiz Türkçe kelime: {!r}".format(value))
    return word


def optional_int(value, label, minimum, maximum=None):
    if value is None or str(value).strip() == "":
        return None
    try:
        number = int(value)
    except (TypeError, ValueError) as error:
        raise ValueError("{} tam sayı olmalı".format(label)) from error
    if number < minimum or (maximum is not None and number > maximum):
        raise ValueError("{} sınır dışında".format(label))
    return number


def source_rows(path):
    suffix = path.suffix.lower()
    if suffix in (".csv", ".tsv"):
        with path.open(encoding="utf-8-sig", newline="") as handle:
            sample = handle.read(2048)
            handle.seek(0)
            try:
                delimiter = "\t" if suffix == ".tsv" else csv.Sniffer().sniff(
                    sample, delimiters=",;\t").delimiter
            except csv.Error:
                delimiter = ","
            yield from csv.DictReader(handle, delimiter=delimiter)
    elif suffix == ".jsonl":
        with path.open(encoding="utf-8-sig") as handle:
            for line in handle:
                if line.strip():
                    yield json.loads(line)
    elif suffix == ".json":
        with path.open(encoding="utf-8-sig") as handle:
            data = json.load(handle)
        if isinstance(data, dict):
            data = data.get("words")
        if not isinstance(data, list):
            raise ValueError("JSON bir kelime listesi içermeli")
        yield from data
    else:
        raise ValueError("Desteklenmeyen dosya türü: {}".format(path))


def normalized_rows(paths):
    words = {}
    for path in paths:
        for number, raw in enumerate(source_rows(path), 1):
            if isinstance(raw, str):
                raw = {"word": raw}
            if not isinstance(raw, dict):
                raise ValueError("{}:{} kelime satırı nesne olmalı".format(path, number))
            try:
                lang = raw.get("langCode", raw.get("lang", "tr"))
                if lang != "tr":
                    raise ValueError("Şimdilik yalnızca tr dili destekleniyor")
                word = normalize_word(raw.get("word", raw.get("kelime")))
                rank = optional_int(raw.get("rank", raw.get("frequencyRank")),
                                    "rank", 1)
                tier = optional_int(raw.get("tier"), "tier", 1, 3)
                pos = raw.get("pos") or None
                source = raw.get("source") or path.stem
                if not isinstance(source, str) or not source.strip():
                    raise ValueError("source boş olamaz")
                if pos is not None and not isinstance(pos, str):
                    raise ValueError("pos metin olmalı")
                words.setdefault(word, {
                    "word": word, "langCode": "tr", "length": len(word),
                    "rank": rank, "tier": tier, "pos": pos,
                    "source": source.strip(),
                })
            except ValueError as error:
                raise ValueError("{}:{} {}".format(path, number, error)) from error
    return [words[word] for word in sorted(words)]


def mongo_script(rows):
    data = json.dumps(rows, ensure_ascii=True, separators=(",", ":"))
    return """
const rows = %s;
const words = db.getCollection('words');
let created = 0, updated = 0, unchanged = 0;
for (let offset = 0; offset < rows.length; offset += 500) {
  const batch = rows.slice(offset, offset + 500);
  const existing = new Map(words.find({langCode: 'tr',
    word: {$in: batch.map(row => row.word)}}).toArray()
    .map(row => [row.word, row]));
  const operations = [];
  for (const row of batch) {
    const old = existing.get(row.word);
    if (!old) {
      operations.push({updateOne: {filter: {langCode: 'tr', word: row.word},
        update: {$setOnInsert: {_id: 'tr:' + row.word,
          ...row, status: 'pending', blockReason: null,
          updatedAt: new Date()}}, upsert: true}});
    } else if (['length', 'rank', 'tier', 'pos', 'source']
        .some(field => (old[field] ?? null) !== (row[field] ?? null))) {
      operations.push({updateOne: {filter: {_id: old._id},
        update: {$set: {length: row.length, rank: row.rank,
          tier: row.tier, pos: row.pos, source: row.source,
          updatedAt: new Date()}}}});
    } else {
      unchanged++;
    }
  }
  if (operations.length) {
    const result = words.bulkWrite(operations, {ordered: false});
    created += result.upsertedCount;
    updated += result.modifiedCount;
  }
}
printjson({created, updated, unchanged, total: rows.length});
""" % data


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, action="append", required=True,
                        help="CSV, TSV, JSON veya JSONL; birden çok kez verilebilir")
    parser.add_argument("--apply", action="store_true",
                        help="Varsayılan kuru çalıştırma yerine MongoDB'ye yaz")
    parser.add_argument("--database", default="orbit")
    parser.add_argument("--container", default="orbit-mongo-rs")
    args = parser.parse_args(argv)
    if not args.database.replace("_", "").isalnum():
        parser.error("database yalnızca harf, sayı ve alt çizgi içermeli")
    try:
        rows = normalized_rows(args.source)
    except (OSError, ValueError, csv.Error, json.JSONDecodeError) as error:
        parser.error(str(error))
    print(json.dumps({"total": len(rows), "apply": args.apply,
                      "sources": [str(path) for path in args.source]},
                     ensure_ascii=False))
    if not args.apply:
        return 0
    if not rows:
        parser.error("Boş kelime listesi içeri alınmaz")
    command = ["docker", "exec", "-i", args.container, "mongosh",
               args.database, "--quiet", "--file", "/dev/stdin"]
    result = subprocess.run(command, input=mongo_script(rows), text=True,
                            capture_output=True, check=False)
    if result.returncode:
        print(result.stderr or result.stdout, file=sys.stderr)
    else:
        print(result.stdout.strip())
    return result.returncode


if __name__ == "__main__":
    sys.exit(main())
