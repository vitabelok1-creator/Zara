"""Check the actual APK manifest and code against the restricted mobile feature set."""
import re
import os
import sys
import subprocess
import zipfile
from pathlib import Path

aapt = Path(os.getenv("SDK", "../../sdk")) / "android-15/aapt"
def dump(what, apk, *args):
    return subprocess.check_output([aapt,"dump",what,apk,*args],text=True)

def audit(apk):
    manifest = dump("xmltree", apk, "AndroidManifest.xml")
    names = re.findall(r"uses-permission[^:]*: name='([^']+)'",dump("permissions",apk))
    expected = {"android.permission."+name for name in (
        "INTERNET", "POST_NOTIFICATIONS", "RECORD_AUDIO", "FOREGROUND_SERVICE",
        "FOREGROUND_SERVICE_DATA_SYNC", "FOREGROUND_SERVICE_MICROPHONE")}
    assert len(names)==6 and set(names)==expected, names
    assert manifest.count("E: service ")==2
    assert manifest.count("E: activity ")==1
    assert "E: receiver " not in manifest and "E: provider " not in manifest
    assert "E: activity-alias " not in manifest and "E: permission " not in manifest
    for section in manifest.split("E: service ")[1:]:
        assert re.search(r'android:exported.*0x0\b',section)
    for cls in ["Main","Listen","Fetch"]:
        assert "ru.zara.local."+cls in manifest
    forbidden = [
        "AccessibilityService", "AccessibilityNodeInfo", "AccessibilityEvent",
        "android/accessibilityservice/", "android/view/accessibility/", "BIND_ACCESSIBILITY",
        "android.accessibilityservice", "getRootInActiveWindow", "performGlobalAction",
        "dispatchGesture", "performAction", "NotificationListenerService",
        "BIND_NOTIFICATION_LISTENER", "android/service/notification/NotificationListener",
        "READ_SMS", "RECEIVE_SMS", "SEND_SMS", "SmsManager", "content://sms",
        "android.provider.Telephony", "SYSTEM_ALERT_WINDOW", "canDrawOverlays",
        "MANAGE_OVERLAY_PERMISSION", "TYPE_APPLICATION_OVERLAY","WindowManager$LayoutParams",
        "MediaProjectionManager", "DeviceAdminReceiver", "DexClassLoader",
        "queryIntentActivities","getInstalledApplications","getInstalledPackages",
        "getPrimaryClip", "android.intent.action.SEND", "ru/zara/local/Video;",
        "ACTION_MANAGE_OVERLAY_PERMISSION", "ACTION_ACCESSIBILITY_SETTINGS", "dispatchMediaKeyEvent"
    ]
    def check(name, data):
        for item in forbidden:
            assert item.lower().encode() not in data.lower(), (name,item)
    check('manifest',manifest.encode())
    for src in Path('src').glob('*.java'):
        check(str(src),src.read_bytes())
    with zipfile.ZipFile(apk) as z:
        assert not any(f.startswith('res/xml/') for f in z.namelist())
        assert [x for x in z.namelist() if x.endswith('.dex')]==['classes.dex']
        for name in z.namelist():
            if name.endswith(('.so','.dex')):
                check(name,z.read(name))
        dex=z.read('classes.dex')
        for item in [b'ru/zara/local/Brain;',b'ru/zara/local/Chat;',b'ru/zara/local/Speech;',
                     b'org/vosk/Recognizer;',b'android.intent.action.VIEW',b'setPrimaryClip']:
            assert item in dex,item
    print("Allowed permissions:",", ".join(sorted(names)))
    print("One launcher, two internal services. No forbidden manifest, source, DEX or native references.")
if __name__=='__main__':
    audit(sys.argv[1])
