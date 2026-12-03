// mongosh orbit --eval 'var apply=true' --file scripts/orbit_merge_users_counters.js
// Varsayılan çalışma salt okunur. Önce mongodump alın.
const oldUsers = db.getCollection('user-stats');
const users = db.getCollection('users');
const rows = oldUsers.find().toArray();
const oldCounter = db.getCollection('orbit-counters');
const counters = db.getCollection('counters');
const pending = [];
for (const row of rows) {
  if (!row.userId || typeof row.userId !== 'string')
    throw Error(`Kullanıcı kimliği geçersiz: ${row._id}`);
  const target = users.findOne({_id: row.userId});
  if (target) {
    for (const key of ['played', 'solved', 'currentStreak', 'bestStreak',
      'lastSolvedDate', 'lastPlayedDate', 'distribution']) {
      if (JSON.stringify(target[key]) !== JSON.stringify(row[key]))
        throw Error(`Kullanıcı verisi çakışıyor: ${row.userId}`);
    }
  } else pending.push(row);
}
const oldSequence = oldCounter.findOne({_id: 'puzzle-id'});
const newSequence = counters.findOne({_id: 'puzzle-id'});
if (oldSequence && newSequence && oldSequence.value > newSequence.value)
  throw Error('Sayaç yeni koleksiyonda daha düşük; elle kontrol gerekli.');
printjson({users: rows.length, pending: pending.length,
  oldCounter: oldSequence?.value ?? null, newCounter: newSequence?.value ?? null});
if (typeof apply !== 'undefined' && apply === true) {
  for (const row of pending) {
    const copy = {...row, _id: row.userId};
    delete copy.userId;
    users.insertOne(copy);
  }
  if (oldSequence && !newSequence) counters.insertOne(oldSequence);
  if (!rows.every(row => users.findOne({_id: row.userId})) ||
      (oldSequence && !counters.findOne({_id: 'puzzle-id'})))
    throw Error('Doğrulama başarısız; eski koleksiyonlar korundu.');
  if (oldUsers.getName() !== users.getName() && rows.length) oldUsers.drop();
  if (oldSequence) oldCounter.drop();
  print(`Kullanıcı verisi taşındı: ${pending.length}; eski koleksiyonlar kaldırıldı.`);
}
