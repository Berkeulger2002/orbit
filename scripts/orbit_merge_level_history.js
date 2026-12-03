// mongosh orbit --eval 'var apply=true' --file scripts/orbit_merge_level_history.js
// Varsayılan çalışma yalnızca planı gösterir. Önce mongodump alın.
const history = db.getCollection('level-history');
const levels = db.getCollection('levels');
const rows = history.find().toArray();
const collisions = [];
const pending = [];

for (const row of rows) {
  const sameVersion = levels.findOne({
    date: row.date,
    langCode: row.langCode,
    puzzleId: row.puzzleId,
    revision: row.revision,
  });
  if (sameVersion) {
    const boardFields = ['schemaVersion', 'templateId', 'cols', 'rows',
      'cells', 'words', 'solution', 'start', 'par', 'budget'];
    if (boardFields.some(field => JSON.stringify(sameVersion[field]) !== JSON.stringify(row[field]))) {
      collisions.push({id: row._id, reason: 'same version, different board'});
    }
    continue;
  }
  if (levels.findOne({_id: row._id})) {
    collisions.push({id: row._id, reason: 'document id in use'});
    continue;
  }
  pending.push(row);
}

printjson({history: rows.length, alreadyMerged: rows.length - pending.length - collisions.length,
  pending: pending.length, collisions});
if (collisions.length) throw Error('Geçmiş bölüm çakışması; veri değiştirilmedi.');
if (typeof apply !== 'undefined' && apply === true) {
  for (const row of pending) {
    const retired = {...row, status: 'RETIRED', createdAt: row.archivedAt};
    delete retired.archivedAt;
    levels.insertOne(retired);
  }
  const verified = rows.every(row => levels.findOne({
    date: row.date, langCode: row.langCode,
    puzzleId: row.puzzleId, revision: row.revision,
    status: 'RETIRED',
  }));
  if (!verified) throw Error('Doğrulama başarısız; level-history korundu.');
  history.drop();
  print(`Taşındı: ${pending.length}; level-history kaldırıldı.`);
}
