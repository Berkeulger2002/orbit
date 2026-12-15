# Orbit

Günlük kelime bulmacasının Spring Boot API'si, React oyuncu/panel arayüzü ve yerel üretici araçları bu depodadır.

## Dizinler

- `backend/src/main/java`: oyuncu ve yönetici API'leri, oyun oturumları, bölüm yayını, istatistikler ve MongoDB erişimi.
- `backend/src/test/java`: backend testleri ve yalnızca `local` profiliyle test sınıf yolunda çalışan demo başlangıç yardımcıları. Bunlar üretim JAR'ına girmez.
- `frontend`: React/Vite oyuncu ve yönetici ekranları. API'siz örnek bölüm `frontend/src/demo` içindedir; oyun kuralları `frontend/src/game/game.ts` içindedir.
- `generator/cli.py`: aday üreticisinin komut satırı girişi. Kelime seçimi, şablonlar, tahta doldurma, karıştırma, par hesabı ve kontroller ayrı `generator/` modüllerindedir.
- `backend/test-fixtures` ve `generator/tests`: ortak durum örnekleri ve Python üretici testleri.
- `scripts`: kelime içe aktarma aracı.

## Yerelde çalıştırma

Java 21, Maven wrapper, Node/npm, Python 3 ve Docker gerekir. MongoDB replica set ilk kurulumunda:

```bash
docker compose -f compose.orbit-mongo.yaml up -d
docker exec orbit-mongo-rs mongosh --quiet --eval 'rs.initiate({_id:"rsOrbit",members:[{_id:0,host:"localhost:27017"}]})'
```

`rs.initiate` yalnızca ilk kurulum içindir. Backend normal başlatma komutu:

```bash
export ORBIT_ADMIN_TOKEN='yerel-gizli-token'
cd backend
./mvnw spring-boot:run
```

Boş bir yerel veritabanına bugünün örnek bölümünü eklemek ve yerel istatistik uzlaştırıcısını çalıştırmak için, backend'i bunun yerine test sınıf yolu ve `local` profiliyle başlatın:

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.useTestClasspath=true -Dspring-boot.run.profiles=local
```

Frontend için ayrı terminalde:

```bash
cd frontend
npm install
cp .env.example .env.local
npm run dev
```

Oyuncu ekranı `http://localhost:5173`, backend `http://localhost:8082` adresindedir. Yönetici ekranı için `frontend/.env.local` dosyasına `VITE_ORBIT_ADMIN_PROXY=true` ve aynı `ORBIT_ADMIN_TOKEN` değerini ekleyin; Vite bu durumda yönetici isteklerini yalnızca yerel backend'e iletir. Panelden aday üretmek için proje kökünde `python3 -m venv .venv` ve `.venv/bin/python -m pip install -r generator/requirements.txt` çalıştırın. Panel bu Python ortamını ve, ayrıca ayarlanmadıysa, backend'in yerel Mongo adresini kullanır. Staging veritabanı için `ORBIT_MONGODB_URI` değerini `frontend/.env.local` içinde açıkça tanımlayın. API bağlantısı tanımlanmazsa frontend kendi örnek bölümünü gösterir.

## Bölümden oyuna

1. Ayrı üretici komutu onaylı `words` kayıtlarıyla aday JSON dosyalarını hazırlar. Son 60 gündeki yayımlanmış bölüm kelimeleri aday havuzundan çıkarılır. Panelden yüklenen aday `POST /api/admin/levels/validate` ile doğrulanır.
2. Aday `POST /api/admin/levels/standby` ile yedek olarak kaydedilir ve `/standby/{id}/approve` ile onaylanır.
3. `POST /api/admin/levels/publish`, onaylı yedeği bir tarihe yayınlar. Yayınlanan bölüm `levels` koleksiyonunda tutulur; eski revizyonlar arşiv için kalır.
4. Oyuncu `GET /api/level/today?lang=tr` veya arşivden tarihli bölüm alır. `POST /api/start` oturumu başlatır; bitişte `POST /api/result` sonucu doğrular. Her kullanıcı, tarih ve revizyon için tek oyun kaydı tutulur.

