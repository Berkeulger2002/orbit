# Orbit

Günlük kelime bulmacasının Spring Boot API'si, React oyuncu/panel arayüzü ve yerel üretici araçları bu depodadır.

## Dizinler

- `src/main/java`: oyuncu ve yönetici API'leri, oyun oturumları, bölüm yayını, istatistikler ve MongoDB erişimi.
- `src/test/java`: backend testleri ve yalnızca `local` profiliyle test sınıf yolunda çalışan demo başlangıç yardımcıları. Bunlar üretim JAR'ına girmez.
- `orbit-frontend`: React/Vite oyuncu ve yönetici ekranları. API'siz örnek bölüm `src/demo` içindedir; oyun kuralları `src/game/game.ts` içindedir.
- `generator/cli.py` ve `orbit_level_demo.py`: backend'den bağımsız aday komutu ve tahta üretim motoru.
- `test-fixtures` ve `tests`: frontend/backend ortak durum örnekleri ve Python kontrolü.
- `scripts`: mevcut veriyi yeni modele taşımak veya incelemek için bir defalık araçlar. Çalıştırılmadıkça veriyi değiştirmezler.

## Yerelde çalıştırma

Java 21, Maven wrapper, Node/npm, Python 3 ve Docker gerekir. MongoDB replica set ilk kurulumunda:

```bash
docker compose -f compose.orbit-mongo.yaml up -d
docker exec orbit-mongo-rs mongosh --quiet --eval 'rs.initiate({_id:"rsOrbit",members:[{_id:0,host:"localhost:27017"}]})'
```

`rs.initiate` yalnızca ilk kurulum içindir. Backend normal başlatma komutu:

```bash
export ORBIT_ADMIN_TOKEN='yerel-gizli-token'
./mvnw spring-boot:run
```

Boş bir yerel veritabanına bugünün örnek bölümünü eklemek ve yerel istatistik uzlaştırıcısını çalıştırmak için, backend'i bunun yerine test sınıf yolu ve `local` profiliyle başlatın:

```bash
./mvnw spring-boot:run -Dspring-boot.run.useTestClasspath=true -Dspring-boot.run.profiles=local
```

Frontend için ayrı terminalde:

```bash
cd orbit-frontend
npm install
cp .env.example .env.local
npm run dev
```

Oyuncu ekranı `http://localhost:5173`, backend `http://localhost:8082` adresindedir. Yönetici ekranı için `.env.local` dosyasına `VITE_ORBIT_ADMIN_PROXY=true` ve aynı `ORBIT_ADMIN_TOKEN` değerini ekleyin; Vite bu durumda yönetici isteklerini yalnızca yerel backend'e iletir. API bağlantısı tanımlanmazsa frontend kendi örnek bölümünü gösterir.

## Bölümden oyuna

1. Ayrı üretici komutu onaylı `words` kayıtlarıyla aday JSON dosyalarını hazırlar. Son 60 gündeki yayımlanmış bölüm kelimeleri aday havuzundan çıkarılır. Panelden yüklenen aday `POST /api/admin/levels/validate` ile doğrulanır.
2. Aday `POST /api/admin/levels/standby` ile yedek olarak kaydedilir ve `/standby/{id}/approve` ile onaylanır.
3. `POST /api/admin/levels/publish`, onaylı yedeği bir tarihe yayınlar. Yayınlanan bölüm `levels` koleksiyonunda tutulur; eski revizyonlar arşiv için kalır.
4. Oyuncu `GET /api/level/today?lang=tr` veya arşivden tarihli bölüm alır. `POST /api/start` oturumu başlatır; bitişte `POST /api/result` sonucu doğrular. Tamamlanmış günler yeniden oynanabilir; ilk geçerli sonuç istatistiği belirler.

Günlük bölüm, başlatma ve sonuç yolları İstanbul tarihine göre yalnızca bugün ve dün için açıktır. Daha eski günler, oyuncu oturumu gerektiren `/api/archive/level`, `/api/archive/start` ve `/api/archive/result` yollarından oynanır. API'deki POST gövdeleri en fazla 8 KB'dir. Tek uygulama süreci içinde kaynak IP başına dakikada 120 POST ve saatte 5 misafir hesabı sınırı uygulanır; dağıtık kurulumda bu sayaçlar ağ geçidinde veya ortak depoda tutulmalıdır.

Testler: backend için `./mvnw test`, frontend için `cd orbit-frontend && npm test && npm run build`. Frontend'e özgü ayrıntılar [orbit-frontend/README.md](orbit-frontend/README.md) içindedir.

## Kelime importu

