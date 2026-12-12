package com.bundle.orbit.battle;

import com.bundle.orbit.level.LevelPayload;
import java.util.Map;

/** Curated clues for every word in the packaged Battle pool. */
final class BattleClues {
    private static final Map<String, String> CLUES = Map.ofEntries(
            Map.entry("ADA", "Dört yanı suyla çevrili kara parçası."),
            Map.entry("ADET", "Bir şeyin sayısını belirten miktar."),
            Map.entry("ANA", "Bir çocuğun annesi."),
            Map.entry("ARMUT", "Altı geniş, üstü dar olabilen sulu meyve."),
            Map.entry("AYRAN", "Yoğurt, su ve tuzla yapılan içecek."),
            Map.entry("BALKON", "Bir yapının dışarıya açılan korkuluklu çıkıntısı."),
            Map.entry("BARDAK", "İçecek koymaya yarayan kap."),
            Map.entry("DÜN", "Bugünden bir önceki gün."),
            Map.entry("DİLEK", "Gerçekleşmesi istenen şey."),
            Map.entry("EKİP", "Bir işi birlikte yapan kişiler topluluğu."),
            Map.entry("ELEMAN", "Bir topluluğun veya bütünün üyesi."),
            Map.entry("EMİR", "Uyulması istenen kesin buyruk."),
            Map.entry("GAZETE", "Haberleri düzenli olarak yayımlayan basılı yayın."),
            Map.entry("HATIRA", "Geçmişten akılda kalan olay."),
            Map.entry("KAPI", "Bir yere girip çıkmayı sağlayan açılır bölüm."),
            Map.entry("KASABA", "Köyden büyük, şehirden küçük yerleşim yeri."),
            Map.entry("KÖK", "Bitkinin toprak altındaki besin alan bölümü."),
            Map.entry("KİM", "Bir kişinin kimliğini sormaya yarayan sözcük."),
            Map.entry("MAKİNE", "Enerji kullanarak iş yapan düzenek."),
            Map.entry("MANTIK", "Doğru düşünmenin kurallarını inceleyen alan."),
            Map.entry("MART", "Yılın üçüncü ayı."),
            Map.entry("MASA", "Üzerinde yemek yenen ya da çalışılan mobilya."),
            Map.entry("MEYVE", "Bir bitkinin yenebilen, tohum taşıyan ürünü."),
            Map.entry("MİKROP", "Hastalık yapabilen çok küçük canlı."),
            Map.entry("MİLLET", "Ortak kültür ve geçmişi paylaşan insan topluluğu."),
            Map.entry("NİYE", "Bir neden sormak için kullanılan sözcük."),
            Map.entry("ODA", "Bir yapının duvarlarla ayrılmış bölümü."),
            Map.entry("PAMUK", "Yumuşak lifleri kumaş yapımında kullanılan bitki."),
            Map.entry("PEYNİR", "Sütten yapılan, kahvaltıda sık yenilen yiyecek."),
            Map.entry("PİS", "Temiz olmayan."),
            Map.entry("RAY", "Trenin üzerinde ilerlediği metal yol."),
            Map.entry("REÇETE", "Hekimin ilaç ve kullanımını yazdığı belge."),
            Map.entry("ROL", "Oyuncunun canlandırdığı karakter veya görev."),
            Map.entry("SABAH", "Günün başlangıç saatleri."),
            Map.entry("SATMAK", "Bir malı bedel karşılığında vermek."),
            Map.entry("SÜRE", "Bir işin başlangıcı ile bitişi arasındaki zaman."),
            Map.entry("TABAN", "Bir nesnenin alttaki dayanak bölümü."),
            Map.entry("TABİAT", "Doğada bulunan varlıkların tümü."),
            Map.entry("TAKIM", "Birlikte çalışan veya yarışan kişiler grubu."),
            Map.entry("TEL", "İnce, uzun metal iplik."),
            Map.entry("TOP", "Oyunlarda kullanılan yuvarlak nesne."),
            Map.entry("ULAŞIM", "Bir yerden başka yere gitme işi."),
            Map.entry("ULU", "Yüce veya büyük sayılan."),
            Map.entry("UĞUR", "İyi şans getirdiğine inanılan durum."),
            Map.entry("YAPRAK", "Bitkinin genellikle yeşil ve yassı bölümü."),
            Map.entry("YARASA", "Gece uçan, kanatlı memeli."),
            Map.entry("YÖN", "Bir yere göre gidilen taraf."),
            Map.entry("ZAM", "Bir fiyatın veya ücretin artırılması."),
            Map.entry("ÇIĞLIK", "Korku veya acıyla çıkarılan yüksek ses."),
            Map.entry("ŞİRKET", "Ticari faaliyet için kurulan ortaklık."));

    private BattleClues() { }

    static String forWord(LevelPayload level, LevelPayload.Word word) {
        String answer = word.cells().stream().map(level.solution()::get)
                .collect(java.util.stream.Collectors.joining());
        String clue = CLUES.get(answer);
        if (clue == null) throw new IllegalStateException("Battle kelimesine ipucu eksik: " + answer);
        return clue;
    }
}
