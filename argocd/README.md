# 品質ゲートと ArgoCD によるリリース (web)

品質ゲートを通ったイメージだけを、人の承認なしで、リリースします。通らなかったときは、人が判断して、ArgoCD で Sync します。

```
ビルド → web-candidate を起動 → DAST・E2E → レポート (品質ゲート) → argocd-release
                                                                   ├ 合格: Application を更新し、自動で Sync
                                                                   └ 不合格: Application を更新するだけ (OutOfSync)。人が画面から Sync
```

| パス | 内容 |
|---|---|
| `deploy/base/` | 本番扱いの `web` (Deployment・Service・Route)。ArgoCD が管理する |
| `deploy/candidate/` | テスト専用の `web-candidate`。Pipeline が起動し、終わったら消す (ArgoCD の管理外) |
| `argocd/application.yaml` | ArgoCD の Application。自動 Sync は、設定しない |
| `argocd/rbac.yaml` | Pipeline が、Application を更新・Sync できるようにする |

## 仕組み

- Pipeline の `push-oc-apps` は、イメージをビルドして、`web-candidate` を起動します。本番扱いの `web` には、触れません。
- DAST (Wapiti) と E2E は、`web-candidate` に対して、実行します。`web-candidate` は、Pipeline の最後 (`finally`) に、必ず消します。
- `generate-report.py` が、`target/test-report/release-gate.json` に、品質ゲートの結果 (`release_ok`) を出力します。
- Task `argocd-release` (`tekton-pipelines/common-functions`) が、テストしたものと同じイメージの digest を、Application に設定します。
  - `release_ok` が true: そのまま Sync を実行し、Healthy になるまで待ちます。
  - それ以外 (ファイルが無い場合を含む): Sync しません。Application の注釈 `quarkusdroneshop.io/quality-gate: failed` と、レポートの URL を残します。

## 導入 (クラスタごとに 1 回。クラスタを変更する作業)

1. OpenShift GitOps オペレーターを入れる (`openshift-gitops` が作られます)。
2. ArgoCD が `quarkusdroneshop-demo` を管理できるようにする:
   `oc label namespace quarkusdroneshop-demo argocd.argoproj.io/managed-by=openshift-gitops`
3. `oc apply -f argocd/rbac.yaml`
4. `oc apply -f argocd/application.yaml`
5. 共通の Task を更新する: `kustomize build ../tekton-pipelines/common-functions | oc apply -f -`

すでに動いている `web` (`oc new-app` で作ったもの) は、同名のリソースを、ArgoCD が引き継ぎます (`ServerSideApply`)。
最初の Sync で、Deployment のラベルや、環境変数の与え方が、変わります。

## 人が判断して Sync するとき

Application `quarkusdroneshop-web` を、ArgoCD の画面で開き、注釈 `quarkusdroneshop.io/report-url` のレポートを確認してから、Sync します。
