"""Load approved words and exclude recently published level words."""

from datetime import timedelta
import hashlib
import json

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
