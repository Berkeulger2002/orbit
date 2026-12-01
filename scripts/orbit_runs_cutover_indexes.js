// Tek oyun kaydı; ilk deneme 0, tekrarlar 1..100.
const runs = db.getCollection('player-runs');
print(runs.createIndex({userId: 1, date: 1, retryNumber: -1},
  {name: 'player_run_latest', unique: true}));
print(runs.createIndex({date: 1, retryNumber: 1},
  {name: 'player_run_day_kind'}));
