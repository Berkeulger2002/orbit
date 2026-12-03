// levels.usedWords alanını mevcut çözümden doldurur. Varsayılan: yalnızca önizleme.
const apply = process.env.ORBIT_APPLY === '1';
const changes = [];

db.getCollection('levels').find({}, {
  words: 1, solution: 1, usedWords: 1, date: 1, puzzleId: 1,
}).forEach(level => {
  if (!Array.isArray(level.words) || !Array.isArray(level.solution)) {
    throw Error(`Geçersiz tahta: ${level._id}`);
  }
  const words = level.words.map(word => {
    if (!Array.isArray(word.cells) || word.cells.length === 0) {
      throw Error(`Geçersiz kelime hücreleri: ${level._id}`);
    }
    return word.cells.map(index => {
      if (!Number.isInteger(index) || index < 0
          || index >= level.solution.length
          || typeof level.solution[index] !== 'string') {
        throw Error(`Geçersiz çözüm hücresi: ${level._id}`);
      }
      return level.solution[index];
    }).join('');
  });
  if (Array.isArray(level.usedWords)) {
    if (JSON.stringify(level.usedWords) !== JSON.stringify(words)) {
      throw Error(`Kayıtlı kelimeler çözümle uyuşmuyor: ${level._id}`);
    }
    return;
  }
  changes.push({id: level._id, date: level.date, puzzleId: level.puzzleId, words});
});

print(`${changes.length} seviyeye usedWords eklenecek.`);
for (const item of changes.slice(0, 5)) {
  print(`${item.date || 'yedek'} #${item.puzzleId || '-'}: ${item.words.join(', ')}`);
}
if (apply) {
  for (const item of changes) {
    const result = db.getCollection('levels').updateOne({
      _id: item.id,
      $or: [{usedWords: {$exists: false}}, {usedWords: null}],
    }, {$set: {usedWords: item.words}});
    if (result.modifiedCount !== 1) throw Error(`Seviye güncellenemedi: ${item.id}`);
  }
  print(`${changes.length} seviye güncellendi; tahta alanlarına dokunulmadı.`);
} else {
  print('Yazma yapılmadı. ORBIT_APPLY=1 ile uygula.');
}
