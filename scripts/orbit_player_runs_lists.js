// player-runs içindeki eski numara->olay nesnelerini sıralı dizilere çevirir.
// Varsayılan önizlemedir; ORBIT_APPLY=1 yazma işlemini açar.
const collection = db.getCollection("player-runs");
const apply = process.env.ORBIT_APPLY === "1";

for (const spec of [
  { old: "movesByIndex", next: "moves", index: "index", value: "elapsedMs" },
  { old: "wordsByMove", next: "completedWords", index: "moveIndex", value: "wordIds" }
]) {
  const mixed = collection.countDocuments({
    [spec.old]: { $exists: true }, [spec.next]: { $exists: true }
  });
  if (mixed) throw Error(`${spec.old}: ${mixed} belgede eski ve yeni alan birlikte var; işlem durdu`);
  const filter = { [spec.old]: { $exists: true }, [spec.next]: { $exists: false } };
  const count = collection.countDocuments(filter);
  print(`${spec.old} -> ${spec.next}: ${count} belge`);
  if (!apply || count === 0) continue;
  const item = { [spec.index]: { $toInt: "$$entry.k" },
    [spec.value]: `$$entry.v.${spec.value}`, occurredAt: "$$entry.v.occurredAt" };
  const items = { $map: { input: { $objectToArray: `$${spec.old}` },
    as: "entry", in: item } };
  const result = collection.updateMany(filter, [
    { $set: { [spec.next]: { $sortArray: { input: items,
      sortBy: { [spec.index]: 1 } } } } },
    { $unset: spec.old }
  ]);
  print(`Dönüştürülen: ${result.modifiedCount}`);
}

if (!apply) print("Önizleme tamamlandı. Yazmak için ORBIT_APPLY=1 kullanın.");
