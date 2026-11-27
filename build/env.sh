# SDK 路径：优先用环境变量，其次用这里的默认值
export SDK="${SDK:-/root/.cache/panelapp-build}"
export ANDROID_JAR="${ANDROID_JAR:-$SDK/android-34/android.jar}"
export BT="${BT:-$SDK/bt/android-14}"
export D8="$BT/d8"
export APKSIGNER="$BT/apksigner"
export AAPT2="${AAPT2:-/usr/bin/aapt2}"
export ZIPALIGN="${ZIPALIGN:-/usr/bin/zipalign}"
