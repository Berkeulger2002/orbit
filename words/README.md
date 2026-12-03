# Orbit başlangıç kelimeleri

`orbit-curated-v1.tsv`, Orbit için elle seçilmiş 3–6 harfli Türkçe kelimelerin ilk kaynağıdır. GDD 10.3'ün tarif ettiği kaynak dosyası elde olmadığı için onun yerine geçiyormuş gibi gösterilmez. Bu liste dış bir sözlükten topluca kopyalanmadı ve TDK sitesine toplu istek yapılmadı.

`tier` değerleri editörün ilk zorluk tahminidir: 1 daha kolay, 2 orta. Ölçülmüş sıklık sırası bulunmadığından `rank` bilerek boş bırakılır. Yazım, anlam ve hedef kitle uygunluğu panelde gözden geçirilmelidir. İçe aktarma yeni kelimeleri `pending` yapar; yalnızca `ok` olanlar üreticide kullanılır.

`orbit-curated-v1-review.json` bu kaynağın bütün kelimelerini iki gruba ayırır. `approved` grubundaki 590 kelime, [Zemberek ana sözlüğündeki](https://github.com/ahmetaa/zemberek-nlp/blob/master/morphology/src/main/resources/tr/master-dictionary.dict) girdilerle eşleştirilerek kontrol edildi. Zemberek [Apache 2.0 lisanslıdır](https://github.com/ahmetaa/zemberek-nlp/blob/master/LICENSE). Eşleşmeyen 27 kelime `pendingReview` içindedir; bir kısmı geçerli türemiş sözcük olabilir, ancak otomatik onaylanmaz. Eşleşme tek başına oyuna uygunluk garantisi değildir.

```bash
python3 scripts/orbit_import_words.py --source words/orbit-curated-v1.tsv
python3 scripts/orbit_import_words.py --source words/orbit-curated-v1.tsv --apply
```

İkinci komut yerel `orbit` veritabanına yazar. Tekrar çalıştırıldığında editörün verdiği `status` ve `blockReason` kararları korunur. Kelime kaynağında değişiklik yapıldığında aynı kontrol ve import tekrar çalıştırılabilir.

İnceleme listesindeki 590 kelimeyi yalnızca hâlâ `pending` durumundaysa onaylamak için:

```bash
python3 scripts/orbit_approve_reviewed_words.py --source words/orbit-curated-v1.tsv --review words/orbit-curated-v1-review.json
python3 scripts/orbit_approve_reviewed_words.py --source words/orbit-curated-v1.tsv --review words/orbit-curated-v1-review.json --apply
```

İlk komut kuru çalıştırmadır. İkinci komut başka kaynakları veya daha sonra `blocked` yapılmış kayıtları değiştirmez.
