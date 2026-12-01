// Bir kez çalıştırılabilir; MongoDB aynı isimli mevcut indeksi tekrar oluşturmaz.
db.getCollection("attempts").createIndex(
  { date: 1, verified: 1, status: 1 },
  { name: "admin_attempt_day_status" }
);
db.getCollection("retry-runs").createIndex(
  { date: 1, verified: 1, status: 1 },
  { name: "admin_retry_day_status" }
);
db.getCollection("game-analytics-excitement").createIndex(
  { date: 1, updatedAt: -1, _id: -1 },
  { name: "admin_scores_day_recent" }
);
db.getCollection("game-analytics-events").createIndex(
  { date: 1 },
  { name: "admin_events_day" }
);
db.getCollection("game-analytics-moves").createIndex(
  { date: 1, occurredAt: -1, _id: -1 },
  { name: "admin_moves_day_recent" }
);
db.getCollection("game-analytics-moves").createIndex(
  { date: 1, userId: 1, occurredAt: -1, _id: -1 },
  { name: "admin_moves_player_day_recent" }
);

db.getCollection("retry-runs").createIndex(
  { userId: 1, date: 1, retryNumber: -1 },
  { name: "retry_player_day_latest" }
);
