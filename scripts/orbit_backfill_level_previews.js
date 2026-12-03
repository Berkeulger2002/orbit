// levels içindeki okunur satırları ve yönlü kelimeleri türetir. Varsayılan: önizleme.
const apply = process.env.ORBIT_APPLY === '1';
const changes = [];

function rows(level, letters) {
  if (!Number.isInteger(level.cols) || !Number.isInteger(level.rows)
      || !Array.isArray(level.cells) || !Array.isArray(letters)
      || level.cols < 1 || level.rows < 1
      || level.cols * level.rows > 1000 || level.cells.length !== letters.length) {
    throw Error(`Geçersiz tahta: ${level._id}`);
  }
  const grid = Array.from({length: level.rows},
    () => Array(level.cols).fill('·'));
  for (const cell of level.cells) {
    const id = Number(cell.id ?? cell._id);
    if (!Number.isInteger(id) || id < 0 || id >= letters.length
        || !Number.isInteger(cell.x) || !Number.isInteger(cell.y)
        || cell.x < 0 || cell.x >= level.cols
        || cell.y < 0 || cell.y >= level.rows
        || typeof letters[id] !== 'string') {
      throw Error(`Geçersiz hücre: ${level._id}`);
    }
    grid[cell.y][cell.x] = letters[id];
  }
  return grid.map(line => line.join(''));
}

function wordTexts(level) {
  if (!Array.isArray(level.words) || !Array.isArray(level.solution)) {
    throw Error(`Geçersiz kelimeler: ${level._id}`);
  }
  return level.words.map(word => {
    if (!['H', 'V'].includes(word.dir) || !Array.isArray(word.cells)) {
      throw Error(`Geçersiz kelime: ${level._id}`);
    }
    const letters = word.cells.map(id => {
      if (!Number.isInteger(id) || id < 0 || id >= level.solution.length
          || typeof level.solution[id] !== 'string') {
        throw Error(`Geçersiz kelime hücresi: ${level._id}`);
      }
      return level.solution[id];
    }).join('');
    return `${word.dir === 'H' ? 'Yatay' : 'Dikey'} ${letters}`;
  }).join(' · ');
}

db.getCollection('levels').find().forEach(level => {
  const values = {
    wordTexts: wordTexts(level),
    solutionRows: rows(level, level.solution),
    startRows: rows(level, level.start),
  };
  for (const [key, value] of Object.entries(values)) {
    const old = level[key];
    const comparable = typeof old === 'string' && Array.isArray(value)
      ? old.split(' / ') : old;
    if (old != null && JSON.stringify(comparable) !== JSON.stringify(value)) {
      throw Error(`Kayıtlı ${key} alanı tahta ile uyuşmuyor: ${level._id}`);
    }
  }
  if (Object.keys(values).some(key =>
    JSON.stringify(level[key]) !== JSON.stringify(values[key]))) {
    changes.push({id: level._id, date: level.date, puzzleId: level.puzzleId, values});
  }
});

print(`${changes.length} seviyeye okunur tahta alanları eklenecek.`);
for (const item of changes.slice(0, 5)) {
  print(`${item.date || 'yedek'} #${item.puzzleId || '-'}: ${item.values.wordTexts}`);
  print(`  ${item.values.solutionRows.join(' / ')}`);
}
if (apply) {
  for (const item of changes) {
    const result = db.getCollection('levels').updateOne({_id: item.id},
      {$set: item.values});
    if (result.matchedCount !== 1) throw Error(`Seviye bulunamadı: ${item.id}`);
  }
  print(`${changes.length} seviye güncellendi; oyun tahtası alanları değişmedi.`);
} else {
  print('Yazma yapılmadı. ORBIT_APPLY=1 ile uygula.');
}
