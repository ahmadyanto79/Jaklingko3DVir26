# JakLingko 3D Life Simulator - Jakarta (Kotlin)

Game simulator supir angkot JakLingko 3D seluruh koridor Jakarta yang ditulis penuh dengan **Kotlin** (Kotlin/JS + Three.js + Web Audio API) dan dibungkus modul **Android Kotlin** agar otomatis bisa menjadi **Website** sekaligus **APK Android** lewat GitHub Actions.

## Fitur Utama
- **Peta & Rute Jakarta**: 8 Halte koridor (Kota Tua, Tanjung Priok, Kemayoran, Cililitan/PGC, Manggarai, Blok M, Sudirman/HI, Tanah Abang), Monas, gedung bertingkat, perumahan warga, dan jalanan aspal bermarka.
- **Antrean Penumpang & Ekonomi**: 5–9 penumpang antre di setiap halte, naik/turun sesuai tujuan, saldo tersimpan otomatis (`localStorage`), plus Garasi kustomisasi (upgrade Mesin, Rem/Ban Basah, AC/Kabin, dan 5 pilihan warna livery).
- **Lampu Lalu Lintas & Trafik AI**: Lampu merah/kuning/hijau aktif dengan denda tilang otomatis jika menerobos, dilengkapi kendaraan AI.
- **Cuaca Dinamis & Siklus Siang–Malam**: Cerah, Mendung, Hujan Ringan, hingga Hujan Deras disertai kilatan petir, kabut, dan lampu malam otomatis.
- **Audio Realistis Prosedural**: Suara mesin angkot mengikuti RPM, klakson dua nada, hujan deras, petir, dan notifikasi tarif.
- **Optimasi Mobile & Auto-Landscape**: Mode grafis `Ringan / Seimbang / HD`, minimap GPS, tombol ergonomis besar, dan **mode HP miring otomatis** (`sensorLandscape` di APK + rotasi otomatis di browser).

## Cara Upload ke GitHub & Build APK Otomatis
1. Ekstrak file `Jaklingko3DVir-Final.zip`.
2. Upload seluruh isi folder (termasuk folder tersembunyi `.github/workflows/`) ke repository GitHub Anda (bisa lewat Termux `git push` atau GitHub Web).
3. Buka tab **Actions** di repository GitHub Anda.
4. Klik workflow **Build JakLingko 3D APK (Kotlin)** dan tunggu proses build selesai (sekitar 3–5 menit).
5. Unduh file APK pada bagian **Artifacts -> Jaklingko3DVir-APK**, ekstrak, lalu install `app-debug.apk` di HP Android Anda.
