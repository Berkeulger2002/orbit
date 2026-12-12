# Tek sunuculuk Orbit denemesi

Bu düzen 1 GB RAM'li Ubuntu sunucusunda MongoDB, Spring API ve Caddy'yi çalıştırır. Java heap'i 256 MB, MongoDB WiredTiger önbelleği 256 MB ile sınırlandırılır. İlk kurulum ve güncellemelerde imajlar daha güçlü bir makinede derlenip sunucuya aktarılmalıdır.

Sunucuda `runtime.env` dosyasını oluşturun ve yalnız root tarafından okunabilir yapın (`chmod 600 runtime.env`). Gerekli değerler:

```dotenv
ORBIT_MONGODB_URI=mongodb://127.0.0.1:27017/orbit?replicaSet=rsOrbit&directConnection=true
ORBIT_ALLOWED_ORIGINS=https://135-181-46-47.sslip.io
ORBIT_TRUSTED_PROXY_CIDRS=127.0.0.1/32
ORBIT_ALLOW_GUESTS=true
ORBIT_BATTLE_ENABLED=true
ORBIT_ADMIN_TOKEN=<rastgele-uzun-token>
ORBIT_HOST_SECRET=<en-az-32-karakter-rastgele-secret>
```

`mongo` servisini başlatıp tek üyeli replica set'i `rs.initiate({_id:"rsOrbit",members:[{_id:0,host:"127.0.0.1:27017"}]})` ile bir kez kurun. Sonra `api` ve `web` servislerini başlatın. `dist/` klasörü frontend derlemesinin çıktısıdır; `orbit-backend:demo` imajı da önceden yüklenmiş olmalıdır.

Multiplayer denemesi için frontend'i `VITE_ORBIT_BATTLE_ENABLED=true` ve
`VITE_ORBIT_API_BASE_URL=https://135-181-46-47.sslip.io` ile derleyin.
Oyuncu ekranı `/battle`, maç raporu ise `/admin` içindeki **Multiplayer maçları**
sekmesidir. İki ayrı cihazda eşleşme, davet, joker ve rövanş akışını doğrulayın.

`sslip.io` adresi IP'den türetilen ücretsiz ortak bir DNS adıdır; IP değişirse adres de değişir. Uzun süreli kullanıma kendi alan adınızı bağlayın. Bu düzen yalnız tek sunuculuk deneme içindir; kalıcı ortamda MongoDB yetkilendirmesi, yedekleme ve daha fazla RAM gerekir.

Yönetici ekranı `/admin` adresindedir. Yönetici token'ı sunucudaki `/opt/orbit-demo/runtime.env` dosyasında saklanır. Adayları tarayıcıda otomatik üretme düğmesi yalnız yerel Vite geliştirme sunucusunda görünür; yayımlanan sayfaya `generator/cli.py` çıktısı olan JSON dosyası yüklenebilir. Şu an yalnız 2026-12-11 günü için bölüm aktarılmıştır; sonraki günler için aday seçip yayımlamak gerekir.