`words` kayıtları `word`, `langCode`, `length`, `rank`, `tier`, `pos`, `status`, `blockReason`, `source` ve `updatedAt` alanlarını taşır. Kaynak olarak UTF-8 CSV, TSV, JSON listesi veya JSONL verilebilir. Satırda `word` (veya `kelime`) zorunludur; `rank`, `tier` (1–3), `pos` ve `source` isteğe bağlıdır. Eksik sınıflandırma alanları `null` kalır; yeni kelimeler editör onayı için `pending` başlar. Birden fazla kaynakta aynı kelime varsa komutta ilk verilen kaynak önceliklidir.

```bash
python3 scripts/orbit_import_words.py --source /tam/yol/kelimeler.csv
python3 scripts/orbit_import_words.py --source /tam/yol/kelimeler.csv --apply
```

İlk komut yalnızca dosyayı kontrol eder ve sayı verir. `--apply` yerel `orbit-mongo-rs` konteynerinin `orbit` veritabanına yazar; `--database` ve `--container` seçenekleri değiştirilebilir. Tekrar çalıştırma aynı kayıtları çoğaltmaz. İçe aktarma mevcut kelimelerin editörce verilmiş `status` ve `blockReason` alanlarını değiştirmez. GDD 10.3 dosyaları elde olmadığından [Orbit başlangıç kelime kaynağı](words/README.md) ayrıca hazırlandı. TDK sitesine toplu istek yapılmaz.

Yönetim panelindeki **Kelimeler** sekmesi `GET /api/admin/words` üzerinden arama, durum ve seviye filtresi sunar. Seçilen kelime `POST /api/admin/words/{id}/status` ile `ok`, `pending` veya gerekçeli `blocked` durumuna alınır. Bu yönetici yolları admin token gerektirir.

Üretimde yalnızca `ok` durumundaki 3–6 harfli Türkçe kelimeler kullanılır. Henüz onaylı kelime yoksa üretim hata verir. Kaydedilen adayda kullanılan kelimeler, kelime listesi özeti, seed, yöntem, üretici sürümü, üretim zamanı, hedef tarih ve dışlanan kelime sayısı korunur; `difficulty.avgTier` seçilen kelimelerin seviyesinden hesaplanır. Bir kelime engellendiğinde yaklaşan bölümlerdeki kullanımı kelime sayfasında uyarı olarak görünür; kaydedilmiş tahtalar değişmez.
Yayınlama, yedekteki kelimeleri çözüm tahtasından yeniden çıkarır ve hepsinin o anda `ok` olduğunu denetler. Sonradan engellenmiş bir kelimeyi içeren aday yayımlanmaz.

## Ayrı üretici komutu

Komut yerel `orbit-mongo-rs` içindeki `words` ve son 60 günün `levels` kayıtlarını **yalnızca okur**. Her gün için üç aday JSON üretir; 4–5 kelime, 3–6 harf, 15–20 hücre, yaklaşık %25 hediye hücre, par 8–11 ve par+5 hak sınırlarını kontrol eder. Yeni tahta şekilleri ile hazır şablonlar birlikte kullanılır. Backend Python başlatmaz.

```bash
python3 generator/cli.py generate --from 2026-12-05 --days 2 --output generated
python3 generator/cli.py check generated/*.json
```

`generate` için test amaçlı `--snapshot /tam/yol/snapshot.json` kullanılabilir. `push` yalnızca HTTPS staging alan adına istek gönderir; `ORBIT_ADMIN_TOKEN` ortam değişkenini kullanır ve adayları yedek olarak kaydeder. Örnek: `python3 generator/cli.py push generated/*.json --staging-url https://staging.example.com`. Üretim ortamına bu komutla gönderim yapılmaz. Panelin **Yeni bölüm oluştur** alanı JSON dosyasını önizler ve tek adımla yayımlar. Başlangıç kaynağında 617 kelime vardır; inceleme listesi 590 kelimeyi onaylar, 27 kelimeyi editör incelemesine bırakır.

Panelde **Yeni üç aday üret** düğmesine her basış yeni bir aday serisi oluşturur. Üç adayın şekilleri birbirinden ve aynı sekmede önceki basışta üretilen şekillerden farklıdır; önceki şekiller sayfa yenilense de oturum boyunca hatırlanır. Komut satırında farklı bir seri için `--variation deneme-2`, önceki şekilleri dışlamak için `--exclude-shapes` ile üç adayın hücre koordinatlarını içeren JSON listesi verilebilir. Aynı tarih, kelime havuzu, varyasyon ve dışlama listesi aynı adayları yeniden üretir. Varyasyon verilmediğinde aynı tarih yine tekrarlanabilir bir seri üretir.

## Panel akışı

