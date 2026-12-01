// Yeni backend doğrulandıktan sonra eski iki kaynak koleksiyonu kaldırır.
// Önce yazmasız kontrol; ORBIT_APPLY=1 ile kaldırır.
const runs = db.getCollection('player-runs');
const names = ['attempts', 'retry-runs'];
let checked = 0;
for (const name of names) {
  const retry = name === 'retry-runs';
  db.getCollection(name).find().forEach(row => {
    const number = retry ? row.retryNumber : 0;
    const id = `${row.userId}:${row.date}:${number}`;
    const run = runs.findOne({_id: id});
    if (!run || run.puzzleId !== row.puzzleId || run.revision !== row.revision ||
        run.result?.status !== row.status || run.result?.verified !== row.verified ||
        JSON.stringify(run.result?.swaps ?? []) !== JSON.stringify(row.swaps ?? [])) {
      throw Error(`${name}: uyuşmayan kayıt ${row._id}; hiçbir koleksiyon kaldırılmadı`);
    }
    checked++;
  });
}
print(`${checked} sonuç karşılaştırıldı.`);
if (process.env.ORBIT_APPLY === '1') {
  for (const name of names) {
    if (db.getCollectionInfos({name}).length) {
      db.getCollection(name).drop();
      print(`${name} kaldırıldı`);
    }
  }
} else {
  print('Önizleme. Yeni backend ve istatistikleri sınadıktan sonra ORBIT_APPLY=1.');
}