Günlük bölüm, başlatma ve sonuç yolları İstanbul tarihine göre yalnızca bugün ve dün için açıktır. Daha eski günler, oyuncu oturumu gerektiren `/api/archive/level`, `/api/archive/start` ve `/api/archive/result` yollarından oynanır. API'deki POST gövdeleri en fazla 8 KB'dir. Tek uygulama süreci içinde kaynak IP başına dakikada 120 POST ve saatte 5 misafir hesabı sınırı uygulanır. `ORBIT_TRUSTED_PROXY_CIDRS` boşsa IP doğrudan bağlantıdan alınır; güvenilir yük dengeleyici adresleri bu değişkende tanımlanırsa yalnız onlardan gelen isteğin `X-Forwarded-For` başlığındaki son IP kullanılır. Yük dengeleyicinin bu başlığa gerçek istemci IP'sini eklediğinden ve backend'e doğrudan erişimi sınırladığından emin olun. Dağıtık kurulumda sayaçlar ağ geçidinde veya ortak depoda tutulmalıdır.

Testler: backend için `./mvnw test`, frontend için `cd orbit-frontend && npm test && npm run build`. Frontend'e özgü ayrıntılar [orbit-frontend/README.md](orbit-frontend/README.md) içindedir.

## Kelime importu

`words` kayıtları MongoDB `ObjectId` türünde `_id` ile `word`, `langCode`, `length`, `rank`, `tier`, `pos`, `status`, `blockReason`, `source` ve `updatedAt` alanlarını taşır. Kaynak olarak UTF-8 CSV, TSV, JSON listesi veya JSONL verilebilir. Satırda `word` (veya `kelime`) zorunludur; `rank`, `tier` (1–3), `pos` ve `source` isteğe bağlıdır. Eksik sınıflandırma alanları `null` kalır; yeni kelimeler editör onayı için `pending` başlar. Birden fazla kaynakta aynı kelime varsa komutta ilk verilen kaynak önceliklidir.

```bash
python3 scripts/orbit_import_words.py --source /tam/yol/kelimeler.csv
python3 scripts/orbit_import_words.py --source /tam/yol/kelimeler.csv --apply
```

İlk komut yalnızca dosyayı kontrol eder ve sayı verir. `--apply` yerel `orbit-mongo-rs` konteynerinin `orbit` veritabanına yazar; `--database` ve `--container` seçenekleri değiştirilebilir. Tekrar çalıştırma aynı kayıtları çoğaltmaz. İçe aktarma mevcut kelimelerin editörce verilmiş `status` ve `blockReason` alanlarını değiştirmez. GDD 10.3 dosyaları elde olmadığından [Orbit başlangıç kelime kaynağı](words/README.md) ayrıca hazırlandı. TDK sitesine toplu istek yapılmaz.

Yönetim panelindeki **Kelimeler** sekmesi `GET /api/admin/words` üzerinden arama, durum ve seviye filtresi sunar. Seçilen kelime `POST /api/admin/words/{id}/status` ile `ok`, `pending` veya gerekçeli `blocked` durumuna alınır. Bu yönetici yolları admin token gerektirir.

Üretimde yalnızca `ok` durumundaki 3–6 harfli Türkçe kelimeler kullanılır. Henüz onaylı kelime yoksa üretim hata verir. Kaydedilen adayda kullanılan kelimeler, kelime listesi özeti, seed, yöntem, üretici sürümü, üretim zamanı, hedef tarih ve dışlanan kelime sayısı korunur; `difficulty.avgTier` seçilen kelimelerin seviyesinden hesaplanır. Bir kelime engellendiğinde yaklaşan bölümlerdeki kullanımı kelime sayfasında uyarı olarak görünür; kaydedilmiş tahtalar değişmez.
Yayınlama, yedekteki kelimeleri çözüm tahtasından yeniden çıkarır ve hepsinin o anda `ok` olduğunu denetler. Sonradan engellenmiş bir kelimeyi içeren aday yayımlanmaz.

## Ayrı üretici komutu

Komut `ORBIT_MONGODB_URI` bağlantısındaki `words` ve son 60 günün `levels` kayıtlarını **yalnızca okur**. Yerel Mongo veya staging bağlantısı aynı şekilde kullanılır; Docker komutu gerekmez. Önce `python3 -m pip install -r generator/requirements.txt` çalıştırılır ve URI içinde veritabanı adı bulunur. Komutu terminalden çalıştırırken `ORBIT_MONGODB_URI` ortam değişkenini tanımlayın. Yerel yönetici paneli önce `frontend/.env.local`, sonra proje kökündeki `.env.local` değerini kullanır; ikisi de yoksa backend ile aynı yerel Mongo adresine bağlanır. Her gün için üç aday JSON üretir; her aday tam 5 kelime, 3–6 harf, 15–20 hücre, yaklaşık %25 hediye hücre, par 8–11 ve par+5 hak sınırlarını karşılar. Üretici serbest şekillerin yanında 3 hazır şekil ailesi (tarak, basamak ve köprü) kullanır; 131 hazır şablonun 100 ayrı hücre şekli vardır. Backend Python başlatmaz.

