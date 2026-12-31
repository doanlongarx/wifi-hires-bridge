# Wi-Fi Hi-Res Bridge

Ứng dụng Android đa thiết bị (`Android 8.0–15`, `arm64-v8a` + `armeabi-v7a`, hỗ trợ đầy đủ **Cảm ứng & D-Pad Android TV / Mi Box**) giúp truyền trực tiếp âm thanh chất lượng cao qua Wi-Fi tới USB DAC ngoài với **3 chế độ đồng bộ 2 chiều**:

- **Movie (`20ms` · `AP2_UDP_FEC`)**: Ưu tiên đồng bộ hình tiếng siêu thấp (`PCM 16-bit / 48 kHz`, XOR-FEC 4+1 + NACK, USB URB ring `16 ms`).
- **Music Video (`48ms` · mặc định)**: Đồng bộ hình tiếng cân bằng, mượt mà (`PCM 16-bit / 48 kHz`, USB URB ring `16 ms`).
- **Audiophile Master (`180ms` · `TCP_BITEXACT`)**: Chất lượng tối đa (`Float32 24-bit+ / 48 kHz`, `~3.1 Mbps`, đệm dày chống jitter Wi-Fi, USB URB ring `64 ms`, `0 ASRC`).

## Tính năng nổi bật
- Truyền toàn hệ thống (MediaProjection / `r_submix` priv-app) & phát file trực tiếp **Bit-Perfect** 5 cấp độ: `SD/LQ`, `HQ`, `LOSSLESS`, `HI-RES`, `MASTER/DSD` (DoP hoặc FIR PCM).
- Xuất trực tiếp USB DAC (`UAC1`/`UAC2` Native C++ + fallback `ALSA Root` / `AudioTrack`), tự nhả USB khi rảnh để các app khác trên TV Box/điện thoại xuất âm thanh USB bình thường.
- Đồng bộ 2 chiều chế độ truyền & thanh âm lượng giữa Máy phát ↔ Máy nhận DAC (cả trong app lẫn Notification).
- **Tự động kiểm tra & cập nhật trong ứng dụng** trực tiếp từ [GitHub Releases](https://github.com/doanlongarx/wifi-hires-bridge/releases/latest) kèm thông báo banner nổi bật và notification khi có bản mới.

## Build & Phát hành
```powershell
$env:JAVA_HOME = "D:\DevTools\jdk-21"
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon

# Phát hành bản mới tự động lên GitHub Releases:
powershell -ExecutionPolicy Bypass -File .\scripts\publish-github-release.ps1 -Bump patch -Notes "Mô tả thay đổi"
```
