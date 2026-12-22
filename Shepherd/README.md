# Anjing Gembala (Fabric, Java 26.4.1)

Belum pernah di-compile maupun diuji di game.

## Build
- Lokal: pasang JDK 25, jalankan `./gradlew build` (Windows: `gradlew.bat build`). Hasil: `build/libs/anjing-gembala-1.0.0.jar`.
- Tanpa JDK: upload isi folder ini (termasuk `.github`) ke repo GitHub, buka tab Actions, unduh artifact.

## Pasang
Fabric Loader 0.20.1 + Fabric API 0.170.0+26.4.1, taruh jar (bukan yang `-sources`) di folder `mods`.

## Main (pegang stick)
| Aksi | Hasil |
|---|---|
| Klik anjing jinak milikmu | Gabung kelompok, lalu ganti mode: Istirahat / Giring / Jaga |
| Shift + klik anjing | Kelompok A -> B -> lepas |
| Klik domba | Masuk / keluar kelompok terpilih |
| Shift + klik domba | Semua domba dalam 12 blok |
| Klik blok | Pasang kandang |
| Shift + klik blok | Pasang titik jaga |

Saat mode Jaga dan hari gelap, domba digiring pulang ke kandang.
