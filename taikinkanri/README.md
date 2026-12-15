# WEB勤怠管理システム

要求定義書・基本設計書 v2.3・詳細設計書 v2.3・API仕様書（OpenAPI）v2.3 に基づいて実装した勤怠管理の Web アプリケーションです。

- 一般ユーザー: ログイン、出勤・退勤・休憩の打刻、勤務地の登録、出退勤記録表と月間合計、連絡先の変更、部署内の当日の状況
- 管理者: 社員全員の勤怠一覧（部署・名前行で絞り込み、1ページ50名、60秒ごとに自動更新）、社員ごとの詳細と月間集計、勤怠の修正（変更ログ付き）、ユーザーの登録・編集・削除・パスワードの設定
- 退勤アラート: 22:00 を過ぎても退勤がない勤務に、打刻画面の警告と音声（alarm.wav）で知らせる。確認するまで鳴り、確認後も未退勤なら30分ごとに再通知

## 構成

| 区分 | 内容 |
|---|---|
| 言語・フレームワーク | Java 25 / Spring Boot 4.1.2（Spring MVC・Thymeleaf・Spring Security・Spring Data JPA・Flyway） |
| DB | PostgreSQL 17（18 でも動作確認済み） |
| ビルド | Maven（`mvnw` 付き。Maven のインストールは不要） |
| 認証 | セッション（JSESSIONID）。フォームログイン、CSRF、5回失敗で15分ロック |
| 画面 | サーバー側で生成（Thymeleaf）。打刻・通知・勤怠の修正だけ JSON（AJAX） |

```
src/main/java/com/example/attendance
├── config       … SecurityConfig, DataInitializer（部署10件・初期管理者）, DemoDataLoader, SchedulingConfig, AppProperties
├── controller   … 画面とAPI（Login / Attendance / AttendanceApi / Profile / AdminAttendance / AdminUser / Error）
├── service      … AttendanceService, AttendanceQueryService, AttendanceAdminService, WorkingTimeCalculator,
│                  AlertService, UserService, LoginAttemptService, UserInputValidator
├── scheduler    … AlertScheduler（5分ごと）
├── security     … CustomUserDetailsService, LoginFailureHandler, SessionExpiryService ほか
├── repository / entity / dto / util / exception / tools
src/main/resources
├── db/migration/V1__create_tables.sql   … テーブル定義（詳細設計 3.）
├── templates/                           … 画面（SCR-001〜SCR-014）
└── static/（css・js・audio/alarm.wav）
```

## 開発環境での起動（Windows）

前提: JDK 25（`java -version` で確認）と PostgreSQL のプログラム（`C:\Program Files\PostgreSQL\<版>\bin`）。

```powershell
# 1. 開発用の DB を起動（初回は作成）。既存の PostgreSQL サービスとは別に、ポート 5433 で起動する
powershell -ExecutionPolicy Bypass -File scripts\dev-db.ps1 start

# 2. 環境変数のファイルを作り、初期管理者のパスワードなどを書き換える
copy .env.example .env

# 3. アプリを起動（-Demo を付けると各部署50名のデモ用データと過去30日分の勤怠を作成）
powershell -ExecutionPolicy Bypass -File scripts\run-dev.ps1 -Demo
```

ブラウザで http://localhost:8080 を開き、`.env` の `ADMIN_USERNAME`・`ADMIN_PASSWORD` でログインします。
デモ用の利用者のパスワードは起動したフォルダーの `demo-users.csv` に出力されます（Git には入れない）。
DB を止めるときは `scripts\dev-db.ps1 stop`、作り直すときは `scripts\dev-db.ps1 reset`。

既にある PostgreSQL を使う場合は、DB とユーザーを作り、`.env` の `DB_URL`・`DB_USERNAME`・`DB_PASSWORD` を合わせてください。

```sql
CREATE ROLE attendance LOGIN PASSWORD '（パスワード）';
CREATE DATABASE attendance OWNER attendance ENCODING 'UTF8' TEMPLATE template0;
```

### 環境変数

