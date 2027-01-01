import time,subprocess,struct,statistics,os
samples=[]
for i in range(10):
 t=time.perf_counter()
 p=subprocess.Popen(['host/elena',os.path.abspath('data'),'0.97'],stdin=subprocess.PIPE,stdout=subprocess.PIPE,bufsize=0)
 p.stdin.write('Привет! Я Зара. Я рядом и готова помочь.'.encode())
 p.stdin.close()
 header=p.stdout.read(4)
 buf=p.stdout.read(1024)
 dt=1000*(time.perf_counter()-t)
 buf+=p.stdout.read()
 assert p.wait()==0 and len(buf)>6000 and any(buf),p.returncode
 hz=struct.unpack('<I',header)[0]
 samples.append(round(dt,1))
print('Host x86_64, new subprocess each time, first PCM ms',samples,'median',statistics.median(samples),'Hz',hz,'duration s',round(len(buf)/2/hz,2))
