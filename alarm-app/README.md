# Alarm Keras (Android)

Aplikasi alarm Android yang **otomatis menaikkan volume** saat alarm berbunyi, lalu mengembalikannya seperti semula setelah alarm dimatikan.

## Fitur

- **Override volume otomatis**: saat alarm berbunyi, volume alarm disimpan lalu dinaikkan ke target (10–100 %, default 100 %).
- **Kunci volume**: kalau ada yang menekan tombol volume turun, volume langsung dinaikkan lagi (dicek tiap 300 ms). Tombol volume juga diabaikan di layar alarm.
- **Tembus mode Jangan Ganggu total (DND)**: kalau izin DND diberikan dan mode saat ini *senyap total*, DND dimatikan sementara selama alarm berbunyi, lalu dikembalikan (hanya jika mode tidak diubah pengguna selama itu). Mode lain (prioritas / hanya alarm) sudah mengizinkan alarm.
- **Tetap bunyi di mode senyap/getar**: suara diputar di stream *alarm* (`USAGE_ALARM`), bukan stream dering.
- **Volume dikembalikan** setelah alarm dimatikan, ditunda, berhenti sendiri setelah 10 menit, atau kalau service dimatikan sistem. Volume & mode DND asli disimpan permanen, jadi kalau aplikasi crash saat alarm berbunyi, sisa pengaturan dipulihkan saat aplikasi dibuka lagi atau HP restart.
- **Suara cadangan**: mencoba nada alarm, lalu nada dering, lalu nada notifikasi; kalau semuanya gagal, memutar bunyi bip berulang lewat stream alarm.
- Layar alarm penuh di atas lockscreen, tombol Matikan / Tunda (lama tunda dari pengaturan), getar, alarm harian, dan alarm dipasang ulang setelah HP restart, update aplikasi, serta perubahan jam atau zona waktu. Kalau izin "Alarm & pengingat" dicabut, muncul notifikasi peringatan. Di Android 14+ aplikasi juga meminta izin notifikasi layar penuh.

## Cara build

Butuh Android Studio (Ladybug atau lebih baru) atau JDK 17 + Android SDK 35.

```bash
cd alarm-app
./gradlew assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Atau buka folder `alarm-app` di Android Studio lalu tekan Run.

## Setelah dipasang

1. Izinkan **notifikasi** saat diminta (agar layar alarm bisa muncul).
2. Tekan **"Beri izin akses Jangan Ganggu"** lalu aktifkan untuk *Alarm Keras* (opsional, untuk menembus DND).
3. Di Android 12/12L, izinkan **"Alarm & pengingat"** kalau diminta.
4. Tekan **"Tes alarm sekarang"** untuk mencoba.

## Struktur kode

| File | Isi |
|---|---|
| `AlarmService.kt` | Inti aplikasi: simpan volume, paksa volume naik, kunci volume, putar suara, kembalikan volume |
| `AlarmScheduler.kt` | Menjadwalkan alarm dengan `AlarmManager.setAlarmClock` (tepat waktu, jalan saat Doze) |
| `Receivers.kt` | `AlarmReceiver` (alarm berbunyi, jadwalkan besok) dan `BootReceiver` (pasang ulang setelah restart, update, ganti jam / zona waktu) |
| `VolumeRestorer.kt` | Memulihkan volume / DND yang tersisa setelah crash |
| `MainActivity.kt` | Layar pengaturan: jam, volume target, kunci volume, DND, getar |
| `AlarmRingActivity.kt` | Layar penuh saat alarm berbunyi |
| `AlarmPrefs.kt` | Menyimpan pengaturan |

## Batasan

- **Hanya Android.** iOS tidak mengizinkan aplikasi mengubah volume sistem.
- Beberapa merek HP (Xiaomi, Oppo, Vivo, dll.) punya penghemat baterai agresif. Matikan optimasi baterai untuk aplikasi ini agar alarm tidak terlewat.
