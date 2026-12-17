---
name: android-emulator
description: Use to launch the app on an emulator, reproduce a crash, read logcat, or check widgets on a real home screen before giving an APK to the owner.
---

# Android emulator (owner's PC)

Android 16, x86_64, in `D:\VM\ANDROID VM\weather-vn-emulator` (SDK in `sdk`, phone `s26` in `avd`). Keep emulator files there, not in temp or in this repository. The owner's phone is a Galaxy S26 FE; the emulator has the stock launcher, not One UI.

```powershell
$e='D:\VM\ANDROID VM\weather-vn-emulator'; $adb="$e\sdk\platform-tools\adb.exe"
$env:ANDROID_SDK_ROOT="$e\sdk"; $env:ANDROID_AVD_HOME="$e\avd"
# Run in the background, about 1 minute to boot. Remove -no-window to see it
& "$e\sdk\emulator\emulator.exe" -avd s26 -no-window -no-audio -no-snapshot -gpu swiftshader_indirect

$p='io.github.wikiepeidia.vnweather.debug'
& $adb -e install -r app\build\outputs\apk\basic\debug\app-basic-x86_64-debug.apk
& $adb -e shell am start -W -n "$p/org.breezyweather.ui.main.MainActivity"
& $adb -e logcat -d -b crash          # must be empty
& $adb -e emu geo fix 106.7009 10.7769 # Saigon, longitude first; grant the location permissions with pm grant
& "$e\ui.ps1" 'tap 216 400','wait 2','shot s' # 432x936 coordinates, saves s.png next to the script
& $adb -e shell cmd uimode night yes   # dark mode
& $adb -e emu kill                     # when done
```

Add a widget: open the app drawer, hold the app icon, tap Widgets, tap the widget, tap Add. Give the owner the `arm64-v8a` APK.
