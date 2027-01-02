# AdBlock: Fase 0 (rencana)

## Kondisi sekarang
Daftar domain kecil di `UrlInput.kt`, dicek dalam `shouldInterceptRequest`.

## Arsitektur (`adblock/`)
- `Rule` + `Parser`: ABP, hosts, subset AdGuard/uBlock, cosmetic.
- `Engine`: indeks token, trie domain, cache LRU; `matchNetwork`, `matchCosmetic`, `addException`, `isSiteAllowed`.
- `FilterStore`: daftar, versi, tanggal, status; unduh di background, pakai salinan terakhir jika gagal.
- `Interceptor`: mode 204 / badan kosong; media (.m3u8 .mpd .mp4 .ts .key, Range) selalu diizinkan.
- `Log` dan allowlist: lokal saja.
- UI: AdBlock Center.

## Todo per fase
1. Engine + 20 unit test.
2. Filter manager (unduh, impor URL, editor aturan, auto-update).
3. Integrasi WebView, kontrol per situs, popup/redirect.
4. Third-party blocking, log, allow satu ketuk.
5. Element picker + rule tester.
6. AdBlock Center.
7. Tes performa (10.000+ aturan) + dokumentasi.

## Batasan WebView
- Tipe resource tidak diberikan; ditebak dari header Accept dan ekstensi.
- WebSocket tidak bisa diintersep.
- Request Service Worker perlu `ServiceWorkerController` terpisah.
- Filter list diunduh saat runtime, tidak dibundel (lisensi).