```bash
python3 generator/cli.py generate --from 2026-12-05 --days 2 --output generated
python3 generator/cli.py check generated/*.json
```

`generate` için test amaçlı `--snapshot /tam/yol/snapshot.json` kullanılabilir; bu seçenek Mongo bağlantısını açmaz. `push` yalnızca HTTPS staging alan adına istek gönderir; `ORBIT_ADMIN_TOKEN` ortam değişkenini kullanır ve adayları yedek olarak kaydeder. Örnek: `python3 generator/cli.py push generated/*.json --staging-url https://staging.example.com`. Üretim ortamına bu komutla gönderim yapılmaz. Panelin **Yeni bölüm oluştur** alanı JSON dosyasını önizler ve tek adımla yayımlar. Başlangıç kaynağında 617 kelime vardır; inceleme listesi 590 kelimeyi onaylar, 27 kelimeyi editör incelemesine bırakır.

Panelde **Yeni üç aday üret** düğmesine her basış yeni bir aday serisi oluşturur. Üç aday farklı şekil ailelerinden seçilir; şekilleri birbirinden ve aynı sekmede son dört basışta üretilen şekillerden farklıdır. Son 12 şekil sayfa yenilense de oturum boyunca hatırlanır. Komut satırında farklı bir seri için `--variation deneme-2`, önceki şekilleri dışlamak için `--exclude-shapes` ile en fazla 12 adayın hücre koordinatlarını içeren JSON listesi verilebilir. Aynı tarih, kelime havuzu, varyasyon ve dışlama listesi aynı adayları yeniden üretir. Varyasyon verilmediğinde aynı tarih yine tekrarlanabilir bir seri üretir.

## Yerel Orbit Battle seviye adayları

`generator/battle.py` günlük bölüm üretiminden bağımsız olarak onaylı `words`
kayıtlarını **yalnızca okur** ve yerel JSON adayları üretir. Seçilen adaylar
6×6 sınırında, 5–7 farklı kelime ve 18–25 aktif hücre içerir. 2–6 harfli
kelimeler desteklenir; mevcut başlangıç sözlüğünde iki harfli kelime yoktur.
Üretilen yeni adaylar kendiliğinden veritabanına kaydedilmez veya oyunculara
sunulmaz; deneme havuzuna ayrı bir doğrulama adımıyla eklenir.

```bash
python3 -m pip install -r generator/requirements.txt
ORBIT_MONGODB_URI='mongodb://127.0.0.1:27019/orbit?replicaSet=rsOrbit&directConnection=true' \
  python3 generator/battle.py generate --seed 42 --count 3 --output generated-battle
python3 generator/battle.py check generated-battle/*.json
```

MongoDB bağlantısı olmadan aynı komuta `--snapshot /tam/yol/words.json`
verilebilir. Snapshot, `{"words":[{"word":"KALEM","status":"ok","tier":1}]}`
biçimindeki onaylı kelime kayıtlarını içerir; üretim yalnız `ok` kayıtlarını
kullanır. Gerçek üretim için yeterli uzunluk ve kesişim çeşitliliği gerekir.
Üretim tekrarlanabilirdir: aynı seed ve kelime havuzu aynı adayları verir.
`shapeHash` geometrinin dönme ve yansımalarını birleştirir; `puzzleHash`
çözümlü bulmacayı başlangıç karışımından bağımsız tanımlar; `levelHash`
başlangıç karışımını ve kural sürümünü de içerir. Bu JSON dosyalarında çözüm
bulunduğundan oyuncu API'sine doğrudan gönderilmemelidir.

