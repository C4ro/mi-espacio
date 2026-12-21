#!/usr/bin/env bash
# Compila Mi Espacio sin Android Studio: aapt2 + javac + d8 + apksigner.
set -euo pipefail
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-/opt/android-sdk}
BT=$SDK/build-tools/36.0.0
JAR=$SDK/platforms/android-34/android.jar
OUT=build
rm -rf $OUT && mkdir -p $OUT/res $OUT/gen $OUT/classes $OUT/dex

$BT/aapt2 compile --dir app/res -o $OUT/res/
$BT/aapt2 link -o $OUT/base.apk -I $JAR --manifest app/AndroidManifest.xml \
  --java $OUT/gen $OUT/res/*.flat --min-sdk-version 24 --target-sdk-version 28

javac -nowarn --release 8 -encoding UTF-8 -cp $JAR \
  -d $OUT/classes $(find app/src $OUT/gen -name '*.java') 2>&1 | grep -v "^warning:\|^Note:\|bootstrap\|^[0-9]* warning" || true
ls $OUT/classes/cl/familia/miespacio/MainActivity.class >/dev/null

$BT/d8 --release --min-api 24 --lib $JAR --output $OUT/dex $(find $OUT/classes -name '*.class')
cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 $OUT/unsigned.apk $OUT/aligned.apk

# Clave de firma: guárdala; las futuras versiones deben firmarse con la misma.
if [ ! -f firma/mi-espacio.jks ]; then
  mkdir -p firma
  keytool -genkeypair -keystore firma/mi-espacio.jks -alias miespacio -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass miespacio -keypass miespacio -dname "CN=Mi Espacio" >/dev/null 2>&1
fi
$BT/apksigner sign --ks firma/mi-espacio.jks --ks-pass pass:miespacio --out MiEspacio.apk $OUT/aligned.apk
$BT/apksigner verify MiEspacio.apk && echo "OK -> $(pwd)/MiEspacio.apk"
