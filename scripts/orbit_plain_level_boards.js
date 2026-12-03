// mongosh orbit --eval 'var apply=true' --file scripts/orbit_plain_level_boards.js
// Varsayılan çalışma salt okunur. Önce mongodump alın.
const levels = db.getCollection('levels');
const rows = levels.find().toArray();
const updates = [];

for (const row of rows) {
  const cells = typeof row.cells === 'string'
    ? (row.cells ? row.cells.split(';').map((xy, id) => {
      const parts = xy.split(',').map(Number);
      if (parts.length !== 2 || parts.some(n => !Number.isInteger(n)))
        throw Error(`Hücre geçersiz: ${row._id}`);
      return {id, x: parts[0], y: parts[1]};
    }) : []) : row.cells;
  const words = typeof row.words === 'string'
    ? (row.words ? row.words.split(';').map((item, id) => {
      const [dir, path, extra] = item.split(':');
      if (extra !== undefined || !['H', 'V'].includes(dir) || !path)
        throw Error(`Kelime geçersiz: ${row._id}`);
      const ids = path.split(',').map(Number);
      if (ids.some(n => !Number.isInteger(n))) throw Error(`Yol geçersiz: ${row._id}`);
      return {id, dir, cells: ids};
    }) : []) : row.words;
  const solution = typeof row.solution === 'string'
    ? (row.solution ? row.solution.split('|') : []) : row.solution;
  const start = typeof row.start === 'string'
    ? (row.start ? row.start.split('|') : []) : row.start;
  if (!Array.isArray(cells) || !Array.isArray(words) ||
      !Array.isArray(solution) || !Array.isArray(start) ||
      cells.length !== solution.length || cells.length !== start.length)
    throw Error(`Tahta uzunluğu geçersiz: ${row._id}`);
  if (words.some(word => word.cells.some(id => id < 0 || id >= cells.length)))
    throw Error(`Kelime yolu tahta dışında: ${row._id}`);
  if (typeof row.cells === 'string' || typeof row.words === 'string' ||
      typeof row.solution === 'string' || typeof row.start === 'string' ||
      ['wordTexts', 'solutionRows', 'startRows'].some(key => key in row)) {
    updates.push({_id: row._id, cells, words, solution, start});
  }
}

printjson({levels: rows.length, pending: updates.length});
if (typeof apply !== 'undefined' && apply === true) {
  for (const row of updates) {
    levels.updateOne({_id: row._id}, {$set: {
      cells: row.cells, words: row.words, solution: row.solution, start: row.start,
    }, $unset: {wordTexts: '', solutionRows: '', startRows: ''}});
  }
  const remaining = levels.find().toArray().filter(row =>
    !Array.isArray(row.cells) || !Array.isArray(row.words) ||
    !Array.isArray(row.solution) || !Array.isArray(row.start) ||
    ['wordTexts', 'solutionRows', 'startRows'].some(key => key in row)).length;
  if (remaining) throw Error(`Taşınamayan belge: ${remaining}`);
  print(`Düz tahta biçimine taşındı: ${updates.length}`);
}
