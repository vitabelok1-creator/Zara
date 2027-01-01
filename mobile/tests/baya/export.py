"""Export only for private noncommercial use. No model is tracked in this repository.
Requires official v5_6_ru.pt and its LICENSE (CC BY-NC-SA 4.0) from Silero Team.
Never load an unverified Python model package. Use a separate working directory.
"""
import torch,hashlib,time,io
from torch.jit.mobile import _load_for_lite_interpreter
torch.set_num_threads(3)
path='v5_6_ru.pt'
assert hashlib.sha256(open(path,'rb').read()).hexdigest()=='04cc9b1d08ce38bcaa9d02c488d80d3e6806d17f7eaa7c95982f36a3cbf50b2e'
m=torch.package.PackageImporter(path).load_pickle('tts_models','model')
p=m.packages[m.speaker_to_package['baya']]
ids,mi=p.get_speakers('baya')
assert ids==[1]
class Voice(torch.nn.Module):
 def __init__(self):
  super().__init__()
  self.tts=p.models[mi]
 def forward(self,tokens:torch.Tensor):
  return self.tts(tokens,torch.ones([1],dtype=torch.long),24000)[0].flatten()
v=torch.jit.script(Voice().eval())
b=v._save_to_buffer_for_lite_interpreter()
open('Baya.ptl','wb').write(b)
print('model',len(b),hashlib.sha256(b).hexdigest(),flush=True)
t=time.monotonic()
m2=_load_for_lite_interpreter(io.BytesIO(b))
print('load',time.monotonic()-t)
for s in ['прив+ет.','на стол+е с+орок два +яблока.','как тво+и дел+а?','доброе утро!']:
 x=p.preprocess_tacotron(s)[0].unsqueeze(0)
 t=time.monotonic()
 y=m2(x)
 print(s,y.shape,float(y.abs().max()),time.monotonic()-t)
 assert y.isfinite().all() and y.abs().max()>0.05