Yerel çevrimiçi denemede, bu üreticiyle hazırlanıp doğrulanmış 100 farklı 6×6
bulmaca `backend/src/main/resources/battle/pool/` altında paketlenir. Havuz
dosyaları çözümü içerdiğinden yalnız backend'dedir. Her paketli kelimenin
baykuş ipucu vardır; 100 bölüm için mevcut onaylı kelimeler yeterli olduğundan
veritabanına yeni kelime eklenmedi. Havuzdaki herhangi iki bölüm en fazla
iki kelime paylaşır; tek bir kelime en fazla on bölümde geçer. Her maç
için iki oyuncunun
`battle-player-history` kayıtları kontrol edilir. İki oyuncu için de yeni olan
bulmaca seçilir ve geçmiş kayıtları maçla aynı MongoDB işleminde, tahta
istemciye gösterilmeden önce yazılır. Havuz tükenirse eski bulmaca verilmez;
oyuncu yeni arama açamaz. İki yeni oyuncu aynı eşleşmeyle 100 farklı bölüm
oynayabilir; farklı geçmişleri olan oyuncuların ortak kalan bölüm sayısı daha
az olabilir. Ortak yeni bölümü olmayan iki oyuncu birbirini
eşleştirmez; diğer uygun oyuncuları beklemeye devam eder. Havuzu büyütmek için
yeni adayların aynı kontrollerden
geçirilip pakete eklenmesi gerekir.

## Yerel iki oyunculu Battle prototipi

`cd frontend && npm run dev` ile geliştirme sunucusunu açıp
`http://localhost:5173/battle/local` adresine gidin. İki oyuncu aynı cihazda
sırayla iki harf seçerek takas yapar. Yanlış takas tahtada kalır ve sıra diğer
oyuncuya geçer. Yeni doğru harf 2 puan, yeni tamamlanan kelime 10 ek puan
kazandırır. Bulmaca çözülünce veya 18 hamle dolunca yüksek puan kazanır.
**Yeniden oyna** başlangıç sırasını değiştirir. Bu ekran yalnız geliştirme
sunucusunda açılır; yerel örnek tahtası ve çözümü üretim paketine eklenmez.
Bu aynı cihaz prototipinde veritabanı kaydı, çevrimiçi eşleşme veya tur saati yoktur.

## İki cihazda Orbit Battle denemesi

Çevrimiçi Battle, singleplayer'dan ayrı `/battle` ekranındadır. Şimdilik
yalnız yerel deneme amaçlıdır ve varsayılan olarak kapalıdır. Önce MongoDB'yi
ve backend'i başlatın; backend terminalinde `ORBIT_BATTLE_ENABLED=true` ayarlayın.
Frontend için `frontend/.env.local` içinde
`VITE_ORBIT_BATTLE_ENABLED=true` ve `VITE_ORBIT_API_BASE_URL=http://SUNUCU_IP:8082`
tanımlayın. Backend'deki `ORBIT_ALLOWED_ORIGINS` değerine de
`http://SUNUCU_IP:5173` adresini ekleyin. Ardından `cd frontend && npm run dev`
çalıştırıp iki farklı cihazdan aynı ağdaki `http://SUNUCU_IP:5173/battle`
adresini açın. İki oyuncu da **Rakip ara** düğmesine basar. Aynı tarayıcıdaki
iki normal sekme aynı misafir oturumunu kullandığından eşleşmez; iki ayrı
cihaz, tarayıcı profili veya gizli pencere kullanın.

Belirli bir arkadaşla oynamak için iki oyuncu da `/battle` ekranında benzersiz
bir kullanıcı adı kaydeder. İlk oyuncu arkadaşının tam kullanıcı adını girip
**Maç isteği at** der; diğer oyuncu gelen isteği **Kabul et** ile başlatır veya
reddeder. İstek beş dakika geçerlidir. Maç bitince **Tekrar oyna** aynı rakibe
rövanş isteği gönderir; iki oyuncu da bu düğmeye basarsa ikinci basış isteği
kabul eder. Rövanşta iki oyuncunun da daha önce görmediği başka bir bölüm
seçilir. Deneme havuzu tükenirse eski bir bölüm tekrarlanmaz ve yeni maç
başlatılamaz. Kullanıcı adı mevcut misafir veya host oturumuna bağlıdır;
ayrı bir parola ve arkadaş listesi henüz yoktur.

Her Battle maçında iki oyuncunun da bir **Baykuş** ve bir **Harf jokeri** hakkı
vardır; rövanş yeni maç olduğu için haklar yenilenir. Baykuş, seçilen yatay
veya dikey kelimenin ipucunu yalnız kullanan oyuncuya gösterir; tur harcamaz.
Harf jokeri yalnız kendi turunda kullanılabilir. Seçilen yanlış hücreye doğru
harfi tahtadaki başka bir hücreyle takas ederek getirir; tur ve süre sıfırlanmaz,
oluşan doğru harf ve kelimeler normal puanlanır. Paketlenmiş deneme havuzunun
ipuçları `BattleClues` içindedir; adminin yayımladığı bölümün ipuçları ise
bölümle birlikte MongoDB'ye kaydedilir.

