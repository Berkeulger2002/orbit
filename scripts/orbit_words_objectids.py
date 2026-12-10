#!/usr/bin/env python3
"""Convert legacy string word _id values to BSON ObjectId without changing word fields.

Requires ORBIT_MONGODB_URI with a database name and a MongoDB replica set.
Dry run by default; --apply performs one atomic transaction per word.
"""

import argparse
import os
import sys

from bson import ObjectId
from pymongo import MongoClient


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apply", action="store_true", help="Taşımayı uygula")
    args = parser.parse_args(argv)
    uri = os.environ.get("ORBIT_MONGODB_URI")
    if not uri:
        parser.error("ORBIT_MONGODB_URI gerekli")

    with MongoClient(uri, serverSelectionTimeoutMS=5000) as client:
        database = client.get_default_database()
        if database is None:
            parser.error("Bağlantı adresinde veritabanı adı gerekli")
        words = database["words"]
        ids = [doc["_id"] for doc in words.find({}, {"_id": 1})]
        legacy = [value for value in ids if isinstance(value, str)]
        unexpected = [value for value in ids
                      if not isinstance(value, (str, ObjectId))]
        if unexpected:
            parser.error("Beklenmeyen _id türü var; veriler değiştirilmedi")
        print(f"Kayıt: {len(ids)}, metin _id: {len(legacy)}, ObjectId: {len(ids) - len(legacy)}")
        if not args.apply or not legacy:
            return 0

        converted = 0
        for old_id in legacy:
            def move(session):
                original = words.find_one({"_id": old_id}, session=session)
                if original is None:
                    return False
                replacement = dict(original)
                replacement["_id"] = ObjectId()
                if words.delete_one({"_id": old_id}, session=session).deleted_count != 1:
                    raise RuntimeError("Eski kayıt silinemedi")
                words.insert_one(replacement, session=session)
                saved = words.find_one({"_id": replacement["_id"]}, session=session)
                if saved != replacement:
                    raise RuntimeError("Taşınan kayıt doğrulanamadı")
                return True

            with client.start_session() as session:
                if session.with_transaction(move):
                    converted += 1

        remaining = words.count_documents({"_id": {"$type": "string"}})
        final_count = words.count_documents({})
        if remaining or final_count != len(ids):
            raise RuntimeError("Son kontrol başarısız: kayıt sayısı veya _id türü uyuşmuyor")
        print(f"Taşındı: {converted}; toplam kayıt: {final_count}; metin _id: {remaining}")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as error:
        print(f"Hata: {error}", file=sys.stderr)
        sys.exit(1)
