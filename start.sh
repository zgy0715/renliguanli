#!/usr/bin/env bash
# Start the default H2 demo. Override ports with BACKEND_PORT / FRONTEND_PORT.
set -Eeuo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_PORT="${BACKEND_PORT:-8000}"
FRONTEND_PORT="${FRONTEND_PORT:-3000}"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVAC_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
BACKEND_PID=''
FRONTEND_PID=''

cleanup() {
  local result=$?
  trap - EXIT INT TERM
  for pid in "$FRONTEND_PID" "$BACKEND_PID"; do
    if [ -n "$pid" ]; then kill "$pid" 2>/dev/null || true; fi
  done
  for pid in "$FRONTEND_PID" "$BACKEND_PID"; do
    if [ -n "$pid" ]; then wait "$pid" 2>/dev/null || true; fi
  done
  exit "$result"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

fail() { echo "启动失败：$*" >&2; exit 1; }
for tool in "$JAVA_BIN" node npm curl; do
  command -v "$tool" >/dev/null 2>&1 || fail "缺少 $tool，请先安装 Java 17+ JDK、Node 18+ 和 Maven。"
done
JAVA_VERSION="$("$JAVA_BIN" -XshowSettings:properties -version 2>&1 | awk '/java.specification.version =/ {print $3}')"
JAVA_MAJOR="${JAVA_VERSION#1.}"
[ "$JAVA_MAJOR" -ge 17 ] || fail '需要 Java 17 或更新版本'
NODE_MAJOR="$(node -p 'process.versions.node.split(".")[0]')"
if [ "$NODE_MAJOR" -ne 18 ] && [ "$NODE_MAJOR" -ne 20 ] && [ "$NODE_MAJOR" -lt 22 ]; then
  fail '需要 Node 18、20 或 22+，建议使用当前 LTS 版本'
fi

for port in "$BACKEND_PORT" "$FRONTEND_PORT"; do
  [[ "$port" =~ ^[0-9]+$ ]] && [ "$port" -ge 1024 ] && [ "$port" -le 65535 ] || fail "端口无效：$port"
  if (: >/dev/tcp/127.0.0.1/"$port") >/dev/null 2>&1; then fail "端口 $port 已被使用，请停止已有应用或设置其他端口。"; fi
done
[ "$BACKEND_PORT" != "$FRONTEND_PORT" ] || fail '前后端端口不能相同'

# Install exactly the committed dependencies when the lockfile has changed.
cd "$PROJECT_DIR/frontend"
LOCK_STAMP="$(node -e "const fs=require('fs'),crypto=require('crypto');process.stdout.write(crypto.createHash('sha256').update(fs.readFileSync('package-lock.json')).digest('hex'))")"
if [ ! -x node_modules/.bin/vite ] || [ ! -f node_modules/.hrms-lock ] || [ "$(cat node_modules/.hrms-lock)" != "$LOCK_STAMP" ]; then
  npm ci --no-audit --no-fund
  printf '%s' "$LOCK_STAMP" > node_modules/.hrms-lock
fi

cd "$PROJECT_DIR/backend"
JAR=target/hrms-backend-1.0.0.jar
# Content + paths detect edits, deletions and restored snapshots without relying on timestamps.
BACKEND_STAMP="$(node - <<'JS'
const fs = require('fs'), path = require('path'), crypto = require('crypto')
const hash = crypto.createHash('sha256')
function include(file) {
  const stat = fs.statSync(file)
  if (stat.isDirectory()) {
    for (const name of fs.readdirSync(file).sort()) include(path.join(file, name))
  } else if (stat.isFile()) {
    hash.update(file).update('\0').update(fs.readFileSync(file)).update('\0')
  }
}
include('pom.xml'); include('src')
process.stdout.write(hash.digest('hex'))
JS
)"
if [ ! -f "$JAR" ] || [ ! -f target/.hrms-source ] || [ "$(cat target/.hrms-source)" != "$BACKEND_STAMP" ]; then
  command -v "$JAVAC_BIN" >/dev/null 2>&1 || fail '构建后端需要完整 JDK（当前缺少 javac）'
  if [ -f mvnw ]; then
    bash ./mvnw -B -ntp clean package -DskipTests
  else
    command -v mvn >/dev/null 2>&1 || fail '构建后端需要 Maven，请先安装并配置 PATH'
    mvn -B -ntp clean package -DskipTests
  fi
  printf '%s' "$BACKEND_STAMP" > target/.hrms-source
fi

"$JAVA_BIN" -jar "$JAR" --server.port="$BACKEND_PORT" &
BACKEND_PID=$!
READY=0
for _ in {1..120}; do
  kill -0 "$BACKEND_PID" 2>/dev/null || fail '后端进程已退出，请检查启动日志'
  if curl --noproxy '*' -fsS --max-time 2 "http://127.0.0.1:$BACKEND_PORT/api/health" >/dev/null 2>&1; then READY=1; break; fi
  sleep 1
done
[ "$READY" -eq 1 ] || fail '后端就绪超时'

cd "$PROJECT_DIR/frontend"
export VITE_NO_HMR="${VITE_NO_HMR:-1}"
export API_PROXY_TARGET="http://127.0.0.1:$BACKEND_PORT"
node node_modules/vite/bin/vite.js --host 0.0.0.0 --port "$FRONTEND_PORT" --strictPort &
FRONTEND_PID=$!
READY=0
for _ in {1..30}; do
  kill -0 "$FRONTEND_PID" 2>/dev/null || fail '前端进程已退出，请检查端口或启动日志'
  if curl --noproxy '*' -fsS --max-time 2 "http://127.0.0.1:$FRONTEND_PORT/api/health" >/dev/null 2>&1; then READY=1; break; fi
  sleep 1
done
[ "$READY" -eq 1 ] || fail '前端代理就绪超时'
echo "HRMS 演示环境已就绪：前端 $FRONTEND_PORT / 后端 $BACKEND_PORT。数据将在重启后重置。"
echo '演示账号：admin / 123456。按 Ctrl+C 停止全部服务。'
# A failed service must also stop its sibling; never leave an orphan after startup failure.
wait -n "$BACKEND_PID" "$FRONTEND_PID"
