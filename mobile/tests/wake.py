"""Synthetic smoke test, not a microphone accuracy benchmark. Requires Python vosk, ffmpeg and eSpeak."""
import subprocess as sp,sys,vosk,json,os
vosk.SetLogLevel(-1)
model=vosk.Model(sys.argv[1])
keys=['Зара','Зара, сколько времени']
other=['Привет','Привет как дела','Завтра будет дождь','Программа','Включи музыку','я люблю читать','Тихий вечер','Заранее спасибо']
for q in keys+other:
 cmd=['espeak','-v','ru','--stdout',q]
 if 'ESPEAK_ROOT' in os.environ:cmd.insert(1,'--path='+os.environ['ESPEAK_ROOT'])
 wav=sp.check_output(cmd,stderr=sp.DEVNULL)
 data=sp.check_output(['ffmpeg','-loglevel','error','-i','-','-ar','16000','-f','s16le','-'],input=wav)+bytes(48000)
 r=vosk.KaldiRecognizer(model,16000,'["зара","[unk]"]')
 r.SetWords(True)
 hit=False
 for i in range(0,len(data),3200):
  if r.AcceptWaveform(data[i:i+3200]):
   j=json.loads(r.Result());t=j.get('text','');conf=(j.get('result')or[{}])[0].get('conf',0)
   if t in ('зара','зара [unk]') and conf>=0.85:hit=True
   if t:print(q,t,conf,hit)
 print('OK' if hit==(q in keys) else 'MISS',q)
