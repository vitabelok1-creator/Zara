package ru.zara.local;

import java.io.*;
import java.net.*;
import java.util.function.*;

class Transfer {
  static long offset(int code, String range, long requested, long total) throws IOException {
    if (code == 200) return 0;
    if (code != 206 || range == null || !range.matches("bytes " + requested + "-[0-9]+/" + total))
      throw new IOException("HTTP " + code);
    long end;
    try {
      end = Long.parseLong(range.substring(range.indexOf('-') + 1, range.indexOf('/')));
    } catch (RuntimeException bad) {
      throw new IOException("Неверный диапазон");
    }
    if (end < requested || end >= total) throw new IOException("Неверный диапазон");
    return requested;
  }

  static void receive(
      File f, long size, HttpURLConnection c, BooleanSupplier cancelled, IntConsumer report)
      throws IOException {
    long pos = f.length();
    c.setConnectTimeout(20000);
    c.setReadTimeout(20000);
    c.setRequestProperty("Accept-Encoding", "identity");
    if (pos > 0) c.setRequestProperty("Range", "bytes=" + pos + "-");
    try {
      pos = offset(c.getResponseCode(), c.getHeaderField("Content-Range"), pos, size);
      long length = c.getContentLengthLong();
      if (length == 0
          || length > size - pos
          || c.getResponseCode() == 200 && length > 0 && length != size)
        throw new IOException("Размер файла изменился");
      if (cancelled.getAsBoolean()) return;
      try (InputStream in = c.getInputStream();
          FileOutputStream out = new FileOutputStream(f, pos > 0)) {
        int last = -1;
        byte[] data = new byte[262144];
        while (!cancelled.getAsBoolean() && pos < size) {
          int n = in.read(data, 0, (int) Math.min(data.length, size - pos));
          if (n < 0) break;
          out.write(data, 0, n);
          pos += n;
          int pc = (int) (pos * 100 / size);
          if (last != pc) {
            report.accept(pc);
            last = pc;
          }
        }
        out.getFD().sync();
      }
      if (pos < size && !cancelled.getAsBoolean()) throw new EOFException("Соединение прервано");
    } finally {
      c.disconnect();
    }
  }
}
