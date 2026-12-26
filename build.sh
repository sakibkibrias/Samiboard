set -e
cd "$(dirname "$0")"
export JAVA_HOME=$PWD/toolchain/jdk
export PATH=$JAVA_HOME/bin:$PATH
BT=$PWD/toolchain/sdk/build-tools/34.0.0
JAR=$PWD/toolchain/sdk/platforms/android-34/android.jar
[ -f build/debug.keystore ] && cp build/debug.keystore debug.keystore.preserve
rm -rf build && mkdir -p build/compiled build/classes build/dex build/gen
[ -f debug.keystore.preserve ] && cp debug.keystore.preserve build/debug.keystore
echo "== aapt2 compile =="
find app/res -type f | xargs $BT/aapt2 compile -o build/compiled
echo "== aapt2 link =="
$BT/aapt2 link -o build/unsigned.apk -I $JAR --manifest app/AndroidManifest.xml \
  -A app/assets --java build/gen build/compiled/*.flat --min-sdk-version 26 --target-sdk-version 34
echo "== javac =="
find app/src build/gen -name '*.java' > build/sources.txt
javac -encoding UTF-8 -source 17 -target 17 -cp $JAR -d build/classes @build/sources.txt
echo "== d8 =="
$BT/d8 --lib $JAR --min-api 26 --output build/dex $(find build/classes -name '*.class')
cd build/dex && zip -q ../unsigned.apk classes.dex && cd ../..
echo "== zipalign + sign =="
$BT/zipalign -f -p 4 build/unsigned.apk build/aligned.apk
if [ ! -f build/debug.keystore ]; then
  keytool -genkeypair -keystore build/debug.keystore -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
mkdir -p ~/workspace/your_files
$BT/apksigner sign --ks build/debug.keystore --ks-pass pass:android --key-pass pass:android \
  --out ~/workspace/your_files/Samiboard-2.1.7.apk build/aligned.apk
echo "== verify =="
$BT/apksigner verify --verbose ~/workspace/your_files/Samiboard-2.1.7.apk
$BT/aapt2 dump badging ~/workspace/your_files/Samiboard-2.1.7.apk | head -6
$BT/aapt2 dump xmltree ~/workspace/your_files/Samiboard-2.1.7.apk --file AndroidManifest.xml | grep -iE 'BIND_INPUT_METHOD|KeyboardService|InputMethod' 
ls -lh ~/workspace/your_files/Samiboard-2.1.7.apk
unzip -l ~/workspace/your_files/Samiboard-2.1.7.apk
