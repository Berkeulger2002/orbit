#!/usr/bin/env python3
"""Convert existing users statistics from BSON Int64 to Int32."""

import argparse
import os

from bson.int64 import Int64
from pymongo import MongoClient, UpdateOne


COUNTERS = ("played", "solved", "currentStreak", "bestStreak")
MIN_INT32 = -(2 ** 31)
MAX_INT32 = 2 ** 31 - 1


def as_int32(value, field):
    number = int(value)
    if not MIN_INT32 <= number <= MAX_INT32:
        raise ValueError(f"{field} Int32 aralığı dışında: {number}")
    return number


def changes_for(document):
    changes = {}
    for field in COUNTERS:
        value = document.get(field)
        if isinstance(value, Int64):
            changes[field] = as_int32(value, field)

    distribution = document.get("distribution")
    if distribution is not None:
        if not isinstance(distribution, dict):
            raise ValueError("distribution bir nesne olmalı")
        converted = {
            key: as_int32(value, f"distribution.{key}")
            if isinstance(value, Int64) else value
            for key, value in distribution.items()
        }
        if any(isinstance(value, Int64) for value in distribution.values()):
            changes["distribution"] = converted
    return changes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Dönüşümü MongoDB'ye yaz")
    args = parser.parse_args()
    uri = os.environ.get("ORBIT_MONGODB_URI")
    if not uri:
        parser.error("ORBIT_MONGODB_URI gerekli")

    with MongoClient(uri, serverSelectionTimeoutMS=5000) as client:
        users = client.get_default_database()["users"]
        operations = []
        total = 0
        projection = {field: 1 for field in (*COUNTERS, "distribution")}
        for document in users.find({}, projection):
            total += 1
            changes = changes_for(document)
            if changes:
                expected = {field: document[field] for field in projection
                            if field in document}
                operations.append(UpdateOne(
                    {"_id": document["_id"], **expected},
                    {"$set": changes},
                ))

        print(f"users: {total}, dönüştürülecek: {len(operations)}")
        if args.apply and operations:
            result = users.bulk_write(operations, ordered=False)
            print(f"Güncellenen: {result.modified_count}")
            if result.modified_count != len(operations):
                raise RuntimeError("Bazı kayıtlar eşzamanlı değişti; komutu yeniden çalıştırın")
        elif not args.apply:
            print("Önizleme tamamlandı; yazmak için --apply kullanın")


if __name__ == "__main__":
    main()