| 名前 | 内容 | 既定値 |
|---|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | DB の接続先 | `jdbc:postgresql://localhost:5432/attendance` / `attendance` / 空 |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | 初期管理者（有効な管理者が0名のときだけ作成。基本設計 10.4） | なし |
| `ADMIN_CONTACT_EMAIL` / `ADMIN_CONTACT_PHONE` / `ADMIN_DEPARTMENT` | 初期管理者の連絡先・部署（任意） | 部署は情報システム部 |
| `PORT` | 開発時のポート | 8080 |
| `TLS_CERT_FILE` / `TLS_KEY_FILE` | 本番（prod）の証明書・秘密鍵（PEM） | `/etc/attendance/tls/cert.pem` / `key.pem` |

### プロファイル

| プロファイル | 内容 |
|---|---|
| （なし） | 開発用。HTTP 8080、Cookie の Secure なし |
| `prod` | 本番（VM）。HTTPS 8443 のみ、Cookie に Secure、ログは `/var/log/attendance/app.log`（日次・30日） |
| `demo` | デモ・負荷試験用の仮データ（各部署50名、計500名）。一般ユーザーがいれば何もしない |

業務設定（`application.yml` の `attendance.*`）: 退勤アラートの時刻 `alert-time: "22:00"`、再通知の間隔 `alert-interval-minutes: 30`、定期処理の間隔 `alert-check-interval-ms: 300000` など。

## テスト

```powershell
.\mvnw.cmd test
```

組み込みの PostgreSQL 17 を自動で起動して実行します（Docker や DB の準備は不要。初回だけ PostgreSQL のバイナリを Maven Central から取得）。
87件のテストで、詳細設計 11. のテストケースを次のように確認しています。

| テストクラス | 主な対象 |
|---|---|
| `WorkingTimeCalculatorTest` | T-16〜T-18（分未満の切り捨て）、未退勤・夜勤 |
| `AttendanceServiceTest` | T-06〜T-15、T-19、T-20、状態の遷移、夜勤 |
| `AlertServiceTest` | T-21〜T-26（22:00 の前後、冪等性、前日の未退勤、確認と再通知） |
| `UserServiceTest` | T-01、T-27〜T-31、T-46、T-52〜T-54、版の不一致、部署の人数上限 |
| `AttendanceAdminServiceTest` | T-33〜T-35、休憩の重複、翌日12:00、変更ログ |
| `AttendanceQueryServiceTest` | T-36、T-37、T-55、名前行 |
| `DataInitializerTest` | T-48、T-49 |
| `WebIntegrationTest` | T-02〜T-05、T-32、T-38〜T-44、T-47、T-51、T-58、T-60、T-61、ログイン後に元の画面へ戻る（L-07）、全画面の表示、API の応答形式、セキュリティヘッダー |
| `PasswordHashToolTest` | 緊急復旧用のハッシュ作成（基本設計 10.7） |

ブラウザで確認する項目（I-01〜I-08、T-56、T-57、負荷試験 I-07、HTTPS の T-50）は手動で実施してください。

## 画面と URL

| 画面 | URL | 権限 |
|---|---|---|
| SCR-001・002 ログイン（エラーは窓で表示） | `GET /login`（認証は `POST /login`） | 公開 |
| SCR-003 パスワード忘れ（案内） | `GET /password-reset` | 公開 |
| SCR-004 打刻（一般）／SCR-008 打刻（管理者） | `GET /attendance`（`/home` から権限に応じて表示） | ログイン |
| SCR-005 出退勤記録表 | `GET /attendance/records?month=YYYY-MM` | 本人 |
| SCR-006 個人情報変更 | `GET/POST /profile` | 本人 |
| SCR-007 部署内勤怠状況一覧 | `GET /department/attendance?date=YYYY-MM-DD` | 同一部署 |
| SCR-009 社員全員勤怠管理表 | `GET /admin/attendance?date&departmentId&initial&page` | 管理者 |
| SCR-010 社員ごとの詳細 ＋ SCR-013 勤怠編集 | `GET /admin/users/{id}/attendance?month=`、`PUT /api/admin/attendances/{id}` | 管理者 |
| SCR-011 新規ユーザー登録 | `GET /admin/users/new`、`POST /admin/users` | 管理者 |
| SCR-012 ユーザー情報編集 | `GET /admin/users/{id}/edit`、`POST /admin/users/{id}`、`POST /admin/users/{id}/password` | 管理者 |
| ユーザー削除（SA-09） | `POST /admin/users/{id}/delete` | 管理者 |
| 打刻 API（API-06〜12） | `/api/attendance/status`・`clock-in`・`clock-out`・`break-start`・`break-end`・`location`、`/api/alerts/ack` | ログイン |
| SCR-014 エラーページ | 403・404・500 など | 全員 |

