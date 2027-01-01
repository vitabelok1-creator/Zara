package ru.zara.local;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.net.*;
import java.io.*;
import java.util.UUID;
import org.json.*;

class Brain {
  static Process server;
  static String key;

  static synchronized void close() {
    if (server != null) server.destroy();
    server = null;
  }

  static final java.util.concurrent.ScheduledExecutorService idle =
      java.util.concurrent.Executors.newSingleThreadScheduledExecutor();
  static java.util.concurrent.ScheduledFuture<?> timer;

  static synchronized void schedule() {
    if (timer != null) timer.cancel(false);
    timer = idle.schedule(Brain::close, 5, java.util.concurrent.TimeUnit.MINUTES);
  }

  static void warm(Context c) {
    if (Fetch.model(c).exists())
      new Thread(
              () -> {
                try {
                  ensure(c);
                } catch (Exception ignored) {
                }
              })
          .start();
  }

  static synchronized File ensure(Context c) throws Exception {
    schedule();
    File sock = new File(c.getFilesDir(), "z.sock");
    if (server == null || !server.isAlive()) {
      key = UUID.randomUUID().toString();
      sock.delete();
      server =
          new ProcessBuilder(
                  c.getApplicationInfo().nativeLibraryDir + "/libllama_server.so",
                  "-m",
                  Fetch.model(c).getPath(),
                  "--host",
                  sock.getPath(),
                  "-c",
                  "4096",
                  "-t",
                  "4",
                  "-np",
                  "1",
                  "--cache-ram",
                  "256",
                  "--api-key",
                  key,
                  "--no-webui",
                  "--reasoning-budget",
                  "0")
              .redirectErrorStream(true)
              .redirectOutput(new File("/dev/null"))
              .start();
    }
    return sock;
  }

  static synchronized String answer(Context c, JSONArray history) throws Exception {
    File sock = ensure(c);
    JSONArray msgs =
        new JSONArray()
            .put(
                new JSONObject()
                    .put("role", "system")
                    .put(
                        "content",
                        "Ты Зара, русскоязычная помощница. Отвечай естественно, точно и кратко"
                            + " по-русски. Не выдумывай факты и действия. Управление телефоном"
                            + " доступно только на вкладке Управление."));
    int start = history.length(), budget = 3300;
    while (start > 0
        && (budget -= history.getJSONObject(start - 1).getString("content").length() + 40) >= 0)
      start--;
    if (start % 2 == 1) start++;
    for (int j = start; j < history.length(); j++) msgs.put(history.get(j));
    byte[] body =
        new JSONObject()
            .put("messages", msgs)
            .put("max_tokens", 480)
            .put("temperature", 0.55)
            .put("chat_template_kwargs", new JSONObject().put("enable_thinking", false))
            .toString()
            .getBytes(UTF_8);
    for (int attempts = 0; attempts < 180; attempts++) {
      if (!server.isAlive()) throw new IOException("Движок остановился");
      try (LocalSocket s = new LocalSocket()) {
        try {
          s.connect(
              new LocalSocketAddress(sock.getPath(), LocalSocketAddress.Namespace.FILESYSTEM));
        } catch (IOException e) {
          Thread.sleep(500);
          continue;
        }
        s.setSoTimeout(180000);
        OutputStream o = s.getOutputStream();
        o.write(
            ("POST /v1/chat/completions HTTP/1.1\r\n"
                 + "Host: localhost\r\n"
                 + "Connection: close\r\n"
                 + "Content-Type: application/json\r\n"
                 + "Authorization: Bearer "
                    + key
                    + "\r\nContent-Length: "
                    + body.length
                    + "\r\n\r\n")
                .getBytes(UTF_8));
        o.write(body);
        BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), UTF_8));
        String line = r.readLine();
        if (line != null && line.contains(" 503 ")) {
          Thread.sleep(500);
          continue;
        }
        if (line == null || !line.contains(" 200 ")) throw new IOException("Ошибка ответа");
        StringBuilder b = new StringBuilder();
        while ((line = r.readLine()) != null)
          if (line.startsWith("{")) {
            b.append(line);
            break;
          }
        String a =
            new JSONObject(b.toString())
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .replaceAll("(?s)<think>.*?</think>", "")
                .trim();
        if (a.isEmpty()) throw new IOException("Пустой ответ");
        return a;
      }
    }
    throw new IOException("Долгий запуск");
  }
}
