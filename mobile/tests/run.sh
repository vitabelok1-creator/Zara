set -eu
S=${SDK:-$PWD/../../sdk}
out=$(mktemp -d)
java -jar $S/ecj.jar -1.8 -bootclasspath $S/android-35/android.jar -proc:none -d $out src/Commands.java tests/CommandsTest.java
java -ea -cp $out ru.zara.local.CommandsTest
python3 tests/apk.py "$S/Zara-arm64-v8a.apk"
