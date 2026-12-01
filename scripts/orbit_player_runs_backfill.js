// Mevcut kayıtları koruyarak Compass için player-runs okuma görünümünü kurar.
// Yeniden çalıştırılabilir; aynı (_id, alan) değerleri günceller.
const target = db.getCollection("player-runs");
target.createIndex(
  { userId: 1, date: -1, retryNumber: -1 },
  { name: "player_runs_user_history" }
);

function key(row, retryNumber) {
  return `${row.userId}:${row.date}:${retryNumber}`;
}

function valid(row) {
  return typeof row.userId === "string" && row.userId.length > 0 &&
    typeof row.date === "string" && row.date.length > 0;
}

function copyIfPresent(set, destination, source, field) {
  if (Object.prototype.hasOwnProperty.call(source, field)) {
    set[destination] = source[field];
  }
}

function writeBatch(name, transform) {
  let operations = [];
  let processed = 0;
  let skipped = 0;
  function flush() {
    if (operations.length === 0) return;
    target.bulkWrite(operations, { ordered: false });
    operations = [];
  }
  db.getCollection(name).find().batchSize(250).forEach(row => {
    if (!valid(row)) { skipped++; return; }
    const result = transform(row);
    if (!result) { skipped++; return; }
    const { retryNumber, set } = result;
    operations.push({ updateOne: {
      filter: { _id: key(row, retryNumber) },
      update: {
        $setOnInsert: {
          schemaVersion: 1, langCode: "tr",
          userId: row.userId, date: row.date, retryNumber
        },
        $set: set
      },
      upsert: true
    }});
    processed++;
    if (operations.length >= 500) flush();
  });
  flush();
  print(`${name}: işlenen ${processed}, atlanan ${skipped}`);
}

writeBatch("attempts", row => {
  const set = { "result.status": row.status };
  for (const field of ["puzzleId", "revision", "startedAt", "finishedAt",
                       "platform", "appVersion"]) {
    copyIfPresent(set, field, row, field);
  }
  for (const field of ["verified", "movesLeft", "durationSec", "extraMoves", "swaps"]) {
    copyIfPresent(set, `result.${field}`, row, field);
  }
  return { retryNumber: 0, set };
});

writeBatch("retry-runs", row => {
  if (!Number.isInteger(row.retryNumber) || row.retryNumber < 1) return null;
  const set = { "result.status": row.status };
  for (const field of ["puzzleId", "revision", "startedAt", "finishedAt"]) {
    copyIfPresent(set, field, row, field);
  }
  for (const field of ["verified", "movesLeft", "durationSec", "swaps"]) {
    copyIfPresent(set, `result.${field}`, row, field);
  }
  return { retryNumber: row.retryNumber, set };
});

writeBatch("game-analytics-moves", row => {
  if (!Number.isInteger(row.moveIndex) || row.moveIndex < 1 || row.moveIndex > 100) return null;
  const set = {
    [`movesByIndex.${row.moveIndex}`]: {
      elapsedMs: row.elapsedMs, occurredAt: row.occurredAt
    }
  };
  copyIfPresent(set, "puzzleId", row, "puzzleId");
  return { retryNumber: row.retryNumber ?? 0, set };
});

writeBatch("game-analytics-events", row => {
  if (!Number.isInteger(row.moveIndex) || row.moveIndex < 1 || row.moveIndex > 100) return null;
  const set = {
    [`wordsByMove.${row.moveIndex}`]: {
      wordIds: row.wordIds, occurredAt: row.occurredAt
    }
  };
  copyIfPresent(set, "puzzleId", row, "puzzleId");
  copyIfPresent(set, "revision", row, "revision");
  return { retryNumber: row.retryNumber ?? 0, set };
});

writeBatch("game-analytics-excitement", row => {
  const set = {};
  copyIfPresent(set, "puzzleId", row, "puzzleId");
  copyIfPresent(set, "rating.excitement", row, "excitement");
  copyIfPresent(set, "rating.difficulty", row, "difficulty");
  copyIfPresent(set, "rating.updatedAt", row, "updatedAt");
  return { retryNumber: row.retryNumber ?? 0, set };
});

const sourceRuns = db.getCollection("attempts").countDocuments({}) +
  db.getCollection("retry-runs").countDocuments({});
const projectedRuns = target.countDocuments({ "result.status": { $exists: true } });
print(`Sonuç kayıtları: kaynak ${sourceRuns}, görünüm ${projectedRuns}`);
const totals = target.aggregate([
  { $group: {
    _id: null,
    moves: { $sum: { $size: { $objectToArray: { $ifNull: ["$movesByIndex", {}] } } } },
    words: { $sum: { $size: { $objectToArray: { $ifNull: ["$wordsByMove", {}] } } } },
    ratings: { $sum: { $cond: [{ $ifNull: ["$rating.excitement", false] }, 1, 0] } }
  }}
]).toArray()[0] ?? { moves: 0, words: 0, ratings: 0 };
print(`Hamleler: kaynak ${db.getCollection("game-analytics-moves").countDocuments({})}, görünüm ${totals.moves}`);
print(`Kelime olayları: kaynak ${db.getCollection("game-analytics-events").countDocuments({})}, görünüm ${totals.words}`);
print(`Puanlar: kaynak ${db.getCollection("game-analytics-excitement").countDocuments({})}, görünüm ${totals.ratings}`);
print("Kaynak koleksiyonlardan hiçbir kayıt silinmedi.");