Admin panelindeki **Multiplayer 6×6** sekmesi günlük bölümlerden ayrıdır.
Yerelde `VITE_ORBIT_ADMIN_PROXY=true` ile açıldığında onaylı MongoDB
kelimelerinden **6×6 aday üret** düğmesi çalışır. Adayın başlangıcını ve
çözümünü inceleyip her kelime için baykuş ipucu girin; **Doğrula** ardından
**Battle havuzuna yayınla** ile `battle-levels` koleksiyonuna kaydedin. Üretici
yerel proxy olmadan çalışan admin panelinde kullanılmaz; aynı sekmeye
`generator/battle.py generate --seed 42 --count 1 --exact-6x6` çıktısındaki
JSON dosyasını yükleyip yayımlayabilirsiniz. Yayınlanan bölüm yeni maçlarda
hemen kullanılabilir; sürmekte olan maçın tahtası değişmez. Backend'de
`ORBIT_BATTLE_ENABLED=true` olmalıdır.

Admin panelindeki **Multiplayer maçları** sekmesi, `battle-matches` kayıtlarından
biten ve süren maçları ayrı ayrı listeler. Oyuncu adları, başlangıç zamanı,
puanlar, kazanan, hamle sayısı ve bölüm kimliği gösterilir. Liste sayfalıdır;
bulmaca çözümü bu rapor API'sine gönderilmez.

Sunucu multiplayer'da 15 saniyelik turu, tek takası ve puanı yönetir; toplam
hamle sınırı yoktur. WebSocket değişikliği anında bildirir. Bağlantı kesilen
oyuncu 20 saniyede dönmezse kaybeder; aynı oturumla zamanında dönerse maç sürer.
WebSocket değişiklikleri anında bildirir; bağlıyken aktif ve bekleyen maçlar 5 saniyede,
boş ekran 60 saniyede bir yedek kontrol yapar. Bağlantı kesilirse 3 saniyelik
kontrole döner. `battle-matches` koleksiyonunda bekleyen ve aktif
maçlar tutulur. Deneme havuzunda 100 bölüm vardır ve çok sunuculu
WebSocket dağıtımı henüz eklenmedi. Staging'de açmadan önce havuzun kapasitesi
ve gerçek cihazlarda eşleşme davranışı gözden geçirilmelidir.

Staging denemesinde backend için `ORBIT_BATTLE_ENABLED=true`, frontend derlemesi
için `VITE_ORBIT_BATTLE_ENABLED=true` gerekir. `application-staging.properties`
misafir oturumlarını kapatır: iki ayrı host hesabının token'ını kullanın veya
yalnız kapalı staging denemesinde `ORBIT_ALLOW_GUESTS=true` ayarlayın. Frontend
ve API aynı HTTPS origin'inde sunuluyorsa WebSocket yolu `/api/battle/ws` için
proxy'nin bağlantı yükseltmesini geçirmesi gerekir. İki farklı cihazda
`/battle` açıp ayrı oturumlarla **Rakip ara** düğmesine basın; hamle, süre dolması
ve yeniden bağlanma sonrasında iki ekranda da aynı tahta, puan ve sürümü
kontrol edin. Bu bayraklar prod ortamında test bitene kadar kapalı kalmalıdır.

## Panel akışı

`levels` kayıtları ayrıca Compass'ta okunabilen `wordTexts`, `solutionRows` ve `startRows` alanlarını tutar. Satır alanları her elemanı bir tahta satırı olan dizilerdir; örneğin `["·M··", "KALE", "·S··", "·A··"]`. Bunlar hücre ve harf dizilerinden otomatik türetilen önizlemelerdir; oyun doğrulaması hücre ve harf dizilerini kullanır. Yeni kayıtlar bu alanları otomatik yazar; eski kayıtlarda alanlar eksik olabilir.

