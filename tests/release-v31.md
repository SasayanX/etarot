# 2.5.3（versionCode 31）の確認手順

## Androidのビルドと署名

Google Playの[自動保護の要件](https://support.google.com/googleplay/android-developer/answer/10183279?hl=ja)に合わせ、ビルド31で最小SDKを23から24へ引き上げた。

1. 既存のCapacitorプロジェクトで、`android/variables.gradle` のSDK設定と `android/app/build.gradle` のバージョンを確認する。Git管理の対象はGradle設定と購入処理のソース・テストで、Androidプロジェクト一式は含まれない。
2. 署名時はローカルの `android/keystore.properties` に `storeFile`（`android/app` からの相対パス）、`storePassword`、`keyAlias`、`keyPassword` を各行に `キー=値` 形式で設定する。このファイルと鍵、AABはGitに追加しない。デバッグ用の単体テストには署名設定は不要。
3. `android` で `.\gradlew.bat :app:bundleRelease` を実行する。`bundletool` で提出用AABを検証し、マニフェストの `versionName=2.5.3`、`versionCode=31`、`minSdkVersion=24`、`targetSdkVersion=36` を確認する。`jarsigner` で署名を検証し、`keytool` で前回と同じ署名証明書が使われていることを確認する。

## Androidの広告削除

対象は `com.ryuka.kanau_kiryu` の買い切り商品 `remove_ads`。購入承認はAndroid側で行う。Webの更新だけでは反映されない。

1. `android` で `.\gradlew.bat :app:testDebugUnitTest` を実行する。購入判定、重複通知、再試行のテストはGoogle Playに接続しない。
2. Playの内部テストで、ライセンステスターのテスト用支払い方法を使う。通常の支払い方法が表示された場合は決済せずに中止する。
3. 画面での広告非表示と、Google Play側の購入承認を別々に確認する。承認成功時はLogcatに「広告削除の購入承認完了」が出る。購入トークンをログに残さない。

| 操作 | 確認すること |
| --- | --- |
| 支払いをキャンセル、または保留 | 広告削除の権利を付与しない。承認も送らない |
| 支払い完了 | バナーと購入ボタンが消える。同じ購入を重複承認しない |
| アプリを閉じている間に保留が完了 | 再開時に照会して広告を消し、未承認なら承認する |
| 承認時の通信失敗 | 一時的な失敗なら2、4、8秒後に再照会する。再開時にも未処理分を確認する |
| 購入済みの同一アカウントで別のテスト端末から起動 | 再購入を求めずに復元し、承認済みの購入は再送しない |

旧版で既に返金された注文をこの更新で再課金することはできない。テスト方法は[Google Play Billingのテスト手順](https://developer.android.com/google/play/billing/test?hl=ja)を参照。

## Web版

`npm run build:netlify` で静的出力を作り、拡張子なしのパスを解決できる環境で確認する。Android版は `https://etarot.netlify.app/` を読み込む。

- 「今日の運勢」から「新しい占いを始める」を選び、恋愛運に切り替える。見出しが「恋愛運」、カードが過去・現在・未来の3枚に変わり、URLに前回の `type` と `intent` が残らない。
- 「送る/待つを占う」から今日の運勢へ切り替える。前回の説明が消え、結果には「占い結果」と表示される。ForLoveの案内は今日の運勢でのみ表示する。
- 新規利用時は初回の占い後にホームへ戻る。ボーナスを閉じても受取日は記録されず、再訪して受け取れる。連打しても10TPだけ加算され、同日は再表示されない。
- 効果音は内蔵音が標準。MP3を使う場合のみ、6ファイルを `public/sounds` に置いて `NEXT_PUBLIC_USE_SOUND_FILES=true` でビルドする。

## 公開後の計測

GA4は初期状態で無効。`NEXT_PUBLIC_GA_MEASUREMENT_ID` に対象アプリ用の測定IDを設定して再ビルドすると、設定画面に同意スイッチが出る。オンにする前とオフにした後はイベントが送信されないことを確認する。テスト用の測定IDを本番設定に残さない。

| 確かめたいこと | 比較する値 |
| --- | --- |
| ストアでの反応 | Play Consoleで掲載情報の訪問者数と獲得数を、変更前後の同じ曜日・同じ流入元で比較 |
| 占いが完了したか | 同意者の `fortune_start` と `fortune_complete` の件数を `reading_type` 別に比較 |
| ForLoveの案内が使われたか | `forlove_link_view` と `forlove_link_click` の回数を比較。クリックは `destination` 別に分ける |
| 移動先に到達したか | 移動先で `utm_source=e-tarot`、`utm_campaign=lydia_pilot` を確認する。メンバー紹介は `utm_content=members`、ゲームは `card_memory` |

案内の表示はリンクが画面に入った時に結果ごとに1回計測する。同じ人の複数回のクリックを含むため、回数と人数を分けて扱う。移動先への到達や購入は、リンクのクリックだけでは判断しない。
