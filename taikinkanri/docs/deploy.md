# 仮想環境（VirtualBox ／ Ubuntu）へのデプロイ手順書

WEB勤怠管理システムを、VirtualBox 上の Ubuntu Server（VM1）で本番として動かすための手順です。
基本設計書 1.（システム構成）・10.（運用）、詳細設計書 8.（S-11 HTTPS）に沿っています。

- 準備は**最初に1回だけ**行います。終わったあとは、VM の電源を入れるだけでアプリが自動で起動します。
- 開発用の `scripts\dev-db.ps1`・`scripts\run-dev.ps1`・`.env` は Windows 専用です。VM では使いません。
- コマンドの `<VMのユーザー>` は Ubuntu のインストール時に作ったユーザー名に置き換えてください。
  VM の IP アドレスは、この手順書では例として **192.168.56.10** を使います。

```
[ホストPC（Windows）]                              [VM1: Ubuntu Server（VirtualBox）]
  ブラウザ ──── https://192.168.56.10:8443 ────▶   attendance.jar（Java 25、systemd で常駐）
  ssh / scp ── 22番 ─────────────────────────▶        └─ PostgreSQL 17 以上（同じ VM）
  mkcert（証明書を発行。ルート認証局の鍵はここだけ）
```

| 章 | 作業する場所 | 内容 |
|---|---|---|
| 1 | ホストPC | VM の作成 |
| 2 | ホストPC・VM | ネットワーク（ホストオンリーアダプター・固定IP）と SSH |
| 3〜5 | VM | Ubuntu の基本設定、Java 25、PostgreSQL |
| 6〜7 | ホストPC | アプリ（jar）のビルド、HTTPS の証明書 |
| 8〜11 | VM | ファイルの配置、設定、ファイアウォール、起動 |
| 12 | ホストPC | 動作確認（I-08・T-50） |
| 13〜 | — | デモデータ、運用、トラブルシューティング |

---

## 1. VM の作成（ホストPC）

| 項目 | 目安 |
|---|---|
| OS | Ubuntu Server 24.04 LTS 以降（64bit） |
| CPU | 2 コア |
| メモリ | 2GB 以上（Java と PostgreSQL が同居するため） |
| ディスク | 20GB 以上 |

Ubuntu のインストール中に **「Install OpenSSH server」にチェック**を入れてください（あとから入れる場合は `sudo apt install -y openssh-server`）。

## 2. ネットワークと SSH

ホストPC のブラウザから VM を開けるように、**NAT（インターネット用）＋ホストオンリーアダプター（ホストPCとの通信用）**の2つにします。

### 2-1. VirtualBox の設定（VM を停止した状態で）

1. VirtualBox マネージャーの「ファイル」→「ツール」→「ネットワークマネージャー」→「ホストオンリーネットワーク」で、ネットワークがなければ「作成」します（既定は `192.168.56.1/24`）。
2. VM の「設定」→「ネットワーク」
   - アダプター1: **NAT**（そのまま）
   - アダプター2: 「ネットワークアダプターを有効化」にチェックし、割り当てを **ホストオンリーアダプター** にします。

### 2-2. VM に固定の IP を付ける（VM）

証明書に IP アドレスを入れるので、IP が変わらないよう固定にします（設計書 12.2 の要確認事項 1）。

```bash
ip -br link                       # 2つ目のアダプターの名前を確認（例: enp0s8）
sudo nano /etc/netplan/60-hostonly.yaml
```

次の内容を書いて保存します（`enp0s8` は上で確認した名前に合わせます）。

```yaml
network:
  version: 2
  ethernets:
    enp0s8:
      dhcp4: false
      addresses: [192.168.56.10/24]
```

```bash
sudo chmod 600 /etc/netplan/60-hostonly.yaml
sudo netplan apply
ip -4 addr show enp0s8            # 192.168.56.10 が付いていれば OK
```

### 2-3. ホストPC から SSH でつなぐ（ホストPC の PowerShell）

```powershell
ssh <VMのユーザー>@192.168.56.10
```

以降の「VM」の作業は、この SSH の画面で行うとコピー＆貼り付けができて楽です。

## 3. Ubuntu の基本設定（VM）

```bash
sudo apt update && sudo apt -y upgrade
sudo timedatectl set-timezone Asia/Tokyo    # 打刻はサーバーの時刻（JST）を使う
timedatectl                                  # 「Time zone: Asia/Tokyo」「System clock synchronized: yes」を確認
```

## 4. Java 25 のインストール（VM）

