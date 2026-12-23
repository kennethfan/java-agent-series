#!/usr/bin/env bash
# 供 MCP 客户端以 stdio 方式启动 X1 服务端：构建/取类路径的输出全部重定向到 stderr，
# stdout 只留给 MCP JSON-RPC；首次运行如离线缓存不完整会自动联网解析依赖。
set -euo pipefail
MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$MODULE_DIR"

if ! mvn -q -o -DskipTests package dependency:build-classpath \
    -Dmdep.outputFile=target/classpath.txt >&2; then
  mvn -q -DskipTests package dependency:build-classpath \
    -Dmdep.outputFile=target/classpath.txt >&2
fi

exec java -cp "target/classes:$(cat target/classpath.txt)" \
  com.example.agent.x01.Main --stdio
