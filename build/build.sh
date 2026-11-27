#!/bin/bash
set -e
# 自动定位源码根目录：脚本在 build/ 下，根目录是它的上一级
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source build/env.sh

rm -rf build/gen build/obj build/dex build/apk
mkdir -p build/gen build/obj build/dex build/apk

echo "[1/6] aapt2 compile 资源"
$AAPT2 compile --dir res -o build/apk/res.zip

echo "[2/6] aapt2 link 生成 R.java + 资源包"
$AAPT2 link \
  -o build/apk/base.apk \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java build/gen \
  build/apk/res.zip \
  --min-sdk-version 26 --target-sdk-version 34 \
  --auto-add-overlay

echo "[3/6] javac 编译（含 R.java）"
find src build/gen -name "*.java" > build/sources.txt
rm -rf build/obj && mkdir -p build/obj
javac --release 11 -classpath "$ANDROID_JAR" \
  -d build/obj @build/sources.txt > build/javac.log 2>&1
if grep -q "error:" build/javac.log; then
  echo "!! 编译失败："
  grep -A2 "error:" build/javac.log | head -30
  exit 1
fi
if [ ! -d build/obj/com/cxwatch ]; then echo "!! 没有产出 class，终止"; exit 1; fi

echo "[4/6] d8 转 dex"
find build/obj -name "*.class" > build/classes.txt
$D8 --lib "$ANDROID_JAR" --min-api 26 --output build/dex @build/classes.txt

echo "[5/6] 打包 APK"
cd build/apk
cp base.apk unsigned.apk
cd "$ROOT"
(cd build/dex && zip -q -r ../apk/unsigned.apk classes.dex)
$ZIPALIGN -f -p 4 build/apk/unsigned.apk build/apk/aligned.apk

echo "[6/6] 签名"
if [ ! -f build/keystore.jks ]; then
  keytool -genkeypair -v -keystore build/keystore.jks -storepass cxwatch -keypass cxwatch \
    -alias cxwatch -keyalg RSA -keysize 2048 -validity 10950 \
    -dname "CN=CXWatch, OU=Local, O=Local, L=Local, S=Local, C=CN" >/dev/null 2>&1
fi
rm -f build/apk/cxwatch.apk
java -jar $BT/lib/apksigner.jar sign \
  --ks build/keystore.jks --ks-pass pass:cxwatch --key-pass pass:cxwatch \
  --ks-key-alias cxwatch \
  --out build/apk/cxwatch.apk build/apk/aligned.apk

java -jar $BT/lib/apksigner.jar verify --print-certs build/apk/cxwatch.apk | head -3
ls -lh build/apk/cxwatch.apk
echo "构建完成: $ROOT/build/apk/cxwatch.apk"
