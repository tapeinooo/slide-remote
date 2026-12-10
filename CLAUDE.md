# スライドリモコン（slide-remote）

Android スマホを Bluetooth キーボード（BluetoothHidDevice）にして Windows PC の PowerPoint を操作するアプリ。PC 側のソフトは不要。

## 共通ルール

このアプリは自分用アプリの共通ルールに従う：
https://github.com/tapeinooo/app-rules/blob/main/RULES.md

作業を始める前に読むこと（読めないときは `add_repo` で `tapeinooo/app-rules` を足すか、
https://raw.githubusercontent.com/tapeinooo/app-rules/main/RULES.md を開く）。
主な点：GitHub Actions でビルド・main への push で自動リリース・版の番号は自動・同じ署名の鍵（Secret に置き、リポジトリに入れない）・アプリの中の更新・
コミットの作者は tapeinooo の noreply・秘密はリポジトリに入れない・利用者への説明は日本語でやさしく。

## このアプリだけの決まり

- 対象の端末は Redmi 13 Pro（Pixel ではない）。PC は Windows、距離は約10m。HID はエミュレーターで確かめられないので実機で確認する。
- PowerPoint と、Chrome/Edge の HTML スライドショーの両方で使う。
- 操作：次へ＝→、戻る＝←、黒画面＝B、全画面＝F（HTMLのみ）、開始＝F5、終了＝Esc（長押しのみ）、最初へ＝Home、最後へ＝End。音量キーは上＝戻る、下＝次へ。
- 連打よけ：0.3秒以内の連続入力を無視（設定で切り替え。初期値オン）。カンペは Home・F5 で最初、End で最後のスライドに合わせる。
- 画面を離れると Android が HID 登録を解除するので、onStart で登録・onStop で解除する。
- 切断中のキーは捨てる（再接続時にまとめて進むのを防ぐ）。切れたら 1・2・4・8・以後10秒の間隔で再接続する。
- 更新の知らせは接続中（発表中）は出さない。
- 手元のビルドは JDK 17（README 参照）。Mac 標準の JDK 27 では通らない。
- 重い作業はサブエージェント（sonnet）に任せ、設計・確認はメインで行う。返事は日本語で短く。
- 切断の知らせ：意図せず切れたら強く3回振動し、「切断 ○回・最後 時刻」を出す。電波の強さの変更・表示は Android の制約で付けない（代わりがこれ）。
- カンペ：選んだ .pptx のノートを端末内に取り出して表示する（送信しない）。PC からの情報は来ないので、送れた →／← の数で位置を追う。クリックで動くアニメーションの数（mainSeq の clickEffect）も数え、非表示スライドは飛ばす。従来の「ボタンだけ」の画面も残す（こちらが初期値）。
- 例外：build.yml はリリースの説明から Co-Authored-By などの行を除く。
