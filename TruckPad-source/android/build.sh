#!/bin/sh
# Rebuild the APK on Ubuntu/Zorin:
#   sudo apt install default-jdk-headless aapt apksigner zipalign dalvik-exchange android-sdk-platform-23
set -e
cd "$(dirname "$0")"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf build && mkdir -p build/classes
aapt2 compile --dir res -o build/res.zip
aapt2 link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml --min-sdk-version 21 --target-sdk-version 34 build/res.zip
javac --release 8 -nowarn -classpath "$JAR" -d build/classes src/com/truckpad/v1/*.java
dalvik-exchange --dex --output=build/classes.dex build/classes
(cd build && zip -q base.apk classes.dex)
zipalign -f -p 4 build/base.apk build/aligned.apk
[ -f truckpad.keystore ] || keytool -genkeypair -keystore truckpad.keystore -storepass truckpad -keypass truckpad -alias truckpad -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=TruckPad"
apksigner sign --ks truckpad.keystore --ks-pass pass:truckpad --out ../TruckPad-v1.2.apk build/aligned.apk
rm -f ../TruckPad-v1.2.apk.idsig
