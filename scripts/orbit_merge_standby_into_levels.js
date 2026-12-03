// Merge published levels and spare candidates into one collection.
// Dry run by default; ORBIT_APPLY=1 applies to the local orbit database.
if (db.getName() !== 'orbit') throw Error('Bu betik yalnızca orbit veritabanında çalışır.');
const oldLevels = 'level-list';
const spareName = 'standby-levels';
const targetName = 'levels';
const exists = name => db.getCollectionInfos({name}).length > 0;
const oldExists = exists(oldLevels);
const spareExists = exists(spareName);
const targetExists = exists(targetName);
const oldCount = oldExists ? db.getCollection(oldLevels).countDocuments({}) : 0;
const targetCount = targetExists ? db.getCollection(targetName).countDocuments({}) : 0;
const spareCount = spareExists ? db.getCollection(spareName).countDocuments({}) : 0;
if (oldExists && targetCount) throw Error('Eski ve yeni bölüm koleksiyonları dolu; otomatik birleştirme durduruldu.');
if (!oldExists && !targetExists) throw Error('Bölüm koleksiyonu bulunamadı.');
if (spareExists) {
  for (const spare of db.getCollection(spareName).find()) {
    if (spare.date != null || spare.puzzleId != null || spare.revision != null) {
      throw Error('Yedekte beklenmeyen tarih veya bulmaca kimliği var.');
    }
    const existing = targetExists
      ? db.getCollection(targetName).findOne({_id: spare._id}) : null;
    if (existing && (oldExists || existing.date != null
        || existing.templateId !== spare.templateId)) {
      throw Error('Yedek kimliği levels içinde başka bir bölüme ait.');
    }
  }
}
printjson({oldLevels: oldCount, currentLevels: targetCount, spares: spareCount,
  approvedSpares: spareExists ? db.getCollection(spareName).countDocuments({approvedAt: {$ne: null}}) : 0,
  apply: process.env.ORBIT_APPLY === '1'});
if (process.env.ORBIT_APPLY !== '1') {
  print('Önizleme tamamlandı; ORBIT_APPLY=1 ile uygulanabilir.');
} else {
  if (oldExists) {
    if (targetExists) db.getCollection(targetName).drop(); // Empty target only.
    db.getCollection(oldLevels).renameCollection(targetName, false);
  }
  const levels = db.getCollection(targetName);
  if (levels.getIndexes().some(index => index.name === 'day_language_unique')) {
    levels.dropIndex('day_language_unique');
  }
  levels.createIndex({date: 1, langCode: 1}, {
    name: 'approved_day_language_unique', unique: true,
    partialFilterExpression: {status: 'APPROVED', date: {$type: 'string'}}
  });
  levels.createIndex({langCode: 1, createdAt: 1}, {
    name: 'spare_language_created_at', partialFilterExpression: {date: null}
  });
  const publishedCount = levels.countDocuments({date: {$type: 'string'}});
  if (spareExists) {
    for (const spare of db.getCollection(spareName).find()) {
      const copy = {...spare, date: null, puzzleId: 0, revision: 0,
        status: spare.approvedAt == null ? 'DRAFT' : 'APPROVED'};
      const existing = levels.findOne({_id: spare._id});
      if (existing) {
        if (existing.date != null || existing.templateId !== spare.templateId
            || existing.status !== copy.status) {
          throw Error('Taşınmış yedek uyuşmuyor; kaynak korunuyor.');
        }
      } else {
        levels.insertOne(copy);
      }
    }
    if (levels.countDocuments({date: null}) !== spareCount
        || levels.countDocuments({date: {$type: 'string'}}) !== publishedCount) {
      throw Error('Kayıt sayısı uyuşmuyor; kaynak yedek koleksiyonu korunuyor.');
    }
    db.getCollection(spareName).drop();
  }
  printjson({levels: levels.countDocuments({}),
    published: levels.countDocuments({date: {$type: 'string'}}),
    spares: levels.countDocuments({date: null}),
    oldCollections: [oldLevels, spareName].filter(exists)});
}
