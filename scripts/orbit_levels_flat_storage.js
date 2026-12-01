// level-list, standby-levels ve level-history: iç içe tahta belgelerini düz metin alanlarına dönüştürür.
// Varsayılan önizleme; ORBIT_APPLY=1 yazma açar. Backend bu sırada kapalı olmalı.
const apply = process.env.ORBIT_APPLY === '1';
const names = ['level-list', 'standby-levels', 'level-history'];
const plan = [];

function encode(row, name) {
  const board = name === 'level-history' ? row.payload : row.board;
  if (!board || !Array.isArray(board.cells) || !Array.isArray(board.words) ||
      !Array.isArray(board.solution) || !Array.isArray(board.start)) {
    throw Error(`${name}: eksik tahta ${row._id}`);
  }
  const cols = Number(board.cols);
  const rows = Number(board.rows);
  if (!Number.isSafeInteger(cols) || !Number.isSafeInteger(rows) ||
      cols < 1 || rows < 1 || cols * rows > 10000 ||
      board.solution.length !== board.cells.length || board.start.length !== board.cells.length) {
    throw Error(`${name}: ölçü veya harf sayısı hatalı ${row._id}`);
  }
  const positions = [];
  const solutionGrid = Array.from({length: rows}, () => Array(cols).fill('·'));
  const startGrid = Array.from({length: rows}, () => Array(cols).fill('·'));
  board.cells.forEach((cell, index) => {
    const id = Number(cell._id ?? cell.id);
    const x = Number(cell.x);
    const y = Number(cell.y);
    if (id !== index || !Number.isSafeInteger(x) || !Number.isSafeInteger(y) ||
        x < 0 || x >= cols || y < 0 || y >= rows ||
        typeof board.solution[index] !== 'string' || typeof board.start[index] !== 'string' ||
        board.solution[index].includes('|') || board.start[index].includes('|')) {
      throw Error(`${name}: hücre/harf hatalı ${row._id}`);
    }
    positions.push(`${x},${y}`);
    solutionGrid[y][x] = board.solution[index];
    startGrid[y][x] = board.start[index];
  });
  const words = board.words.map((word, index) => {
    if (Number(word._id ?? word.id) !== index || !['H', 'V'].includes(word.dir) ||
        !Array.isArray(word.cells) || word.cells.length < 3) {
      throw Error(`${name}: kelime hatalı ${row._id}`);
    }
    const ids = word.cells.map(value => Number(value));
    if (ids.some(id => !Number.isSafeInteger(id) || id < 0 || id >= board.cells.length)) {
      throw Error(`${name}: kelime hücresi hatalı ${row._id}`);
    }
    return {path: `${word.dir}:${ids.join(',')}`,
      text: `${word.dir === 'H' ? 'Yatay' : 'Dikey'} ${ids.map(id => board.solution[id]).join('')}`};
  });
  const values = {
    templateId: board.templateId, cols, rows,
    cells: positions.join(';'),
    words: words.map(word => word.path).join(';'),
    solution: board.solution.join('|'),
    start: board.start.join('|'),
    wordTexts: words.map(word => word.text).join(' · '),
    solutionRows: solutionGrid.map(line => line.join('')).join(' / '),
    startRows: startGrid.map(line => line.join('')).join(' / '),
  };
  if (name === 'level-history') {
    Object.assign(values, {
      schemaVersion: Number(board.schemaVersion),
      puzzleId: Number(board.puzzleId),
      par: Number(board.par),
      budget: Number(board.budget),
    });
    if (row.date !== board.date || row.langCode !== board.langCode ||
        Number(row.revision) !== Number(board.revision)) {
      throw Error(`${name}: geçmiş sürüm kimliği uyuşmuyor ${row._id}`);
    }
  }
  return values;
}

for (const name of names) {
  db.getCollection(name).find().forEach(row => {
    const oldField = name === 'level-history' ? 'payload' : 'board';
    if (!Object.hasOwn(row, oldField)) {
      if (typeof row.cells !== 'string' || typeof row.words !== 'string' ||
          typeof row.solution !== 'string' || typeof row.start !== 'string') {
        throw Error(`${name}: tanınmayan kayıt ${row._id}`);
      }
      return;
    }
    plan.push({name, id: row._id, oldField, values: encode(row, name)});
  });
}
for (const name of names) {
  print(`${name}: ${plan.filter(item => item.name === name).length} kayıt ${apply ? 'dönüştürülecek' : 'dönüşecek'}`);
}
if (!apply) {
  print('Önizleme tamamlandı; yazma yapılmadı.');
} else {
  for (const item of plan) {
    const result = db.getCollection(item.name).updateOne(
      {_id: item.id, [item.oldField]: {$exists: true}},
      {$set: item.values, $unset: {[item.oldField]: ''}});
    if (result.matchedCount !== 1) throw Error(`${item.name}: eşzamanlı değişiklik ${item.id}`);
  }
  print(`${plan.length} seviye düz biçime dönüştürüldü.`);
}
