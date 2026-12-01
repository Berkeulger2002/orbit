// Eski oyun değerlendirmelerini ilk oyun kaydına taşır; kaynakları silmez.
const apply = process.env.ORBIT_APPLY === '1';
const old = db.getCollection('game-feedback');
const runs = db.getCollection('player-runs');
let ready = 0, skipped = 0;
for (const feedback of old.find()) {
  const id = `${feedback.userId}:${feedback.date}:0`;
  const run = runs.findOne({_id: id, puzzleId: feedback.puzzleId});
  if (!run) { skipped++; continue; }
  if (run.feedback) continue;
  ready++;
  if (apply) runs.updateOne({_id: id, puzzleId: feedback.puzzleId, feedback: {$exists: false}},
    {$set: {feedback: {rating: feedback.rating, tags: feedback.tags ?? [],
      updatedAt: feedback.updatedAt ?? feedback.createdAt}}});
}
print(`Oyun değerlendirmesi: ${ready} taşınacak, eşleşmeyen ${skipped}. ${apply ? 'Yazıldı.' : 'Önizleme.'}`);
