# Orbit frontend · ilk oynanabilir sürüm

React, TypeScript ve Vite ile kurulmuş temel oyun ekranı. Açık renkli bir bulmaca zemini üzerinde köşeli harf taşları, renkten bağımsız durum işaretleri, hamle sayacı, sonuç ve kısa yardım/istatistik panelleri bulunur.

## Yerelde çalıştırma

```bash
cd orbit-frontend
npm install
cp .env.example .env.local
npm run dev
```

`.env.local` içindeki `VITE_ORBIT_API_BASE_URL=http://localhost:8082` Spring Boot uygulamasına bağlanır. Veritabanında **bugün için APPROVED** bir bölüm olmalı. Frontend varsayılan olarak `http://localhost:5173` üzerinde açılır; backend CORS ayarlarında bu origin bulunmalıdır. Aynı ağa açık bir telefon veya WebView için `localhost`, telefonun kendisini gösterir; erişilebilir backend URL’si gerekir.

`.env.local` olmadan örnek yedi hücreli bölümle API'siz önizleme açılır. Örnek ilerleme yalnızca o tarayıcıda saklanır; **Yeniden oyna** düğmesi örneği sıfırlar. Gerçek günlük oyunda sıfırlama düğmesi yoktur.

Backend bağlantısı açıkken önce günün bölümü alınır, sonra guest oturumu oluşturulur veya kayıtlı oturum kullanılır ve `/api/start` başarılı olunca oyun açılır. Backend kapalıysa veya bugün için onaylı bölüm yoksa hata ekranı görünür. `localhost:8082` adresi yalnızca aynı bilgisayardaki tarayıcıdan çalışır; yayınlanan önizleme sitesi bu adrese erişemez.

## Bağlanan akış

- `GET /api/level/today?lang=tr` bölümü getirir.
- `POST /api/auth/guest` oyuncu oturumu ve bearer token sağlar; oturum cihazda saklanır.
- `POST /api/start` aynı gün için tekrar çağrılabilir.
- Her hamle yerel olarak kaydedilir. Bitmiş sonuç `POST /api/result` ile gönderilir; ağ kesilirse yeniden açılışta, çevrimiçi olunca veya düğmeyle tekrar denenir.
- `GET /api/user-summary?userId=…` istatistik panelinin temel sayılarını getirir.

Bu ilk sürümde ekstra hamle/reklam, Bundle host köprüsü, günlük dağılım grafiği ve etkileşimli öğretici henüz yok. Backend’in guest oturumu kullanılır; Bundle oyuncu kimliği entegrasyonu ayrı bir adımdır. Üretimde bu frontend ile backend aynı uygun ağ üzerinden erişilebilir olmalıdır.
