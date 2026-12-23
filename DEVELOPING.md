# 開発・運用ガイド

## PC用ビルド

Windows x64、Visual Studio 2022 C++ Build Tools、Go 1.24以降を用意します。通常版アドオンのビルドにはゲームファイルは不要です。

```powershell
.\scripts\build-addon.cmd
$env:LIZE_TEST_ADAPTER = (Resolve-Path .\out\adapter-test.exe).Path
Set-Location pc
go test -count=1 -v ./...
go vet ./...
go build -trimpath -o ../out/LizeBridge.exe .
```

ヘッダーはKerosene v0.14.5-alpha、コミット b7c889337af42b31fd467815cd65faa8f42b17cd のものを同梱しています。別のSDKで試すには、レビューしたヘッダーのあるディレクトリを環境変数 `LIZE_SDK` に設定してからビルドします。ABIのメジャー番号、最小マイナーバージョン、テーブルサイズと必要な関数を検査します。APIが変わったら `adapter/addon.cpp` とモックを合わせて変更します。アドオンはモデルの種類を確認し、Keroseneのワーカーに依頼します。ゲーム内の読み込みに失敗した場合、画面に失敗通知を表示します。

### 日本語版LIZE 0.9.1-alpha

Python 3が必要です。該当する手元のソースツリーと空いている出力先を指定します。

```powershell
.\scripts\build-legacy.cmd "D:\Source\LizeMenu-LMB" "D:\Build\Lize-Remote-v1"
```

`src` と `sdk` を新規作業フォルダーにコピーしてから組み込みます。ゲーム終了後に現在の `mods\Kerosene.asi` を退避し、生成された `build\Kerosene.asi` に差し替えてください。既存の画像、言語、車両リスト、設定ファイルはそのまま使います。元に戻すにはゲームを終了し、退避したファイルを戻してください。0.9.1-alphaより新しい版にこのパッチを強制適用しないでください。

## Android

JDK 21、Android SDK 36 / Build Tools 35.0.0 で検証しました。Androidディレクトリで実行します。

```powershell
.\gradlew.bat testDebugUnitTest assembleRelease
```

リリース用出力は未署名です。自分で配布する場合は専用鍵で署名し、アプリID、リポジトリ名と配布先を変更してください。正式版のタグは vX.Y.Z、versionCode は X × 10000 + Y × 100 + Z、ファイル名は LIZE-ModMenu-vX.Y.Z.apk です。既存ユーザーの更新には同じ署名鍵が必要です。秘密鍵、パスワード、個人画像、ペアリング情報をGitに追加しないでください。

## 通信

Bridgeは指定したTailscale IPv4のTCP 18768だけで待ち受けます。起動引数を使う場合は例のアドレスを置き換えます。

```powershell
.\LizeBridge.exe -host 100.100.10.1 -peer 100.100.10.2 -cars "D:\Games\mods\Kerosene\vehicles.txt" -pair
```

- `-pair` はQRを表示します。`-prepare` はネットワークで待ち受けずに初回設定を生成します。`-reset` はBridgeを終了後、通常起動時に付けると古い鍵を失効させます。ホストやスマホのIP変更時にも再登録が必要です。
- QR内のサーバー証明書の指紋をアプリが照合します。接続には対象のスマホIPとBearerトークンの両方が必要です。Androidは鍵をAndroid Keystoreで暗号化して保存します。PCでは鍵とQRをユーザー専用のローカル設定として扱います。同じWindowsユーザーで動くソフトは信頼できることが前提です。
- PC版のデータは `%LOCALAPPDATA%\LIZE\bridge-v1` にあります。複数ゲームを同時に接続する構成は非対応です。QRと identity.json は第三者に渡さないでください。ゲームを閉じてもBridgeはウィンドウを閉じるまで動きます。
- `GET /v1/status` でセッションと利用可能な操作を取得し、`GET /v1/cars` でPC版の車両リストを読みます。`POST /v1/command` は Action, Model, ID, Session のみ受け付けます。現在のセッション、操作名、車両名、重複IDを検証し、1件ずつゲームに渡します。任意のスクリプト実行やファイル参照は提供しません。
- ゲーム側とBridgeは同一ユーザーで動かします。Bridgeのハートビートが無くなるとゲーム側は待機します。リクエストは3.5秒で期限切れとなり、受信済みなら応答します。queued は処理の受付を示します。通信断時に同じ操作を連続送信しないでください。
- 操作を増やす場合は、PCの許可リスト、アダプターの対応操作、アプリのボタン、負例と受付テストのすべてを更新します。互換性のない通信仕様は新しいバージョンパスに分けます。

<a id="firewall"></a>
### Windowsの受信規則

Windowsで接続をブロックされた場合のみ、管理者PowerShellで実行します。PCとスマホのTailscale IP、プログラムの実際のパスを指定してください。適用内容は事前に `-WhatIf` を付けて確認できます。

```powershell
.\Allow-Phone.ps1 -PC 100.100.10.1 -Phone 100.100.10.2 -Program "D:\LIZE\LizeBridge.exe"
```

ほかのネットワークで広く許可する必要はありません。この受信規則を廃止する場合のコマンドは `Remove-NetFirewallRule -Name LizeRemote-Phone-v1` です。
