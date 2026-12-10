# スライドリモコン（slide-remote）

Android スマホを Bluetooth キーボードとして Windows PC につなぎ、PowerPoint を操作するアプリ。PC 側のソフトは不要。

- 端末：Redmi 13 Pro／Android 12 以上（HID 対応かは実機で確認する）
- 次へ＝→、戻る＝←、黒画面＝B。音量キーは上＝戻る、下＝次へ
- アプリの画面を表示している間だけ使える（離れると Android が HID 登録を解除するため）
- 切断中に押したキーは捨てる（再接続時にまとめて進むのを防ぐ）

## ビルド

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

## スマホに入れる

```sh
/opt/homebrew/share/android-commandlinetools/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```
