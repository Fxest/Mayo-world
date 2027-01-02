# AdBlock

## Arsitektur (`app/src/main/java/world/mayo/browser/adblock/`)
| File | Isi |
|---|---|
| `Rules.kt` | Parser ABP/hosts/subset uBO, pencocokan satu aturan |
| `Engine.kt` | Indeks domain dan token, cache LRU, exception, cosmetic |
| `FilterManager.kt` | Daftar filter: unduh HTTPS, metadata, aturan manual |
| `AdBlocker.kt` | Engine aktif, media protection, allowlist, mode ketat, log |
| `Picker.kt` | CSS sembunyi elemen dan pemilih elemen |
| `Center.kt`, `FilterScreen.kt`, `LogScreen.kt` | UI |

## Menambah aturan
Kelola filter > Aturan manual, satu per baris:
`||ads.com^`, `@@||situs.com^`, `||x.com^$third-party,script`, `contoh.com##.iklan`, `0.0.0.0 tracker.net`.
Daftar lain bisa diimpor lewat URL https.

## Update daftar
Otomatis saat app dibuka (lebih dari sehari, jaringan tak berbayar) atau **Update sekarang**.
Jika gagal, versi terakhir tetap dipakai.

## Laporan performa
Diukur di server (JVM desktop), **bukan di HP**, dengan sumber EasyList, EasyPrivacy, dan AdGuard Base (filter uBlock):

| Ukuran | Hasil |
|---|---|
| Aturan dimuat / dilewati | 282.445 / 6.811 |
| Waktu muat | 2,5 s (di luar main thread) |
| Heap tambahan | 82 MB |
| Cocokkan request tanpa cache | 132 µs |
| Cosmetic per situs | 22 ms, ±523 KB CSS |

Sampel 5 URL iklan diblokir; 7 URL sah (captcha, login, Stripe, CDN) tidak.

## Kriteria penerimaan
| Kriteria | Status |
|---|---|
| On/off global dan per situs | Dibuat, belum diverifikasi di HP |
| Filter bawaan dan kustom: impor, update, hapus | Dibuat (bawaan hanya bisa dimatikan), unduhan belum diverifikasi |
| Iklan jaringan terblokir, `@@` bekerja | Lolos unit test |
| `.m3u8 .mpd .mp4 .ts .key` tidak diblokir | Lolos unit test |
| Popup/redirect tanpa merusak navigasi sah | Belum diverifikasi |
| Cosmetic bekerja dan tersimpan | Belum diverifikasi di HP |
| Log dan rule tester menampilkan alasan | Dibuat, belum diverifikasi di HP |
| Data lokal, tanpa telemetry | Ya |
| Tanpa crash/ANR | Belum diverifikasi |

## Batasan
Tidak ada `$redirect`, `$removeparam`, scriptlet, atau selektor prosedural. Third-party tanpa Public Suffix List.
WebSocket dan Service Worker tidak diintersep. Pemilih elemen tidak menjangkau iframe.
