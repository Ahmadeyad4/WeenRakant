#!/bin/sh
set -e
JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
rm -rf out && mkdir -p out/classes out/gen
[ -f park.keystore ] || keytool -genkeypair -keystore park.keystore -storepass parkpark -keypass parkpark -alias park -keyalg RSA -keysize 2048 -validity 10000 -dname CN=Park
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -I "$JAR"
javac -encoding UTF-8 --release 8 -classpath "$JAR" -d out/classes src/iq/park/app/*.java out/gen/iq/park/app/R.java
dalvik-exchange --dex --min-sdk-version=24 --output=out/classes.dex out/classes
aapt package -f -M AndroidManifest.xml -S res -I "$JAR" -F out/unsigned.apk
(cd out && zip -qj unsigned.apk classes.dex)
zipalign -f 4 out/unsigned.apk out/aligned.apk
apksigner sign --ks park.keystore --ks-pass pass:parkpark --out out/WeenRakant.apk out/aligned.apk
