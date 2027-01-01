import sys,zipfile,io,struct,hashlib
with zipfile.ZipFile(sys.argv[1]) as z:
 assert z.testzip() is None
 assert b'LocationManager' not in z.read('classes.dex')
 assert b'ru/zara/local/Main;' in z.read('classes.dex')
 for lib in ('vosk','llama_server','jnidispatch'):
  b=z.read('lib/arm64-v8a/lib'+lib+'.so')
  assert b[:4]==b'\x7fELF' and struct.unpack_from('<H',b,18)[0]==183
  for i in range(struct.unpack_from('<H',b,56)[0]):
   offset=struct.unpack_from('<Q',b,32)[0]+i*56
   if struct.unpack_from('<I',b,offset)[0]==1:
    assert struct.unpack_from('<Q',b,offset+48)[0]>=16384
 assert not any(f.endswith((".pt",".ptl",".wav","elena.zip","libelena.so")) for f in z.namelist())
 for lib in ("libfbjni.so","libpytorch_jni_lite.so","libc++_shared.so"):
  assert "lib/arm64-v8a/"+lib in z.namelist()
 raw=z.read('assets/ru.zip')
 assert hashlib.sha256(raw).hexdigest()=='961d5ff98a17f4aa6de69864d0aa71fa5bac682301d2b5d17a3f24c5c99a46d4'
 with zipfile.ZipFile(io.BytesIO(raw)) as v:
  assert v.testzip() is None and 'vosk-model-small-ru-0.22/am/final.mdl' in v.namelist()
print("ARM64, ELF alignment, DEX, voice model and CRC OK")
