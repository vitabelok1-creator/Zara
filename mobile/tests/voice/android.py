"""Preview end-to-end on the selected Android emulator only. Requires adb and a foreground, unlocked emulator."""
import re
import subprocess
import time
import sys
import xml.etree.ElementTree as ET

package = "ru.zara.mobile"
def adb(*args, timeout=150):
    return subprocess.check_output(["adb", *args], timeout=timeout, text=True, errors="replace")

def find(label, retries=3):
    for _ in range(retries):
        xml = adb("exec-out", "uiautomator", "dump", "/dev/tty")
        if "<hierarchy" in xml and "</hierarchy>" in xml:
            nodes = ET.fromstring(xml[xml.index("<hierarchy"):xml.index("</hierarchy>")+12])
            for node in nodes.iter("node"):
                a = node.attrib
                if a.get("package") == package and label in (a.get("text"),a.get("content-desc")):
                    l,t,r,b = map(int,re.findall(r"\d+",a["bounds"]))
                    return (l+r)//2,(t+b)//2
        time.sleep(3)
    raise AssertionError("No visible Zara control " + label)

def tap(label):
    x,y = find(label)
    print("Tap",label,x,y,flush=True)
    adb("shell","input","tap",str(x),str(y))
    time.sleep(2)

def logs():
    return adb("logcat","-d","-t","8000","-v","brief","ZaraVoice:I","*:S")

def check(trace):
    assert "Preview tap" in trace, "Preview tap not observed"
    trace=trace.rsplit("Preview tap",1)[1]
    m=re.search(r"First PCM submitted bytes=(\d+) ms=(\d+)",trace)
    assert m and int(m[1])>0,"No PCM accepted by AudioTrack"
    assert not any(x in trace for x in ("cancelled", "error stage=", "start_timeout"))
    print("Android PCM PASS",m.group(0))
    end=re.search(r"Playback frames=(\d+) expected=(\d+)",trace)
    assert end and int(end[1])>=int(end[2])>0,"AudioTrack did not drain"
    print("Android drain PASS",end.group(0))

if __name__ == "__main__":
    if len(sys.argv)==2:
        with open(sys.argv[1]) as f:
            check(f.read())
    else:
        assert adb("get-serialno").strip().startswith("emulator-")
        adb("shell","am","start","-n",package+"/ru.zara.local.Main")
        time.sleep(6)
        tap("Меню")
        tap("Голос Зары")
        # Correlate the new button press. Never accept a historical pass.
        previous=logs().count("Preview tap")
        tap("Проверить голос Зары")
        time.sleep(12)
        trace=logs()
        print(trace,flush=True)
        assert trace.count("Preview tap")>previous, "No new preview tap"
        check(trace)
