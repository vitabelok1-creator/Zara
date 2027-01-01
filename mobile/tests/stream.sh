set -eu
S=${SDK:-$PWD/../../sdk}
out=$(mktemp -d)
java -jar $S/ecj.jar -1.8 -bootclasspath "$S/android-35/android.jar:$S/android-15/core-lambda-stubs.jar" -proc:none -d $out src/Stream.java tests/StreamTest.java
if [ $# -eq 2 ];then
 key=$(openssl rand -hex 16)
 "$1" -m "$2" --host 127.0.0.1 --port 18217 -c 4096 -t 4 -np 1 --cache-ram 256 --api-key "$key" --no-webui --reasoning-budget 0 >$out/server.log 2>&1 &
 pid=$!
 trap 'kill "$pid" 2>/dev/null || true' EXIT
 java -ea -cp "$out:$S/json.jar" ru.zara.local.StreamTest "$key"
else
 java -ea -cp "$out:$S/json.jar" ru.zara.local.StreamTest
fi
