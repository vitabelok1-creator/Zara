package ru.zara.local;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

class StreamTest {
  static byte[] bytes(String s) {
    return s.getBytes(StandardCharsets.UTF_8);
  }

  static void testChunks() throws Exception {
    String event = "data: {\"choices\":[{\"delta\":{\"content\":\"Зара\"}}]}\n\ndata: [DONE]\n\n";
    ByteArrayOutputStream o = new ByteArrayOutputStream();
    o.write(bytes("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n"));
    for (byte b : bytes(event)) {
      o.write(bytes("1\r\n"));
      o.write(b);
      o.write(bytes("\r\n"));
    }
    o.write(bytes("0\r\n\r\n"));
    assert Stream.read(new ByteArrayInputStream(o.toByteArray()), null).equals("Зара");
    assert Stream.read(new ByteArrayInputStream(bytes("HTTP/1.1 503 Busy\r\n")), null) == null;
    try {
      Stream.read(
          new ByteArrayInputStream(bytes("HTTP/1.1 200 OK\r\n\r\n" + event.split("data: ", 3)[1])),
          null);
      throw new AssertionError();
    } catch (IOException expected) {
    }
    System.out.println("UTF-8 framing and incomplete stream passed");
  }

  public static void main(String[] args) throws Exception {
    testChunks();
    if (args.length == 0) return;
    JSONArray messages =
        new JSONArray()
            .put(
                new JSONObject()
                    .put("role", "system")
                    .put(
                        "content",
                        "Ты Зара, русскоязычная помощница. Отвечай естественно, точно и кратко"
                            + " по-русски. Не выдумывай факты и действия. Управление телефоном"
                            + " доступно только на вкладке Управление."));
    for (String q :
        new String[] {
          "Запомни число 37. Ответь только словом хорошо.",
          "Прибавь к моему числу 5. Ответь только числом."
        }) {
      messages.put(new JSONObject().put("role", "user").put("content", q));
      byte[] b =
          bytes(
              new JSONObject()
                  .put("messages", messages)
                  .put("stream", true)
                  .put("max_tokens", 480)
                  .put("temperature", .55)
                  .put("chat_template_kwargs", new JSONObject().put("enable_thinking", false))
                  .toString());
      long t = System.nanoTime();
      boolean[] first = {true};
      String a = null;
      for (int j = 0; j < 90 && a == null; j++) {
        try (Socket s = new Socket("127.0.0.1", 18217)) {
          s.setSoTimeout(90000);
          OutputStream out = s.getOutputStream();
          out.write(
              bytes(
                  "POST /v1/chat/completions HTTP/1.1\r\n"
                      + "Host: localhost\r\n"
                      + "Connection: close\r\n"
                      + "Content-Type: application/json\r\n"
                      + "Authorization: Bearer "
                      + args[0]
                      + "\r\nContent-Length: "
                      + b.length
                      + "\r\n\r\n"));
          out.write(b);
          a =
              Stream.read(
                  s.getInputStream(),
                  value -> {
                    if (first[0] && !value.trim().isEmpty()) {
                      first[0] = false;
                      System.out.println("First token ms " + (System.nanoTime() - t) / 1000000);
                    }
                  });
        } catch (ConnectException retry) {
        }
        if (a == null) Thread.sleep(500);
      }
      assert a != null;
      System.out.println(a + " • ms " + (System.nanoTime() - t) / 1000000);
      if (q.startsWith("Прибавь")) assert a.contains("42");
      messages.put(new JSONObject().put("role", "assistant").put("content", a));
    }
  }
}