## 本番（VM）へのデプロイ

[docs/deploy.md](docs/deploy.md) を参照してください（systemd、mkcert の証明書、ファイアウォール、バックアップ、パスワードの緊急復旧）。

```bash
./mvnw -DskipTests package     # target/attendance.jar
java -jar target/attendance.jar --spring.profiles.active=prod
```

## 設計書との対応・実装時に決めたこと

設計書の間で食い違っていた点や、設計書だけでは決まらなかった点は次のようにしました。チームで方針が違う場合は変更してください。

| 項目 | 実装 | 理由 |
|---|---|---|
| ログイン後の遷移 | 一般・管理者とも `/home` → `/attendance`（一般は SCR-004、管理者は SCR-008） | 詳細設計 F-01 手順6 は「管理者は /admin/attendance」だが、基本設計 4.1（遷移の正）は「管理者は SCR-008」 |
| 個人情報の保存後 | `/attendance/records?saved`（SCR-005 に「保存しました」） | OpenAPI は `/profile?saved` だが、詳細設計 E-04 と基本設計 4.1 は SCR-005 へ戻る |
| 名前行（SA-03） | ユーザー名（英数字）のローマ字の頭文字で五十音の行に分類（例: taro→た、sato→さ、chiaki→た）。英字以外で始まる名前は「全て」だけ | ユーザー名は英数字と ._- のため |
| API-19 の 404 | エラーコード `E-ATT-008`（該当する勤怠が見つかりません）を追加 | 設計書の 404「勤怠なし」にコードがなかった |
| ユーザー名の変更 | 権限変更と同じく、対象ユーザーのセッションを失効 | ログインIDが変わるため |
| 自分のパスワードを設定 | その場でログアウトし、ログイン画面に「新しいパスワードで再度ログインしてください」 | F-08 手順5（自分も再ログイン） |
| ロック | 5回目の失敗で15分ロックし、失敗回数は0に戻す（解除後は再び5回まで） | 解除直後の1回の失敗で再ロックしないため |
| 削除（API-24） | 画面からの送信は一覧に戻ってメッセージを表示。`Accept: application/json` の要求には ErrorResponse（400・404・409） | 画面の操作性と OpenAPI の両立 |
| ログアウト後 | `/login?logout`（「ログアウトしました」） | 操作の結果を表示するため |
| `POST /password-reset` | 受け付けない（405 Method Not Allowed） | GET の案内画面があるため Spring MVC は 404 ではなく 405 を返す（T-47 の期待は「存在しない」） |
| 表示 | 日付に曜日を付ける。翌日の退勤は「翌02:00」。SCR-009 に部署の列を追加 | 一覧で読み取りやすくするため |
| 前日の退勤忘れ | 打刻画面の出勤を「出勤 11月19日（木）08:51」のように日付付き・赤枠で表示 | 前日の勤務が今日の出勤に見えないようにするため |
| 音声通知 | 警告が出ている間は60秒ごとの状態取得のたびに再生し、[確認]で止める（B-04） | 「確認すると止まる。30分後に再び鳴る」（I-04） |
| デモ用データ | 各部署を上限（50名）まで作る（初期管理者の部署は49名）。過去30日の平日の勤怠も作る（`attendance.demo.generate-attendance=false` で無効） | 部署の人数上限を超えないため。デモで一覧・集計を見せるため |

その他、詳細設計の 6.（7ステップのエラー処理）・7.（エラーコード）・8.（S-01〜S-18）・9.（排他制御）・10.（バッチ）を実装しています。
ログには操作ID（API-xx）と利用者IDを全行に出し、パスワード・連絡先の全文・CSRF トークンは出しません。
