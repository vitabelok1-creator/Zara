"""Exercise the API used by Brain with the actual GGUF and a host build of llama-server."""
import secrets,socket,json,tempfile,subprocess,sys,time,http.client
with tempfile.TemporaryDirectory() as td:
 tcp='--tcp' in sys.argv;path='127.0.0.1' if tcp else td+'/z.sock'
 key=secrets.token_hex(24)
 proc=subprocess.Popen([sys.argv[1],'-m',sys.argv[2],'--host',path,'--port','18215','-c','4096','-t','4','-np','1','--cache-ram','256','--api-key',key,'--no-webui','--reasoning-budget','0'],stderr=None)
 try:
  messages=[dict(role='system',content='Ты Зара, русскоязычная помощница. Отвечай естественно, точно и кратко по-русски. Не выдумывай факты и действия. Управление телефоном доступно только на вкладке Управление.')]
  for i,q in enumerate(['Запомни число 37. Ответь только словом хорошо.','Прибавь к моему числу 5. Ответь только числом.']):
   messages.append(dict(role='user',content=q))
   b=json.dumps(dict(messages=messages,max_tokens=480,temperature=.55,chat_template_kwargs=dict(enable_thinking=False)),ensure_ascii=False).encode()
   t=time.monotonic()
   for _ in range(180):
    assert proc.poll() is None
    with socket.socket(socket.AF_INET if tcp else socket.AF_UNIX) as s:
     s.settimeout(180)
     try:s.connect((path,18215) if tcp else path)
     except OSError:time.sleep(.5);continue
     s.sendall(f'POST /v1/chat/completions HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\nContent-Type: application/json\r\nAuthorization: Bearer {key}\r\nContent-Length: {len(b)}\r\n\r\n'.encode()+b)
     resp=http.client.HTTPResponse(s);resp.begin()
     if resp.status==503:time.sleep(.5);continue
     raw=resp.read()
     assert resp.status==200 and len(raw.splitlines())==1,raw[:200]
     a=json.loads(raw)['choices'][0]['message']['content'].strip()
     print(q,a,round(time.monotonic()-t,2),flush=True)
     messages.append(dict(role='assistant',content=a))
     if i:assert '42' in a
     break
   else:raise TimeoutError
 finally:
  proc.terminate();proc.wait()
