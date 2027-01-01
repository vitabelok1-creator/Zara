"""Inspect a release and optionally compare payload bytes against an earlier ARM64 beta."""
import hashlib
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import zipfile

sdk = Path(os.environ.get('SDK', '../../sdk')).resolve()
tools = sdk / 'android-15'
apk = Path(sys.argv[1])
def invoke(name, *args):
    return subprocess.run([tools / name, *args], check=True, text=True, capture_output=True).stdout

def signatures(file):
    print(file.name, file.stat().st_size, hashlib.sha256(file.read_bytes()).hexdigest())
    invoke('zipalign', '-c', '-P', '16', '4', file)
    invoke('apksigner', 'verify', file)
    report = invoke('apksigner', 'verify', '--min-sdk-version', '23', '--verbose', '--print-certs', file)
    for v in range(1,4):
        assert re.search(f'Verified using v{v} scheme .*: true', report)
    cert = re.search('Signer #1 certificate SHA-256 digest: (.+)', report).group(1)
    print('v1 v2 v3 signatures and alignment verified. Certificate SHA-256', cert)
    return cert

cert = signatures(apk)
badging = invoke('aapt', 'dump', 'badging', apk)
for line in ("package: name='ru.zara.mobile' versionCode='9'", "sdkVersion:'30'", "targetSdkVersion:'35'",
             "launchable-activity: name='ru.zara.local.Main'", "application-label:'Зара 1.2'"):
    assert line in badging, line
manifest = invoke('aapt','dump','xmltree',apk,'AndroidManifest.xml')
assert re.search('extractNativeLibs.*0xffffffff',manifest)
for cls in ('Main','Listen','Fetch'):
    assert 'ru.zara.local.'+cls in manifest
print('Package, native extraction, SDK, manifest and activity OK')
with zipfile.ZipFile(apk) as z, apk.open('rb') as raw:
    assert z.testzip() is None and len(set(z.namelist())) == len(z.namelist())
    for info in z.infolist():
        assert not info.filename.startswith('/') and '..' not in info.filename.split('/')
        raw.seek(info.header_offset + 26)
        name_len, extra_len = struct.unpack('<HH', raw.read(4))
        data_offset = info.header_offset + 30 + name_len + extra_len
        if info.filename in ('resources.arsc','classes.dex'):
            assert info.compress_type == zipfile.ZIP_STORED and data_offset % 4 == 0
        if info.filename.startswith('lib/'):
            arch = info.filename.split('/')[1]
            data = z.read(info.filename)
            assert info.compress_type == zipfile.ZIP_DEFLATED
            assert data[:6] == b'\x7fELF\x02\x01'
            assert struct.unpack_from('<H', data,18)[0] == {'arm64-v8a':183,'x86_64':62}[arch]
            phoff, = struct.unpack_from('<Q',data,32)
            stride,count = struct.unpack_from('<HH',data,54)
            legacy=info.filename.split('/')[-1] in ('libpytorch_jni_lite.so','libfbjni.so','libc++_shared.so')
            required=4096 if legacy else 16384
            for i in range(count):
                p = phoff + stride*i
                if struct.unpack_from('<I',data,p)[0] == 1:
                    offset, addr = struct.unpack_from('<QQ',data,p+8)
                    alignment, = struct.unpack_from('<Q',data,p+48)
                    assert alignment >= required and (addr-offset)%required==0
            print(info.filename, 'ELF 4K only (PyTorch 2.1)' if legacy else 'ELF 16K OK')
    if len(sys.argv)>2:
        old=Path(sys.argv[2])
        signatures(old)
        with zipfile.ZipFile(old) as prior:
            assert prior.testzip() is None
            for name in prior.namelist():
                if name.startswith(('lib/','assets/')):
                    assert prior.read(name)==z.read(name), name
            print('Previous ARM64 libraries and assets identical')
