#!/usr/bin/env bash
# MySQL 备份脚本：mysqldump 单事务一致性备份并 gzip 压缩
# 用法：DB_NAME=hrms DB_USER=hrms DB_PASSWORD=*** ./scripts/mysql-backup.sh [备份目录]
set -euo pipefail
BACKUP_DIR="${1:-./backups}"
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-hrms}"
DB_USER="${DB_USER:-hrms}"
: "${DB_PASSWORD:?请通过环境变量 DB_PASSWORD 提供数据库密码}"
mkdir -p "$BACKUP_DIR"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="$BACKUP_DIR/${DB_NAME}-${STAMP}.sql.gz"
export MYSQL_PWD="$DB_PASSWORD"
mysqldump --host="$DB_HOST" --port="$DB_PORT" --user="$DB_USER" \
  --single-transaction --routines --triggers --events --hex-blob \
  --set-gtid-purged=OFF --default-character-set=utf8mb4 "$DB_NAME" | gzip -9 > "$FILE"
chmod 600 "$FILE"
echo "备份完成：$FILE ($(du -h "$FILE" | cut -f1))"
echo "建议保留最近 7 天每日备份与最近 4 周每周备份，并定期在独立库执行 scripts/mysql-restore.sh 演练恢复。"
