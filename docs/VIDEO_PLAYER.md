# Native video player: Phase 1

Alur: `assets/detector.js` melapor lewat `NativeVideoBridge` > validasi `isPlayable` > `PlayerActivity` > posisi dikirim balik ke halaman.

Keputusan: `WebMessageListener` dipakai, bukan `@JavascriptInterface` (bisa membalas ke frame pengirim). Video di iframe diambil karena skrip berjalan di dalam frame itu.

## Uji manual
- MP4 langsung di halaman: tekan play, player app terbuka; tutup, video web lanjut di posisi sama.
- HLS, blob/MSE, DRM, YouTube: tetap di player situs, tanpa pesan error.
- Toggle "Gunakan native player" OFF: tetap di player situs.
- URL rusak: kembali ke halaman.
- Rotate, PiP, kecepatan, resume.
