#!/bin/bash
# 单一发布包：诊断能力内置，但入口藏起来（长按底部状态行触发）
set -e
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
mkdir -p dist
sed -i "s/public static final boolean DIAG = .*/public static final boolean DIAG = true;/" src/com/cxwatch/App.java
sed -i "s/android:versionName=\"[^\"]*\"/android:versionName=\"1.2\"/" AndroidManifest.xml
bash build/build.sh 2>&1 | tail -3
cp build/apk/cxwatch.apk "dist/作业哨兵-1.2.apk"
ls -lh dist/
