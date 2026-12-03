// Repairs the 2026-12-01 split caused by a legacy backend writing after cutover.
// Dry run by default. Use ORBIT_APPLY=1 after checking the backup and preview.
if (!['orbit', 'orbit_result_repair_test'].includes(db.getName())) {
  throw Error('Beklenmeyen veritabanı; işlem durduruldu.');
}
const date = '2026-12-01';
const legacy = db.getCollection('level-list').findOne({date, puzzleId: 15, revision: 1});
const old = db.getCollection('levels').findOne({date, puzzleId: 14, revision: 1});
const sourceRuns = db.getCollection('player-runs').find({date, puzzleId: 15}).toArray();
const sourceSpares = db.getCollection('standby-levels').find().toArray();
const current = db.getCollection('levels').findOne({date, status: 'APPROVED'});
const alreadyApplied = current?.puzzleId === 15;
if (!legacy || !old || sourceRuns.length !== 1 ||
    (current?.puzzleId !== 14 && !alreadyApplied)) {
  throw Error('Beklenen bölüm ve oyun kayıtları bulunamadı; hiçbir şey değişmedi.');
}
const run = sourceRuns[0];
if (run.revision !== 1 || run.retryNumber !== 0 ||
    run.result?.status !== 'PLAYING') {
  throw Error('Yeni oyunun başlangıç kaydı beklenen biçimde değil.');
}
const newRunId = `${run.userId}:${date}:15:1:0`;
const oldRuns = db.getCollection('runs').countDocuments({date, puzzleId: 14});
if (oldRuns !== 2) throw Error('Eski oyunun sonuç sayısı değişmiş.');
const duplicates = db.getCollection('runs').aggregate([
  {$group: {_id: {userId: '$userId', date: '$date',
    puzzleId: '$puzzleId', revision: '$revision', retryNumber: '$retryNumber'},
    n: {$sum: 1}}},
  {$match: {n: {$gt: 1}}}, {$limit: 1}
]).toArray();
if (duplicates.length) throw Error('Yeni sonuç indeksi için çakışan kayıt var.');
if (!alreadyApplied && db.getCollection('runs').findOne({_id: newRunId})) {
  throw Error('Yeni oyun sonucu zaten var; otomatik üzerine yazılmaz.');
}
for (const spare of sourceSpares) {
  const copy = db.getCollection('levels').findOne({_id: spare._id});
  if (copy && (copy.date != null || copy.templateId !== spare.templateId)) {
    throw Error('Yedek bölüm kimliği çakışıyor.');
  }
}
printjson({database: db.getName(), date, oldPuzzleId: old.puzzleId,
  newPuzzleId: legacy.puzzleId, oldRuns, newRuns: sourceRuns.length,
  newSpares: sourceSpares.length, alreadyApplied,
  apply: process.env.ORBIT_APPLY === '1'});

if (process.env.ORBIT_APPLY === '1' && !alreadyApplied) {
  const indexNames = db.getCollection('runs').getIndexes().map(index => index.name);
  if (indexNames.includes('player_run_latest')) {
    db.getCollection('runs').dropIndex('player_run_latest');
  }
  if (!indexNames.includes('run_game_retry_unique')) {
    db.getCollection('runs').createIndex(
      {userId: 1, date: 1, puzzleId: 1, revision: 1, retryNumber: 1},
      {name: 'run_game_retry_unique', unique: true});
  }
  const session = db.getMongo().startSession();
  try {
    session.startTransaction();
      const data = session.getDatabase(db.getName());
      const levels = data.getCollection('levels');
      const runs = data.getCollection('runs');
      const stats = data.getCollection('daily-stats');
      const changed = levels.updateOne(
        {_id: old._id, status: 'APPROVED'},
        {$set: {status: 'RETIRED', retiredAt: new Date()}});
      if (changed.modifiedCount !== 1) throw Error('Eski bölüm emekli edilemedi.');
      levels.insertOne({...legacy});
      runs.updateMany({date, puzzleId: 14}, {$set: {superseded: true}});
      runs.insertOne({...run, _id: newRunId, superseded: false});
      for (const spare of sourceSpares) {
        levels.insertOne({...spare, date: null, puzzleId: 0,
          revision: 0, status: spare.approvedAt == null ? 'DRAFT' : 'APPROVED'});
      }
      const prior = stats.findOne({date, langCode: 'tr'});
      if (prior) {
        stats.updateOne({_id: prior._id}, {
          $push: {retiredStats: {puzzleId: 14, revision: 1,
            started: prior.started, finished: prior.finished,
            solved: prior.solved, solvedExtra: prior.solvedExtra,
            lost: prior.lost, movesLeft: prior.movesLeft}},
          $set: {started: 1, finished: 0, solved: 0, solvedExtra: 0, lost: 0,
            movesLeft: {'0': 0, '1': 0, '2': 0, '3': 0, '4': 0, '5': 0}}
        });
      }
    session.commitTransaction();
  } catch (error) {
    session.abortTransaction();
    throw error;
  } finally {
    session.endSession();
  }
}

if (process.env.ORBIT_APPLY === '1') {
  const levels = db.getCollection('levels');
  const runs = db.getCollection('runs');
  if (levels.countDocuments({date, puzzleId: 15, status: 'APPROVED'}) !== 1
      || levels.countDocuments({date, puzzleId: 14, status: 'RETIRED'}) !== 1
      || runs.countDocuments({_id: newRunId, puzzleId: 15}) !== 1
      || runs.countDocuments({date, puzzleId: 14, superseded: true}) !== 2) {
    throw Error('Birleştirme doğrulanamadı; kaynaklar korunuyor.');
  }
  for (const spare of sourceSpares) {
    if (!levels.findOne({_id: spare._id, date: null})) {
      throw Error('Yedek kopyası bulunamadı; kaynaklar korunuyor.');
    }
  }
  const oldSources = ['level-list', 'player-runs', 'standby-levels'];
  for (const name of oldSources) {
    if (db.getCollectionInfos({name}).length) db.getCollection(name).drop();
  }
  printjson({active: 15, retired: 14,
    totalLevels: levels.countDocuments({}), totalRuns: runs.countDocuments({}),
    legacyCollections: oldSources.filter(name => db.getCollectionInfos({name}).length)});
} else {
  print('Önizleme tamamlandı; ORBIT_APPLY=1 ile uygulanabilir.');
}
