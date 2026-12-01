// İndeks oluşturur; belge silmez.
const runs = db.getCollection('player-runs');
print(runs.createIndex({date: 1, 'rating.updatedAt': -1, _id: -1},
  {name: 'runs_day_rating_recent'}));
print(runs.createIndex({date: 1, userId: 1},
  {name: 'runs_day_player'}));
print(runs.createIndex({date: 1, 'feedback.rating': 1},
  {name: 'runs_day_feedback'}));