```bash
apt-cache policy openjdk-25-jre-headless     # 「候補（Candidate）」にバージョンが出れば apt で入る
sudo apt install -y openjdk-25-jre-headless
java -version                                # 「25」と表示されれば OK
```

**「パッケージが見つかりません」となる場合**は、Eclipse Temurin 25 を入れます。

```bash
sudo apt install -y wget apt-transport-https gpg
wget -qO - https://packages.adoptium.net/artifactory/api/gpg/key/public | gpg --dearmor | sudo tee /etc/apt/trusted.gpg.d/adoptium.gpg > /dev/null
echo "deb https://packages.adoptium.net/artifactory/deb $(awk -F= '/^VERSION_CODENAME/{print$2}' /etc/os-release) main" | sudo tee /etc/apt/sources.list.d/adoptium.list
sudo apt update
sudo apt install -y temurin-25-jdk
java -version
```

## 5. PostgreSQL のインストールと DB の作成（VM）

### 5-1. インストール

設計どおり **PostgreSQL 17 以上**を使います（17 と 18 で動作確認済み）。

```bash
apt-cache policy postgresql        # 「候補」の番号（例: 16+257 なら 16）を確認
```

- **17 以上なら**: `sudo apt install -y postgresql`
- **17 より古いなら**: PostgreSQL 公式のリポジトリから 17 を入れます。

```bash
sudo apt install -y postgresql-common
sudo /usr/share/postgresql-common/pgdg/apt.postgresql.org.sh    # 途中で Enter を押す
sudo apt install -y postgresql-17
```

```bash
psql --version                     # 17 以上であることを確認
sudo systemctl status postgresql   # active であることを確認（q で戻る）
```

### 5-2. DB とユーザーの作成

```bash
sudo -u postgres createuser --pwprompt attendance                       # DB のパスワードを2回入力（メモしておく）
sudo -u postgres createdb -O attendance -E UTF8 -T template0 attendance
psql -h localhost -U attendance -d attendance -c "select 1"              # パスワードを入れて「1」が出れば OK
```

> テーブルはアプリの初回起動時に自動で作られます（Flyway）。ここで作る必要はありません。
> パスワードには空白と `# " ' \ $` を使わないでください（設定ファイルで読み違えるため）。

## 6. アプリ（jar）をビルドして VM に送る（ホストPC）

PowerShell で、プロジェクトのフォルダーに移動してからビルドします（テスト 87件も実行されます。1〜2分）。

```powershell
cd "C:\Users\yutot\OneDrive\デスクトップ\システム開発資料\完成系"
.\mvnw.cmd clean package
```

最後に `BUILD SUCCESS` と出たら、jar と設定ファイルの見本を VM の `/tmp` に送ります。

```powershell
scp .\target\attendance.jar .\deploy\attendance.service .\deploy\attendance.env.example .\deploy\attendance-backup.sh <VMのユーザー>@192.168.56.10:/tmp/
```

## 7. HTTPS の証明書を作る（ホストPC、mkcert）

開発用の認証局（mkcert）で、VM 用のサーバー証明書を発行します（基本設計 10.5）。

```powershell
winget install FiloSottile.mkcert     # 入れたあと PowerShell を開き直す
mkcert -install                       # ルート認証局を登録（確認の画面が出たら「はい」）
mkdir C:\Users\yutot\mkcert-attendance
cd C:\Users\yutot\mkcert-attendance   # 秘密鍵を OneDrive やプロジェクトに置かないため、別のフォルダーで作る
mkcert -cert-file cert.pem -key-file key.pem 192.168.56.10 localhost 127.0.0.1
scp .\cert.pem .\key.pem <VMのユーザー>@192.168.56.10:/tmp/
```

- `mkcert -CAROOT` で表示されるフォルダーの **`rootCA-key.pem` は絶対に人に渡さない・VM や Git に置かない**でください。
- 証明書の有効期限（`mkcert` 実行時に表示）を記録し、期限の30日前に作り直します。
- チームの別の PC で警告を出さない方法は、付録を見てください。

## 8. VM にファイルを配置する（VM）

