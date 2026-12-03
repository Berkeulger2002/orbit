// Remove only data from first-release features that no longer have readers.
// Dry run by default; set ORBIT_APPLY=1 to apply to the local orbit database.
if (db.getName() !== 'orbit') throw Error('Bu betik yalnızca orbit veritabanında çalışır.');

const runName = db.getCollectionInfos({name: 'runs'}).length
  ? 'runs' : 'player-runs';
if (!db.getCollectionInfos({name: runName}).length) {
  throw Error('Oyun sonuçları koleksiyonu bulunamadı.');
}
const runs = db.getCollection(runName);
const fields = ['moves', 'movesByIndex', 'completedWords', 'wordsByMove',
  'rating', 'feedback'];
const collections = ['player-feedback', 'game-feedback',
  'game-analytics-moves', 'game-analytics-events',
  'game-analytics-excitement'];
const indexes = ['runs_day_rating_recent', 'runs_day_feedback'];
const baseline = runs.countDocuments({});
const fieldCounts = Object.fromEntries(fields.map(field =>
  [field, runs.countDocuments({[field]: {$exists: true}})]));
const collectionCounts = Object.fromEntries(collections.map(name =>
  [name, db.getCollectionInfos({name}).length
    ? db.getCollection(name).countDocuments({}) : null]));
printjson({database: db.getName(), collection: runName, runs: baseline,
  fieldCounts, collectionCounts,
  apply: process.env.ORBIT_APPLY === '1'});

if (process.env.ORBIT_APPLY === '1') {
  const unset = Object.fromEntries(fields.map(field => [field, '']));
  const filter = {$or: fields.map(field => ({[field]: {$exists: true}}))};
  const result = runs.updateMany(filter, {$unset: unset});
  print(`${runName}: ${result.modifiedCount} kayıttan yalnızca eski alanlar kaldırıldı.`);
  for (const name of indexes) {
    if (runs.getIndexes().some(index => index.name === name)) {
      runs.dropIndex(name);
      print(`${name} indeksi kaldırıldı.`);
    }
  }
  for (const name of collections) {
    if (db.getCollectionInfos({name}).length) {
      db.getCollection(name).drop();
      print(`${name} koleksiyonu kaldırıldı.`);
    }
  }
  if (runs.countDocuments({}) !== baseline) {
    throw Error('Sonuç kayıtlarının sayısı değişti.');
  }
} else {
  print('Önizleme tamamlandı; ORBIT_APPLY=1 ile uygulanabilir.');
}
