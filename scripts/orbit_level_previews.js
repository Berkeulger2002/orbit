// Okunabilir satırları mevcut seviyelere ekler. Varsayılan: yalnızca önizleme.
const apply = process.env.ORBIT_APPLY === '1';
const names = ['level-list', 'standby-levels', 'level-history'];
const plan = [];

function preview(board, letters, name, id) {
  const cols = Number(board?.cols);
  const rows = Number(board?.rows);
  if (!Number.isSafeInteger(cols) || !Number.isSafeInteger(rows) ||
      cols < 1 || rows < 1 || cols * rows > 10000 ||
      !Array.isArray(board.cells) || !Array.isArray(letters)) {
    throw Error(`${name}: geçersiz tahta ${id}`);
  }
  const lines = Array.from({length: rows}, () => Array(cols).fill('·'));
  const seen = new Set();
  for (const cell of board.cells) {
    const index = Number(cell._id ?? cell.id);
    const x = Number(cell.x);
    const y = Number(cell.y);
    if (!Number.isSafeInteger(index) || index < 0 || index >= letters.length ||
        !Number.isSafeInteger(x) || x < 0 || x >= cols ||
        !Number.isSafeInteger(y) || y < 0 || y >= rows ||
        seen.has(index) || typeof letters[index] !== 'string') {
      throw Error(`${name}: geçersiz hücre ${id}`);
    }
    seen.add(index);
    lines[y][x] = letters[index];
  }
  if (seen.size !== letters.length) throw Error(`${name}: eksik hücre ${id}`);
  return lines.map(line => line.join(''));
}

for (const name of names) {
  db.getCollection(name).find().forEach(row => {
    const board = name === 'level-history' ? row.payload : row.board;
    if (!board) throw Error(`${name}: board/payload yok ${row._id}`);
    const solutionRows = preview(board, board.solution, name, row._id);
    const startRows = preview(board, board.start, name, row._id);
    if (JSON.stringify(row.solutionRows) !== JSON.stringify(solutionRows) ||
        JSON.stringify(row.startRows) !== JSON.stringify(startRows)) {
      plan.push({name, id: row._id, solutionRows, startRows});
    }
  });
}
for (const name of names) {
  print(`${name}: ${plan.filter(item => item.name === name).length} önizleme ${apply ? 'güncellenecek' : 'eklenecek'}`);
}
if (apply) {
  for (const item of plan) {
    const result = db.getCollection(item.name).updateOne({_id: item.id},
      {$set: {solutionRows: item.solutionRows, startRows: item.startRows}});
    if (result.matchedCount !== 1) throw Error(`${item.name}: kayıp kayıt ${item.id}`);
  }
  print(`${plan.length} seviye belgesi güncellendi.`);
} else {
  print('Yazma yapılmadı. ORBIT_APPLY=1 ile uygula.');
}