```bash
# Windows で作ったファイルの改行コード（CRLF）を念のため LF にそろえる
sed -i 's/\r$//' /tmp/attendance.service /tmp/attendance.env.example /tmp/attendance-backup.sh

# アプリ専用のユーザー（ログインできないユーザー）
sudo useradd --system --home-dir /opt/attendance --shell /usr/sbin/nologin attendance

# フォルダー
sudo install -d -o attendance -g attendance -m 755 /opt/attendance
sudo install -d -o attendance -g attendance -m 750 /var/log/attendance
sudo install -d -o root -g attendance -m 750 /etc/attendance /etc/attendance/tls
sudo install -d -o postgres -g postgres -m 700 /var/backups/attendance

# ファイル
sudo install -o attendance -g attendance -m 644 /tmp/attendance.jar /opt/attendance/attendance.jar
sudo install -o root -g root -m 755 /tmp/attendance-backup.sh /opt/attendance/attendance-backup.sh
sudo install -o attendance -g attendance -m 600 /tmp/attendance.env.example /etc/attendance/attendance.env
sudo install -o attendance -g attendance -m 600 /tmp/cert.pem /etc/attendance/tls/cert.pem
sudo install -o attendance -g attendance -m 600 /tmp/key.pem /etc/attendance/tls/key.pem
sudo install -o root -g root -m 644 /tmp/attendance.service /etc/systemd/system/attendance.service

# /tmp に残した秘密鍵とパスワード入りの可能性があるファイルを消す
rm -f /tmp/key.pem /tmp/cert.pem /tmp/attendance.env.example
```

## 9. 設定ファイルを書く（VM）

```bash
sudo nano /etc/attendance/attendance.env
```

| 行 | 書く内容 |
|---|---|
| `DB_URL` | そのまま（`jdbc:postgresql://localhost:5432/attendance`） |
| `DB_USERNAME` | そのまま（`attendance`） |
| `DB_PASSWORD` | 5-2 で決めた DB のパスワード |
| `ADMIN_USERNAME` | 初期管理者のユーザー名（3〜50文字の英数字と `._-`） |
| `ADMIN_PASSWORD` | 初期管理者のパスワード（8〜72文字、英字と数字を含む） |
| `ADMIN_CONTACT_EMAIL` ほか | 任意（空でよい） |

保存は Ctrl+O → Enter、終了は Ctrl+X です。

## 10. ファイアウォール（VM）

22番（SSH）と 8443番（HTTPS）だけを開けます。**SSH で作業中は、必ず 22番を先に許可**してから有効にしてください（逆にすると接続が切れます）。

```bash
sudo ufw allow 22/tcp
sudo ufw allow 8443/tcp
sudo ufw enable
sudo ufw status          # 22/tcp と 8443/tcp が ALLOW になっていれば OK
```

## 11. 起動する（VM）

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now attendance      # 自動起動の登録と起動
sudo journalctl -u attendance -f            # ログを見る（Ctrl+C で戻る。アプリは止まらない）
```

ログに次の2行が出れば成功です（初回は20〜30秒かかります）。

- `Started AttendanceApplication`
- `初期管理者を作成しました（ユーザーID=1）`

**初期管理者を確認したら、設定ファイルから `ADMIN_PASSWORD` の行を消して再起動します**（S-17）。

```bash
sudo nano /etc/attendance/attendance.env    # ADMIN_PASSWORD の行を削除して保存
sudo systemctl restart attendance
```

## 12. 動作確認（ホストPC、I-08・T-50）

| 確認すること | 期待する結果 |
|---|---|
| ブラウザで `https://192.168.56.10:8443/login` を開く | ログイン画面が出て、証明書の警告が出ない |
| 初期管理者でログイン | 打刻画面（管理者）が表示される |
| `http://192.168.56.10:8080` を開く | つながらない |
| 開発者ツール（F12）→「アプリケーション」→ Cookie の JSESSIONID | `Secure`・`HttpOnly`・`SameSite=Lax` が付いている |
| VM で `curl -sk https://localhost:8443/actuator/health` | `{"status":"UP",...}` |
| VM を再起動（`sudo reboot`）してから再びログイン画面を開く | 自動で起動している |

## 13. デモ用データを入れる（任意、VM）

各部署50名（計500名）と過去30日分の勤怠の仮データを入れます。一般ユーザーが既にいる場合は何もしません。

```bash
sudo nano /etc/systemd/system/attendance.service
# ExecStart の末尾 --spring.profiles.active=prod を --spring.profiles.active=prod,demo に変えて保存
sudo systemctl daemon-reload && sudo systemctl restart attendance
sudo journalctl -u attendance -n 30          # 「デモ利用者 ...名を作成しました」を確認
sudo cat /opt/attendance/demo-users.csv      # デモ利用者のユーザー名とパスワードの一覧
```

確認したら `prod,demo` を `prod` に戻しておきます。`demo-users.csv` は管理者だけが保管し、デモが終わったら `sudo rm /opt/attendance/demo-users.csv` で消してください。

## 14. 運用

### 毎日の操作

