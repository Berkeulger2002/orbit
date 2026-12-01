// Yalnızca yeni backend doğrulandıktan sonra çalıştırın.
// Varsayılan kontrol eder; ORBIT_APPLY=1 eski dört koleksiyonu kaldırır.
const runs = db.getCollection('player-runs');
const specs = [
  ['game-analytics-moves', [{$unwind: '$moves'}, {$count: 'n'}]],
  ['game-analytics-events', [{$unwind: '$completedWords'}, {$count: 'n'}]],
  ['game-analytics-excitement', [{$match: {'rating.excitement': {$exists: true}}}, {$count: 'n'}]],
  ['game-feedback', [{$match: {'feedback.rating': {$exists: true}}}, {$count: 'n'}]]];
let safe = true;
for (const [name, pipeline] of specs) {
  const source = db.getCollection(name).countDocuments({});
  const target = runs.aggregate(pipeline).toArray()[0]?.n ?? 0;
  print(`${name}: eski ${source}, player-runs ${target}`);
  if (target < source) safe = false;
}
if (!safe) throw Error('Eksik kopya var; hiçbir koleksiyon kaldırılmadı.');
if (process.env.ORBIT_APPLY !== '1') {
  print('Kontrol başarılı. Yeni backend çalışırken raporları deneyin; sonra ORBIT_APPLY=1 ile yeniden çalıştırın.');
} else {
  for (const [name] of specs) {
    if (db.getCollectionInfos({name}).length) {
      db.getCollection(name).drop();
      print(`${name} kaldırıldı`);
    }
  }
}
