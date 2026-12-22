# OpenBoard (HeliBoard Fork) - Yeni 3 Ozellik Plani

## 1. Komut Kelimesi Motoru (Kelime Yaz -> Komut Kelimesi)
- Amac: Kullanicinin girdigi kisa komut kelimelerini (orn. tarih, saat, adres, mail veya ozel tetikleyiciler) bosluk/noktalama/tetikleyici sonrasi genisletilmis metne veya aksiyona cevirmek.
- Fayda: Sik kullanilan ifadeleri tek komutla hizli yazdirir; yanlis tetiklemede tek dokunusla geri alma (Undo) sunar.
- Zorluk: Kolay-Orta (InputConnection ile son kelimeyi okuyup degistirme, Undo durumu ve cakisma onleme).

## 2. Yazarken Anlik Ceviri Entegrasyonu
- Amac: Arac cubugundaki Ceviri cipi veya satir ici komut kelimeleriyle (orn. /en, /tr, /de veya cevir:en) secili ya da son yazilan metni hedef dile cevirmek.
- Fayda: Uygulama degistirmeden anlik ceviriyi metin icinde tamamlar; mevcut AiConfigAgent veya cevirici ucu ile entegre calisir.
- Zorluk: Orta (Asenkron istekte yazmayi kilitlememe, hata/zaman asiminda orijinal metni koruma, hassas alan korumasi ve onbellek).

## 3. Coklu Kelime Tahmini (Next-Word / Phrase Prediction)
- Amac: Tek kelime yerine baglama gore sonraki kelimeyi veya 2-3 kelimelik yaygin kaliplari oneri cubugunda sunmak.
- Fayda: Sik kullanilan ifade kaliplarinda dokunus sayisini azaltir ve ozellikle tek elle yazimda hiz kazandirir.
- Zorluk: Zor (Dusuk gecikmeli yerel n-gram/oncelik tablosu, Turkce ek/baglam uyumsuzlugu filtresi ve debug/release performans korumasi).

## Uygulanabilir Gorev Sirasi
1. Komut Kelimesi Ayristirici ve Genisletici: Son token'i okuyup eslesen komut kelimesini hedef metne ceviren ve Undo sunan modulu ekle.
2. Anlik Ceviri Akisi: Ceviri cipi ve satir ici dil komutlariyla metni ceviren, hata durumunda metni koruyan yapıyı kur.
3. Ceviri Onbellek ve Guvenlik: Yerel cevirici onbellegi, son hedef dil hafizasi ve sifre/hassas alan engeli ekle.
4. Coklu Kelime Tahmini Cekirdegi: 2-3 kelimelik kalip onerileri ureten, oneri cubugunda gosteren ve gecikmeyi sinirlayan tahmin katmanini gelistir.
