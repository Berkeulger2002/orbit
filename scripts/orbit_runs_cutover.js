// attempts ve retry-runs kayıtlarını player-runs içine taşır.
// Varsayılan önizleme; ORBIT_APPLY=1 yazma açar. Eski koleksiyonlara dokunmaz.
const apply = process.env.ORBIT_APPLY === '1';
const runs = db.getCollection('player-runs');
const plan = [];
const fields = ['status', 'verified', 'swaps', 'extraMoves', 'movesLeft', 'durationSec'];
for (const [name, retry] of [['attempts', false], ['retry-runs', true]]) {
  let count = 0;
  db.getCollection(name).find().forEach(row => {
    const number = retry ? row.retryNumber : 0;
    if (!row.userId || !row.date || !Number.isInteger(number) || number < 0 ||
        (retry && number === 0) || !row.puzzleId || !row.revision || !row.status) {
      throw Error(`${name}: geçersiz kaynak ${row._id}`);
    }
    const id = `${row.userId}:${row.date}:${number}`;
    const old = runs.findOne({_id: id});
    if (old && (old.userId !== row.userId || old.date !== row.date ||
        old.retryNumber !== number ||
        (old.puzzleId && old.puzzleId !== row.puzzleId) ||
        (old.revision && old.revision !== row.revision))) {
      throw Error(`${name}: çakışan oyuncu kaydı ${id}`);
    }
    const result = Object.fromEntries(fields.filter(k => Object.hasOwn(row, k))
      .map(k => [k, row[k]]));
    const values = {
      schemaVersion: 1, langCode: 'tr', userId: row.userId, date: row.date,
      retryNumber: number, puzzleId: row.puzzleId, revision: row.revision,
      result,
    };
    for (const key of ['platform', 'appVersion', 'startedAt', 'finishedAt']) {
      if (Object.hasOwn(row, key)) values[key] = row[key];
    }
    plan.push({id, values});
    count++;
  });
  print(`${name}: ${count} kayıt kontrol edildi`);
}
if (!apply) {
  print('Önizleme tamamlandı; ORBIT_APPLY=1 ile taşıyın.');
} else {
  for (const {id, values} of plan) runs.updateOne({_id: id}, {$set: values}, {upsert: true});
  print(`player-runs: ${plan.length} sonuç eklendi/güncellendi; kaynaklar silinmedi.`);
}
