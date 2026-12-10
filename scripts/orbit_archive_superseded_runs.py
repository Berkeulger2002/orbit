#!/usr/bin/env python3
"""Archive superseded runs that collide with an active run's unique key."""

import argparse
import os

from pymongo import MongoClient


ARCHIVE_COLLECTION = "legacy-superseded-runs"


def duplicate_groups(runs):
    return runs.aggregate([
        {"$group": {
            "_id": {"userId": "$userId", "date": "$date", "revision": "$revision"},
            "count": {"$sum": 1},
        }},
        {"$match": {"count": {"$gt": 1}}},
    ])


def plan_archive(runs):
    candidates = []
    groups = 0
    for group in duplicate_groups(runs):
        groups += 1
        key = group["_id"]
        if any(key.get(field) is None for field in ("userId", "date", "revision")):
            raise ValueError(f"Kimliği eksik çakışan oyun grubu: {key}")
        documents = list(runs.find(key))
        active = [run for run in documents if run.get("superseded") is not True]
        if len(active) != 1 or len(documents) != group["count"]:
            raise ValueError(f"Tek etkin oyun seçilemeyen grup: {key}")
        candidates.extend(run for run in documents if run.get("superseded") is True)
    return groups, candidates


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Eski kayıtları arşive taşı")
    args = parser.parse_args()
    uri = os.environ.get("ORBIT_MONGODB_URI")
    if not uri:
        parser.error("ORBIT_MONGODB_URI gerekli")

    with MongoClient(uri, serverSelectionTimeoutMS=5000) as client:
        database = client.get_default_database()
        runs = database["runs"]
        archived = database[ARCHIVE_COLLECTION]
        groups, candidates = plan_archive(runs)
        print(f"Çakışan grup: {groups}; arşivlenecek eski oyun: {len(candidates)}")
        if not args.apply:
            print("Önizleme tamamlandı; taşımak için --apply kullanın")
            return

        moved = 0
        for run in candidates:
            run_id = run["_id"]
            previous = archived.find_one({"_id": run_id})
            if previous is None:
                archived.insert_one(run)
            elif previous != run:
                raise RuntimeError(f"Arşivde farklı içerikli kayıt var: {run_id}")
            if archived.find_one({"_id": run_id}) != run:
                raise RuntimeError(f"Arşiv kopyası doğrulanamadı: {run_id}")

            deleted = runs.delete_one({
                "_id": run_id,
                "userId": run["userId"],
                "date": run["date"],
                "revision": run["revision"],
                "superseded": True,
            })
            if deleted.deleted_count != 1:
                raise RuntimeError(f"Eski oyun değişmiş; yeniden inceleyin: {run_id}")
            moved += 1

        remaining, _ = plan_archive(runs)
        print(f"Taşınan: {moved}; kalan çakışan grup: {remaining}")
        if remaining:
            raise RuntimeError("Çakışmaların bir bölümü kaldı")


if __name__ == "__main__":
    main()
