# スライドリモコン（slide-remote）

Android スマホを Bluetooth キーボードとして Windows PC につなぎ、PowerPoint を操作するアプリ。PC 側のソフトは不要。

- 端末：Redmi 13 Pro／Android 12 以上（HID 対応かは実機で確認する）
- PowerPoint と、ブラウザの HTML スライドショーの両方で使える
- 次へ＝→、戻る＝←、黒画面＝B、全画面＝F、開始＝F5、終了＝Esc（長押し）、最初へ＝Home、最後へ＝End、BGM（オン/オフ＝M、音量−＝-、音量＋＝=）。音量キーは上＝戻る、下＝次へ
- 画面を離れても10分間は接続を保つ（音量キーでの操作はアプリの画面を出している間だけ）
- 切断中に押したキーは捨てる（再接続時にまとめて進むのを防ぐ）

## ビルド

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

手元でビルドするときは、先に `~/keys/slide-remote-release.keystore` を `app/release.keystore` に写す（コミットしない）。

## スマホに入れる・更新する

[Releases](https://github.com/tapeinooo/slide-remote/releases/latest) の APK をスマホで開いて入れる。次からはアプリの中の「版」→「更新を確認」で更新できる。

## 通信

アプリの更新を GitHub に確かめるときだけインターネットを使う。
