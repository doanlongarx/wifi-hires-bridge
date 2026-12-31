@echo off
chcp 65001 >nul
set APK=%~dp0WiFi-HiRes-Bridge-v1.0.0.apk
if not exist "%APK%" (
    echo Khong tim thay file APK: %APK%
    pause
    exit /b 1
)
echo === Ket noi HTC 5G Hub (192.168.1.165) va OBE X7D Pro (192.168.1.169) ===
adb connect 192.168.1.165:5555
adb connect 192.168.1.169:5555
echo.
echo === Cai dat len HTC 5G Hub ===
adb -s 192.168.1.165:5555 install -r "%APK%"
echo.
echo === Cai dat va cap nhat /system/priv-app len OBE X7D Pro ===
adb -s 192.168.1.169:5555 install -r "%APK%"
adb -s 192.168.1.169:5555 push "%APK%" /sdcard/WifiHiResAudio.apk
adb -s 192.168.1.169:5555 shell "mount -o rw,remount / && cp /sdcard/WifiHiResAudio.apk /system/priv-app/WifiHiResAudio/WifiHiResAudio.apk && chmod 644 /system/priv-app/WifiHiResAudio/WifiHiResAudio.apk && rm -f /sdcard/WifiHiResAudio.apk && sync && mount -o ro,remount /"
echo.
echo Hoan tat! Mo app "Wi-Fi Hi-Res Bridge" tren ca OBE X7D Pro va HTC 5G Hub.
pause