Yönetim panelinde **Bölümler** sekmesi 30 günlük takvimi gösterir. Gün seçildikten sonra yerel panelde **Üç aday üret** ile adaylar hazırlanabilir. Ayrı üreticinin staging'e gönderdiği adaylar da hedef günün altında görünür. Adayın kelimeleri, par ve tahtası incelenir; **Adayı oyna** gerçek `game.ts` takas kurallarıyla deneme yapar. **Bu adayı yayımla** taslak oluşturma, onay ve yayınlamayı tek MongoDB transaction'ında tamamlar; başarısızlıkta taslak kalmaz. **Yedek bölümler** alanından mevcut bir yedek de tek adımla yayımlanabilir. Yayınlayan kimlik şu anda `admin-panel` olarak kaydedilir. İstatistikler ve kelimeler ayrı sekmelerdedir.

## Host köprüsü

Host entegrasyonu için frontend derlemesinde `VITE_ORBIT_HOST_ORIGIN` tam parent origin olarak verilir. Oyun yalnızca bu origin'den, `window.parent` tarafından gönderilen mesajları kabul eder. Oyun `ORBIT_READY` yollar; host `ORBIT_CONTEXT` ile `{playerId, token, premium, theme, safeArea}` döner. `theme` `light|dark`, `safeArea` piksel cinsinden `{top,right,bottom,left}` değerleridir. Oyun `ORBIT_GAME_STARTED`, doğrulanmış sonuçtan sonra `ORBIT_GAME_FINISHED` ve kapatma düğmesinde `ORBIT_CLOSE` yollar.

`token`, `host.<base64url(playerId)>.<epochSecondsExpiry>.<base64url(HMAC-SHA256)>` biçimindedir; imzalanan metin ilk üç parçadır. Backend `ORBIT_HOST_SECRET` (en az 32 karakter) ile imzayı doğrular ve oyuncuyu `host:<playerId>` olarak tanır. Token en fazla 24 saatlik olabilir. Host modu açıksa frontend misafir oturumu açmaz; staging ve prod profillerinde `/api/auth/guest` de kapalıdır. Bağımsız yerel kullanımda misafir akışı sürer. Secret frontend'e verilmez.

Ek hamlede oyun `ORBIT_AD_REQUEST` mesajını `{placement:'extra_moves',date,revision,premium,requestId}` ile gönderir. Host ödül gerçekleşince `ORBIT_AD_RESULT` olarak `{requestId,rewarded:true,proof}` döner. `proof`, `ad.<base64url(host:playerId)>.<date>.<revision>.<epochSecondsExpiry>.<base64url(HMAC-SHA256)>` biçimindedir; ilk beş parça imzalanır ve en fazla 24 saat geçerlidir. Backend üretim secret'ı tanımlandığında +3 hamleyi bu kanıt olmadan kabul etmez. Oyun sonunda Premium olmayan oyuncu için `ORBIT_AD_REQUEST` `{placement:'end_game',date,outcome,requestId}` yollar; host reklamı kendi kurallarına göre gösterir. Bu mesaj sözleşmesi proje tarafında tanımlanmıştır; host uygulamasının buna uyarlanması gerekir.

## Dağıtım ve CI

Backend `backend/Dockerfile`, frontend `frontend/Dockerfile` ile derlenir. Frontend derlemesinde `VITE_ORBIT_API_BASE_URL` HTTPS API adresi, host içinde çalışacaksa `VITE_ORBIT_HOST_ORIGIN` de kesin host origin olarak verilir. Uygulama açılışında yalnızca indeksler oluşturulur; veri taşıma veya silme yapılmaz. `.github/workflows/ci.yml`, MongoDB replica set üzerinde backend testlerini, frontend test ve derlemesini, Python üretici testlerini çalıştırır.

Dağıtım kontrol listesi:

1. `SPRING_PROFILES_ACTIVE=staging` veya `prod` seçin; `ORBIT_MONGODB_URI`, `ORBIT_ADMIN_TOKEN`, `ORBIT_ALLOWED_ORIGINS` ve `ORBIT_HOST_SECRET` değerlerini ortamda tanımlayın.
2. `ORBIT_TRUSTED_PROXY_CIDRS` değerine **backend'e doğrudan bağlanan kendi yük dengeleyicinizin gerçek CIDR aralıklarını** yazın. Staging ve prod bu değer boşsa başlamaz. Yük dengeleyici `X-Forwarded-For` başlığına gerçek istemci IP'sini sona eklemeli; backend'e doğrudan erişim kapalı olmalıdır.
3. Eski veritabanından geçiyorsanız indekslerle çakışan eski veriyi dağıtımdan önce temizleyin. Yeni uygulama bunu açılışta taşımaz. Gerçek secret dosyalarını repoya koymayın. Örnek anahtarlar `.env.example` dosyasındadır.
