#!/bin/bash
# DB のバックアップ（基本設計 10.1）。postgres ユーザーの cron で毎日 02:30 に実行し、7世代を保管する。
#   sudo -u postgres crontab -e
#   30 2 * * * /opt/attendance/attendance-backup.sh
# 復元: アプリ停止 → pg_restore --clean --if-exists -d attendance <ファイル> → アプリ起動 → 打刻・一覧の確認
set -euo pipefail

BACKUP_DIR=/var/backups/attendance
KEEP=7

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"
FILE="$BACKUP_DIR/attendance-$(date +%Y%m%d-%H%M%S).dump"
pg_dump -Fc -d attendance -f "$FILE"
chmod 600 "$FILE"

# 古いものを削除（新しい順に KEEP 件を残す）
ls -1t "$BACKUP_DIR"/attendance-*.dump 2>/dev/null | tail -n +$((KEEP + 1)) | xargs -r rm --
echo "$(date '+%F %T') backup: $FILE"
