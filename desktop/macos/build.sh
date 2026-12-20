#!/bin/bash
# 仅制作本机构建和 ad-hoc 签名。使用自带 LICENSE、无需外部动态库的官方 Node.js 发行包。
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build
runtime=$(node -p "process.execPath")
license=$(dirname "$(dirname "$runtime")")/LICENSE
node -e 'if (Number(process.versions.node.split(".")[0]) < 22) process.exit(1)'
test -f "$license" || { echo "请使用带 LICENSE 的官方 Node.js 22+ 独立发行包。" >&2; exit 1; }
if otool -L "$runtime" | tail -n +2 | grep -Ev '^[[:space:]]+(/System/Library/|/usr/lib/)'; then
    echo "Node.js 依赖本机动态库，请使用官方独立发行包。" >&2
    exit 1
fi
arch=$(uname -m)
compiler=(-module-cache-path "$PWD/build/swift-cache" -target "$arch-apple-macos14")
swiftc "${compiler[@]}" StudioSite.swift tests/SiteTests.swift -o build/site-tests
build/site-tests
app="build/Pip Studio.app"
bin="$app/Contents/MacOS"
resources="$app/Contents/Resources"
icons="build/PipStudio.iconset"
mkdir -p "$bin" "$resources" "$icons"
swiftc "${compiler[@]}" -O StudioSite.swift Worker.swift main.swift -o "$bin/PipStudio"
cp Info.plist "$app/Contents/Info.plist"
cp ../../frontend/public/connector/pip-connector.mjs "$resources/"
cp "$runtime" "$bin/node"
cp "$license" "$resources/Node-LICENSE.txt"
cp ../../LICENSE ../../NOTICE "$resources/"
for size in 16 32 128 256 512; do
    sips -z "$size" "$size" ../../frontend/public/brand-assets/pip-brand-icon.png --out "$icons/icon_${size}x${size}.png" >/dev/null
    pixels=$((size*2))
    sips -z "$pixels" "$pixels" ../../frontend/public/brand-assets/pip-brand-icon.png --out "$icons/icon_${size}x${size}@2x.png" >/dev/null
done
iconutil -c icns "$icons" -o "$resources/PipStudio.icns"
plutil -lint "$app/Contents/Info.plist"
codesign --force -s - "$bin/node"
codesign --force -s - "$app"
codesign --verify --strict --deep "$app"
"$bin/node" --check "$resources/pip-connector.mjs"
ditto -c -k --keepParent --norsrc "$app" "build/Pip-Studio-macOS-$arch.zip"
echo "本地桌面构建完成 · $app · $arch"
