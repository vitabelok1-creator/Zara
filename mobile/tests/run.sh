set -eu
S=${SDK:-$PWD/../../sdk}
out=$(mktemp -d)
java -jar $S/ecj.jar -1.8 -bootclasspath $S/android-35/android.jar:$S/android-15/core-lambda-stubs.jar -proc:none -d $out src/Russian.java tests/baya/RussianTest.java src/Route.java tests/RouteTest.java src/Commands.java src/Fast.java tests/CommandsTest.java src/Transfer.java tests/TransferTest.java
java -ea -cp $out ru.zara.local.CommandsTest
java -ea -cp $out ru.zara.local.RouteTest
java -ea -cp $out ru.zara.local.RussianTest
java -ea -cp $out ru.zara.local.TransferTest
python3 tests/apk.py "$S/Zara-arm64-v8a.apk"
python3 tests/privacy.py "$S/Zara-arm64-v8a.apk"
python3 tests/install.py "$S/Zara-arm64-v8a.apk"
