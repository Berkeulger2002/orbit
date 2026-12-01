// Yeni board şemasına geçiş. Önce ORBIT_APPLY olmadan önizleyin.
// İlk/ikinci çalıştırma güvenlidir: yalnızca eski düz belgeleri dönüştürür.
const apply = process.env.ORBIT_APPLY === '1';
const keys = ['templateId', 'cols', 'rows', 'cells', 'words', 'solution', 'start'];
const names = ['level-list', 'standby-levels'];
function summary(words, solution) {
  if (!Array.isArray(words) || !Array.isArray(solution)) throw Error('Eksik kelime/çözüm');
  return words.map(w => {
    if (!Array.isArray(w.cells) || !['H','V'].includes(w.dir)) throw Error('Geçersiz kelime');
    return `${w.dir === 'H' ? 'Yatay' : 'Dikey'} ${w.cells.map(i => {
      if (!Number.isInteger(i) || typeof solution[i] !== 'string') throw Error('Geçersiz hücre');
      return solution[i];
    }).join('')}`;
  }).join(' · ');
}
for (const name of names) {
  const col = db.getCollection(name);
  let changed = 0;
  col.find().forEach(row => {
    if (row.board) {
      if (keys.some(k => Object.hasOwn(row, k))) throw Error(`${name}: karışık şema ${row._id}`);
      return;
    }
    if (keys.some(k => !Object.hasOwn(row, k))) throw Error(`${name}: eksik alan ${row._id}`);
    const board = Object.fromEntries(keys.map(k => [k, row[k]]));
    const wordTexts = summary(row.words, row.solution);
    changed++;
    if (apply) {
      const result = col.updateOne({_id: row._id, board: {$exists: false}},
        {$set: {board, wordTexts}, $unset: Object.fromEntries(keys.map(k => [k, '']))});
      if (result.matchedCount !== 1) throw Error(`${name}: eşzamanlı değişiklik ${row._id}`);
    }
  });
  print(`${name}: ${changed} eski belge ${apply ? 'dönüştürüldü' : 'dönüşecek'}`);
}
db.getCollection('level-history').find({'wordTexts': {$exists: false}}).forEach(row => {
  const text = summary(row.payload?.words, row.payload?.solution);
  if (apply) db.getCollection('level-history').updateOne({_id: row._id, wordTexts: {$exists: false}},
    {$set: {wordTexts: text}});
});
print(apply ? 'Bitti.' : 'Önizleme. Yazma için ORBIT_APPLY=1.');
