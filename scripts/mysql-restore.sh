#!/usr/bin/env bash
# MySQL 恢复脚本：将备份恢复到指定数据库（建议使用独立库名演练，避免覆盖生产库）
# 用法：DB_NAME=hrms_restore DB_USER=root DB_PASSWORD=*** ./scripts/mysql-restore.sh backups/hrms-xxx.sql.gz
set -euo pipefail
FILE="${1:?用法：DB_NAME=hrms_restore ./scripts/mysql-restore.sh <备份文件.sql.gz>}"
[[ -f "$FILE" ]] || { echo "备份文件不存在：$FILE" >&2; exit 1; }
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_NAME="${DB_NAME:-hrms_restore}"
DB_USER="${DB_USER:-root}"
: "${DB_PASSWORD:?请通过环境变量 DB_PASSWORD 提供数据库密码}"
export MYSQL_PWD="$DB_PASSWORD"
mysql --host="$DB_HOST" --port="$DB_PORT" --user="$DB_USER" \
  --default-character-set=utf8mb4 -e "CREATE DATABASE IF NOT EXISTS \`${DB_NAME}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
gunzip -c "$FILE" | mysql --host="$DB_HOST" --port="$DB_PORT" --user="$DB_USER" \
  --default-character-set=utf8mb4 "$DB_NAME"
echo "恢复完成：$FILE -> $DB_NAME"
