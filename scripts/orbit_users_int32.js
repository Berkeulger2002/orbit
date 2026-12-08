// mongosh 'mongodb://127.0.0.1:27019/orbit?replicaSet=rsOrbit&directConnection=true' --file scripts/orbit_users_int32.js
// Add --eval 'var apply=true' before --file to write changes. Without it, only checks and reports.
(() => {
if (db.getName() !== 'orbit') throw Error(`Yanlış veritabanı: ${db.getName()}`);
const users = db.getCollection('users');
const fields = ['played', 'solved', 'currentStreak', 'bestStreak'];
const int32Max = 2147483647;
const updates = [];

function asInt32(value, location) {
  const number = Number(value);
  if (!Number.isInteger(number) || number < 0 || number > int32Max) {
    throw Error(`Int32 sınırı dışında: ${location} = ${value}`);
  }
  return NumberInt(number);
}

for (const row of users.find()) {
  const set = {};
  for (const field of fields) {
    if (field in row) set[field] = asInt32(row[field], `${row._id}.${field}`);
  }
  if (row.distribution != null) {
    const distribution = {};
    for (const [key, value] of Object.entries(row.distribution)) {
      distribution[key] = asInt32(value, `${row._id}.distribution.${key}`);
    }
    set.distribution = distribution;
  }
  if (Object.keys(set).length) updates.push({_id: row._id, set});
}

printjson({database: db.getName(), users: users.countDocuments({}),
  readyToConvert: updates.length, apply: typeof apply !== 'undefined' && apply === true});

if (typeof apply !== 'undefined' && apply === true) {
  for (const row of updates) {
    users.updateOne({_id: row._id}, {$set: row.set});
  }
  print(`Int32 biçimine dönüştürülen kullanıcı: ${updates.length}`);
}
})();
