// Atomic collection rename. Dry run by default; ORBIT_APPLY=1 applies it.
if (db.getName() !== 'orbit') throw Error('Bu betik yalnızca orbit veritabanında çalışır.');
const oldName = 'player-runs';
const newName = 'runs';
const oldExists = db.getCollectionInfos({name: oldName}).length > 0;
const newExists = db.getCollectionInfos({name: newName}).length > 0;
if (oldExists && newExists) throw Error('İki koleksiyon da mevcut; otomatik birleştirme yapılmaz.');
if (!oldExists && !newExists) throw Error('Oyun sonuçları koleksiyonu bulunamadı.');
if (newExists) {
  print(`Önceden taşınmış: ${db.getCollection(newName).countDocuments({})} kayıt.`);
} else {
  const before = db.getCollection(oldName).countDocuments({});
  const firstRuns = db.getCollection(oldName).countDocuments({retryNumber: 0});
  const replays = db.getCollection(oldName).countDocuments({retryNumber: {$gte: 1}});
  printjson({from: oldName, to: newName, total: before, firstRuns, replays,
    apply: process.env.ORBIT_APPLY === '1'});
  if (process.env.ORBIT_APPLY === '1') {
    db.getCollection(oldName).renameCollection(newName, false);
    const after = db.getCollection(newName).countDocuments({});
    if (after !== before || db.getCollectionInfos({name: oldName}).length) {
      throw Error('Taşıma sonrası koleksiyon doğrulaması başarısız.');
    }
    print(`Taşındı: ${after} kayıt, ilk sonuçlar ve tekrarlar korundu.`);
  }
}