`levels` kayıtları ayrıca Compass'ta okunabilen `wordTexts`, `solutionRows` ve `startRows` alanlarını tutar. Satır alanları her elemanı bir tahta satırı olan dizilerdir; örneğin `["·M··", "KALE", "·S··", "·A··"]`. Bunlar hücre ve harf dizilerinden otomatik türetilen önizlemelerdir; oyun doğrulaması hücre ve harf dizilerini kullanır. Eski seviyeler için `scripts/orbit_backfill_level_previews.js` varsayılan olarak yalnızca önizleme yapar; `ORBIT_APPLY=1` ile eksik veya eski metin biçimindeki alanları dönüştürür.

Yönetim panelinde **Bölümler** sekmesi 30 günlük takvimi gösterir. Gün seçildikten sonra yerel panelde **Üç aday üret** ile adaylar hazırlanabilir. Ayrı üreticinin staging'e gönderdiği adaylar da hedef günün altında görünür. Adayın kelimeleri, par ve tahtası incelenir; **Adayı oyna** gerçek `game.ts` takas kurallarıyla deneme yapar. **Bu adayı yayımla** taslak oluşturma, onay ve yayınlamayı tek MongoDB transaction'ında tamamlar; başarısızlıkta taslak kalmaz. **Yedek bölümler** alanından mevcut bir yedek de tek adımla yayımlanabilir. Yayınlayan kimlik şu anda `admin-panel` olarak kaydedilir. İstatistikler ve kelimeler ayrı sekmelerdedir.

## Host köprüsü

Host entegrasyonu için frontend derlemesinde `VITE_ORBIT_HOST_ORIGIN` tam parent origin olarak verilir. Oyun yalnızca bu origin'den, `window.parent` tarafından gönderilen mesajları kabul eder. Oyun `ORBIT_READY` yollar; host `ORBIT_CONTEXT` ile `{playerId, token, premium, theme, safeArea}` döner. `theme` `light|dark`, `safeArea` piksel cinsinden `{top,right,bottom,left}` değerleridir. Oyun `ORBIT_GAME_STARTED`, doğrulanmış sonuçtan sonra `ORBIT_GAME_FINISHED` ve kapatma düğmesinde `ORBIT_CLOSE` yollar.

`token`, `host.<base64url(playerId)>.<epochSecondsExpiry>.<base64url(HMAC-SHA256)>` biçimindedir; imzalanan metin ilk üç parçadır. Backend `ORBIT_HOST_SECRET` (en az 32 karakter) ile imzayı doğrular ve oyuncuyu `host:<playerId>` olarak tanır. Token en fazla 24 saatlik olabilir. Host modu açıksa frontend misafir oturumu açmaz; staging ve prod profillerinde `/api/auth/guest` de kapalıdır. Bağımsız yerel kullanımda misafir akışı sürer. Secret frontend'e verilmez.

Ek hamlede oyun `ORBIT_AD_REQUEST` mesajını `{placement:'extra_moves',date,revision,premium,requestId}` ile gönderir. Host ödül gerçekleşince `ORBIT_AD_RESULT` olarak `{requestId,rewarded:true,proof}` döner. `proof`, `ad.<base64url(host:playerId)>.<date>.<revision>.<epochSecondsExpiry>.<base64url(HMAC-SHA256)>` biçimindedir; ilk beş parça imzalanır ve en fazla 24 saat geçerlidir. Backend üretim secret'ı tanımlandığında +3 hamleyi bu kanıt olmadan kabul etmez. Oyun sonunda Premium olmayan oyuncu için `ORBIT_AD_REQUEST` `{placement:'end_game',date,outcome,requestId}` yollar; host reklamı kendi kurallarına göre gösterir. Bu mesaj sözleşmesi proje tarafında tanımlanmıştır; host uygulamasının buna uyarlanması gerekir.

## Dağıtım ve CI

Backend `Dockerfile`, frontend `orbit-frontend/Dockerfile` ile derlenir. Frontend derlemesinde `VITE_ORBIT_API_BASE_URL` HTTPS API adresi, host içinde çalışacaksa `VITE_ORBIT_HOST_ORIGIN` de kesin host origin olarak verilir. Backend ortamında `ORBIT_MONGODB_URI`, `ORBIT_ADMIN_TOKEN`, `ORBIT_ALLOWED_ORIGINS` ve `ORBIT_HOST_SECRET` tanımlanır; örnek değerler `.env.example` dosyasındadır. `SPRING_PROFILES_ACTIVE=staging` veya `prod` seçilir. Gerçek secret dosyaları repoya konmaz. `.github/workflows/ci.yml`, MongoDB replica set üzerinde backend testlerini, frontend test ve derlemesini, Python üretici testlerini çalıştırır.
