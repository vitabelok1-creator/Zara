package ru.zara.local;

import java.io.*;
import java.util.function.Consumer;
import org.json.*;

final class Stream {
  static String line(InputStream in) throws IOException {
    ByteArrayOutputStream b = new ByteArrayOutputStream();
    for (int n = 0; n < 65536; n++) {
      int ch = in.read();
      if (ch < 0) {
        if (n == 0) return null;
        throw new EOFException();
      }
      if (ch == '\n') return b.toString("UTF-8");
      if (ch != '\r') b.write(ch);
    }
    throw new IOException("Слишком длинная строка");
  }

  static class Chunks extends InputStream {
    final InputStream source;
    int remaining;
    boolean end;

    Chunks(InputStream in) {
      source = in;
    }

    public int read() throws IOException {
      if (end) return -1;
      if (remaining == 0) {
        String size = line(source);
        if (size == null) throw new EOFException();
        try {
          remaining = Integer.parseInt(size.split(";", 2)[0].trim(), 16);
        } catch (NumberFormatException e) {
          throw new IOException(e);
        }
        if (remaining < 0) throw new IOException();
        if (remaining == 0) {
          end = true;
          return -1;
        }
      }
      int ch = source.read();
      if (ch < 0) throw new EOFException();
      if (--remaining == 0 && !"".equals(line(source))) throw new IOException();
      return ch;
    }
  }

  static String read(InputStream raw, Consumer<String> update) throws Exception {
    InputStream in = new BufferedInputStream(raw);
    String status = line(in);
    if (status != null && status.contains(" 503 ")) return null;
    if (status == null || !status.contains(" 200 ")) throw new IOException("Движок не ответил");
    boolean chunked = false;
    String h;
    while ((h = line(in)) != null && !h.isEmpty()) {
      if (h.toLowerCase(java.util.Locale.ROOT).startsWith("transfer-encoding:")
          && h.toLowerCase(java.util.Locale.ROOT).contains("chunked")) chunked = true;
    }
    if (chunked) in = new Chunks(in);
    StringBuilder text = new StringBuilder();
    boolean complete = false;
    while ((h = line(in)) != null) {
      if (!h.startsWith("data:")) continue;
      String data = h.substring(5).trim();
      if (data.equals("[DONE]")) {
        complete = true;
        break;
      }
      JSONObject event = new JSONObject(data);
      if (event.has("error")) throw new IOException();
      JSONObject choice = event.getJSONArray("choices").optJSONObject(0);
      if (choice == null) continue;
      JSONObject delta = choice.optJSONObject("delta");
      if (delta != null && !delta.isNull("content")) {
        text.append(delta.getString("content"));
        if (update != null) update.accept(text.toString());
      }
      if ("length".equals(choice.optString("finish_reason"))) text.append("…");
    }
    if (!complete || text.toString().trim().isEmpty()) throw new IOException("Неполный ответ");
    return text.toString().trim();
  }
}
