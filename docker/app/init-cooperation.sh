#!/bin/bash
set -e

# 获取当前脚本所在目录的绝对路径
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# 切换到当前脚本所在目录
cd "$SCRIPT_DIR"

# 停止并移除 Docker 容器
docker-compose down

# 如果 pip/studio:latest 镜像存在，则删除它
if docker images | grep -q casll/studio:latest; then
    docker rmi casll/studio:latest
fi

# 构建 Docker 镜像 pip/studio:latest，使用位于 package 目录下的 Dockerfile
docker build -t casll/studio:latest ./

# 启动 Docker 容器
docker-compose up -d

if docker images -f "dangling=true" -q | grep -q .; then
    docker rmi $(docker images -f "dangling=true" -q)
fi

echo "===========init cooperation success==============="
