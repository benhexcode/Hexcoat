# Hexchat

Anonim, hesapsız bir sohbet uygulaması: tek bilgi takma addır.

## Ne yapar
- **İlk açılış:** sadece bir takma ad istenir (DataStore'da yerel olarak saklanır).
- **Genel Sohbet:** uygulamayı indiren herkesin görebildiği açık bir yazı kanalı
  (Firestore'da saklanır). Arayüzde de açıkça belirtildiği gibi burası
  **anonim/özel değildir**.
- **Depo (canlı, sunucusuz dosya paylaşımı):** dosyanın kendisi hiçbir sunucuya
  kaydedilmez. "Genel" sekmesi açıkken cihazın otomatik olarak o an sekmeyi
  açık tutan diğer tüm cihazlarla doğrudan (WebRTC) bağlantı kurar; gönderdiğin
  dosya sadece o bağlı cihazlara anında iletilir ve alıcı tarafta cihaza
  kaydedilir. Firestore burada sadece "şu an kim bağlı" bilgisini
  (`public_presence`) ve bağlantıyı kurmak için SDP/ICE verisini (`public_mesh`)
  taşır — dosya adı bile sunucuya yazılmaz. Sekmeyi kapatırsan ya da kimse
  bağlı değilse dosya gönderilemez; sonradan girenler eski dosyaları göremez.
- **Özel sohbet:** bir kullanıcı adına istek gönderilir; karşı taraf **kabul
  etmeden** hiçbir mesaj gitmez. Kabul edildikten sonra iki cihaz WebRTC ile
  doğrudan (uçtan uca) bağlanır; mesaj içerikleri hiçbir sunucuya yazılmaz,
  sadece göndericinin ve alıcının cihazında (yerel SQLite) tutulur.
  Firestore yalnızca "kim kiminle görüşecek" ve bağlantıyı kurmak için gereken
  SDP/ICE verisini taşımak için kullanılır (sinyalleşme).
- **Mesaj silme:** bir mesaja uzun basıp sil dendiğinde, silme isteği karşı
  tarafa veri kanalından iletilir; her iki cihazdan da aynı anda ve kalıcı
  olarak silinir. Mesaj zaten bir sunucuda hiç tutulmadığı için silindiğinde
  hiçbir yerde kopyası kalmaz.
- **Admin paneli yok.** Hiç kimsenin (uygulama sahibi dahil) özel mesajlara
  erişebileceği gizli veya açık bir panel bulunmaz.

## Mimari notu (neden tamamen sunucusuz değil)
Telefonlar genelde operatör/ev ağı NAT'ının arkasındadır ve birbirinin güncel
ağ adresini bilmez, bu yüzden saf "sunucusuz" bir mobil-mobil bağlantı pratikte
mümkün değildir. Bu proje WebRTC kullanır: Firebase yalnızca iki telefonun
"tanışması" (sinyalleşme) için kullanılır; STUN sunucusu (Google'ın ücretsiz
`stun:stun.l.google.com:19302`'si) her iki tarafın herkese açık adresini
bulmasını sağlar. Bağlantı kurulduktan sonra bütün mesaj trafiği doğrudan
cihazdan cihaza gider. Bu, bazı ağlarda (özellikle CGNAT kullanan bazı mobil
operatörlerde) bağlantının kurulamamasına yol açabilir; tam güvenilirlik için
bir TURN sunucusu eklenebilir ama bu proje kapsamında yoktur.

## Kurulum (derlemeden önce)
Bu proje yalnızca Firebase **Firestore** ve **Anonim Authentication**'a
ihtiyaç duyar (Storage kullanılmaz - dosyalar hiç sunucuya gitmez). Ücretsiz
Spark planı yeterlidir, **tek proje** yeterlidir.

1. https://console.firebase.google.com adresinde yeni bir proje aç.
2. Projeye bir Android uygulaması ekle, paket adı olarak `com.Hexcode.hexchat`
   gir.
3. İndirilen `google-services.json` dosyasını bu projenin **`app/`** klasörüne
   koy (bu dosya zip'in içinde yoktur, çünkü projeye özel gizli anahtarlar
   içerir).
4. Firebase konsolunda:
   - **Authentication → Sign-in method → Anonymous**'u aç.
   - **Firestore Database**'i oluştur (test modunda başlayabilirsin, sonra
     aşağıdaki kurallarla değiştir).
5. Firestore → Kurallar sekmesine bu projenin sohbet konuşmasında paylaşılan
   kuralları yapıştır ve Yayınla'ya bas (dört koleksiyon: `public_chat`,
   `public_presence`, `public_mesh`, `chats`).

## Derleme
JDK 17+ ile:
1. Zip'i çıkar, Android Studio'da **File → Open** ile klasörü aç.
2. İlk senkronizasyon internet ister; eksik SDK 36 / Build Tools 36.0.0
   istenirse Studio üzerinden kur.
3. **Build → Build Bundle(s)/APK(s) → Build APK(s)**.
4. Çıktı: `app/build/outputs/apk/debug/app-debug.apk`

## Sınırlamalar
- Konteynerde derleme denenmedi; yalnızca kaynak zip üretildi.
- TURN sunucusu yok: bazı ağlarda (özellikle CGNAT kullanan mobil operatörler)
  özel sohbet bağlantısı veya depo P2P bağlantısı kurulamayabilir.
- Depo canlıdır/sunucusuzdur: dosya göndermek için en az bir kişinin daha
  Genel sekmesini o an açık tutuyor olması gerekir; sekmeyi kapatan/uygulamayı
  kapatan biri için dosya kalıcı olarak kaybolur, sonradan giren biri eski
  dosyaları göremez.
- Varsayımlar: paket adı `com.Hexcode.hexchat` (belirtilmediği için varsayılan
  kurala göre seçildi); kullanıcı adları yalnızca harf/rakam/alt çizgi
  kabul eder (yönlendirme ve Firestore belge kimlikleriyle çakışmaması için).