| したいこと | コマンド（VM） |
|---|---|
| 状態を見る | `sudo systemctl status attendance` |
| 止める・起動する・再起動 | `sudo systemctl stop attendance` ／ `start` ／ `restart` |
| ログを見る | `sudo journalctl -u attendance -f`、または `/var/log/attendance/app.log`（日次で切り替え、30日保存） |

### バックアップ（毎日 02:30、7世代）

```bash
sudo -u postgres crontab -e
# いちばん下に次の1行を追加して保存
30 2 * * * /opt/attendance/attendance-backup.sh >> /var/backups/attendance/backup.log 2>&1
```

すぐ試すときは `sudo -u postgres /opt/attendance/attendance-backup.sh` を実行し、`sudo ls -l /var/backups/attendance` にファイルができることを確認します。週1回は別の保存先へコピーしてください。

### 復元

```bash
sudo systemctl stop attendance
sudo -u postgres pg_restore --clean --if-exists -d attendance /var/backups/attendance/<ファイル名>.dump
sudo systemctl start attendance
```

復元したら、打刻と一覧が表示できることを確認します。

### アプリの更新

ホストPC で 6 章のとおり `.\mvnw.cmd clean package` → `scp .\target\attendance.jar <VMのユーザー>@192.168.56.10:/tmp/` を行い、VM で次を実行します。

```bash
sudo install -o attendance -g attendance -m 644 /tmp/attendance.jar /opt/attendance/attendance.jar
sudo systemctl restart attendance
```

本番への反映は GitHub のタグ（例: v1.0）を付けたソースから行い、デモの直前には変更しないでください。

### 管理者のパスワードの緊急復旧（基本設計 10.7）

管理者全員がパスワードを失った場合だけ、運用担当が行います。

```bash
java -jar /opt/attendance/attendance.jar hash-password    # 一時パスワードを2回入力 → BCrypt のハッシュが表示される
sudo -u postgres psql attendance
```

```sql
BEGIN;
UPDATE users SET password_hash = '<表示されたハッシュ>', failed_login_count = 0, locked_until = NULL
 WHERE user_id = <対象の管理者のID> AND role = 'ROLE_ADMIN' AND deleted_at IS NULL;
COMMIT;
```

一時パスワードでログインし、ユーザー情報編集（SCR-012）で自分のパスワードを設定し直します（設定後は再ログイン）。
実施日時・実施者・対象ユーザーIDを運用記録に残します（パスワードは記録しない）。

## 15. うまくいかないとき

まず `sudo journalctl -u attendance -n 100` で、最後のエラーを確認します。

| 症状・ログ | 原因と対処 |
|---|---|
| `UnsupportedClassVersionError` | Java が 25 より古い。4 章で Java 25 を入れる |
| `password authentication failed for user "attendance"` | `DB_PASSWORD` が 5-2 のパスワードと違う。設定ファイルを直して再起動 |
| `Connection refused`（5432） | PostgreSQL が止まっている。`sudo systemctl start postgresql` |
| 証明書のファイルで `Permission denied`・`NoSuchFile` | 8 章の配置と権限（所有者 attendance、600）を確認 |
| ログに `管理者が0名です` | `ADMIN_USERNAME`・`ADMIN_PASSWORD` が空か条件を満たしていない。直して再起動 |
| ブラウザでつながらない | `sudo ufw status` で 8443 が許可されているか、`ip -4 addr` で 192.168.56.10 が付いているか、VirtualBox のアダプター2がホストオンリーか |
| 証明書の警告が出る | その PC にルート認証局（rootCA.pem）が登録されていない（付録）。または証明書に入れた IP と開いている IP が違う |
| プロファイルが `prod` にならない・設定が読まれない | ファイルの改行コードが CRLF。`sudo sed -i 's/\r$//' <ファイル>` で直す |

---

## 付録: チームの別の PC で証明書の警告を出さない

`mkcert -install` をした PC 以外では、ブラウザに警告が出ます。警告を消したい PC には、**ルート認証局の証明書（`rootCA.pem`）だけ**を渡して登録します。

1. 発行した PC で `mkcert -CAROOT` を実行し、表示されたフォルダーの `rootCA.pem` をコピーする（**`rootCA-key.pem` は渡さない**）
2. 渡した先の PC で、ファイル名を `rootCA.crt` に変えてダブルクリック →「証明書のインストール」
3. 「ローカル コンピューター」→「証明書をすべて次のストアに配置する」→「信頼されたルート証明機関」を選んで完了
4. ブラウザを開き直して `https://192.168.56.10:8443` を開く
