# quarkusdroneshop-web

Quarkus ベースの Web フロントエンドサービス。注文受付 REST API と、注文ステータスをリアルタイムに通知する Server-Sent Events (SSE) ダッシュボードを提供します。

- **バージョン**: 5.2.0
- **Quarkus**: 4.0.1

## アーキテクチャ

```
ブラウザ
  │  POST /order または Web UI
  ▼
quarkusdroneshop-web ──▶ orders-in ──▶ quarkusdroneshop-counter
                     ◀── web-updates
                     ◀── loyalty-updates
                     ◀── rewards (shop-bsite.rewards in prod)
                     ◀── customer-360 (shop-bsite.dataproduct-customer-360 in prod)
                     ──▶ /dashboard/stream (SSE) ──▶ ブラウザ
```

## エンドポイント

| パス | 説明 |
|---|---|
| `POST /order` | 注文受付 REST API |
| `GET /dashboard/stream` | SSE ストリーム (注文ステータス更新) |
| `GET /` | Web UI (注文フォーム + ダッシュボード) |
| `GET /configure` | オプション部品の見積り画面 (有効にしたとき) |

## Kafka トピック

| チャネル | dev トピック | prod トピック | 方向 |
|---|---|---|---|
| orders-up (送信) | `orders-in` | `orders-in` | 送信 |
| web-updates | `web-updates` | `web-updates` | 受信 |
| loyalty-updates | `loyalty-updates` | `loyalty-updates` | 受信 |
| rewards / rewards-ledger | `rewards` | `shop-bsite.rewards` | 受信 |
| customer-360 / customer-360-history | `dataproduct-customer-360` | `shop-bsite.dataproduct-customer-360` | 受信 |

## ローカル開発

```shell
git clone https://github.com/quarkusdroneshop/quarkusdroneshop-support.git
cd quarkusdroneshop-support
docker compose up
```

```shell
export KAFKA_BOOTSTRAP_SERVERS=localhost:9092 \
  STREAM_URL=http://localhost:8080/dashboard/stream \
  CORS_ORIGINS=http://localhost:8080 \
  STORE_ID=ATLANTA

./mvnw clean compile quarkus:dev
```

デバッガーポートを変更する場合:

```shell
./mvnw clean compile quarkus:dev -Ddebug=5006
```

## 環境変数

| 変数名 | 説明 |
|---|---|
| `KAFKA_BOOTSTRAP_URLS` | Kafka ブローカー URL |
| `STREAM_URL` | SSE エンドポイント URL (`/dashboard/stream`) |
| `CORS_ORIGINS` | CORS 許可オリジン |
| `STORE_ID` | 店舗識別子 (例: `ATLANTA`) |
| `DRONESHOP_CONFIGURATOR_ENABLED` | 見積り画面の有効化 (既定 `false`) |
| `APICURIO_REGISTRY_URL` | 見積り画面が読むトピックのスキーマの取得先 |

## pgAdmin (開発環境)

docker-compose で pgAdmin4 が起動します:
- URL: `http://localhost:5050`
- ログイン: `quarkus.shop@redhat.com` / `redhat-20`
- DB接続: Host=`crunchy`, Port=`5432`, DB=`postgres`, User=`postgres`, PW=`redhat-20`

## オプション部品の見積り画面 (`/configure`)

`DRONESHOP_CONFIGURATOR_ENABLED=true` で有効になります (既定は無効)。「機材 → カラー → オプション → 見積りと注文」の順に選ぶと、完成イメージ、費用、通常と特急の納期の目安を表示して注文できます。

- 部品カタログ (`dataproduct-parts-catalog`) と納期見込み (`dataproduct-delivery-estimate`) は、production-control が公開します。`APICURIO_REGISTRY_URL` が必要です。
- 製品に付けられない部品は、理由を表示して選べなくします。注文の受け付けでも同じ検査をします。
- 数量は3までです。注文は `orders-in` に送り、明細に `partIds` と `extraSeconds`、注文に `deliveryOption` と `catalogVersion` を付けます。
- 機体の絵は `META-INF/resources/images/base`、部品の絵は `images/part` です。
- 部品と機材の在庫数 (`dataproduct-parts-stock`、`dataproduct-component-stock-quantity`) を表示します。在庫切れでも注文でき、納期の目安に補充の時間を足します (`droneshop.configurator.machine-restock-seconds`、既定 180)。
- API: `GET /configure/catalog`、`POST /configure/quote`、`POST /configure/order`

## パッケージング

```shell
# ネイティブビルド
./mvnw clean package -Pnative -Dquarkus.native.container-build=true
docker build -f src/main/docker/Dockerfile.native -t <REGISTRY>/quarkusdroneshop-web .

# 実行
docker run -i --network="host" \
  -e KAFKA_BOOTSTRAP_URLS=localhost:9092 \
  -e STREAM_URL=http://localhost:8080/dashboard/stream \
  -e CORS_ORIGINS=http://localhost:8080 \
  <REGISTRY>/quarkusdroneshop-web:latest
```

## 参考

- [Quarkus](https://quarkus.io/)
- [quarkusdroneshop.github.io](https://quarkusdroneshop.github.io)
