package ru.zara.local;

import java.io.*;
import java.net.*;
import java.nio.file.*;

class TransferTest {
  static class Reply extends HttpURLConnection {
    int code;
    String range, data;

    Reply(int code, String range, String data) throws Exception {
      super(new URL("https://example.invalid"));
      this.code = code;
      this.range = range;
      this.data = data;
    }

    public int getResponseCode() {
      return code;
    }

    public long getContentLengthLong() {
      return data.length();
    }

    public String getHeaderField(String x) {
      return range;
    }

    public InputStream getInputStream() {
      return new ByteArrayInputStream(data.getBytes());
    }

    public void connect() {}

    public void disconnect() {}

    public boolean usingProxy() {
      return false;
    }
  }

  public static void main(String[] args) throws Exception {
    File f = File.createTempFile("zara", "part");
    f.deleteOnExit();
    Files.write(f.toPath(), "abc".getBytes());
    for (Reply bad :
        new Reply[] {
          new Reply(206, "bytes 0-2/6", "def"),
          new Reply(200, null, "err"),
          new Reply(403, null, ""),
          new Reply(206, "bytes 3-5/8", "def")
        }) {
      try {
        Transfer.receive(f, 6, bad, () -> false, x -> {});
        throw new AssertionError();
      } catch (IOException ok) {
      }
      assert f.length() == 3;
    }
    Reply good = new Reply(206, "bytes 3-5/6", "def");
    Transfer.receive(f, 6, good, () -> false, x -> {});
    assert "bytes=3-".equals(good.getRequestProperty("Range"));
    assert new String(Files.readAllBytes(f.toPath())).equals("abcdef");
    Transfer.receive(f, 6, new Reply(200, null, "123456"), () -> true, x -> {});
    assert new String(Files.readAllBytes(f.toPath())).equals("abcdef");
    Transfer.receive(f, 6, new Reply(200, null, "123456"), () -> false, x -> {});
    assert new String(Files.readAllBytes(f.toPath())).equals("123456");
    System.out.println("8 download assertions passed");
  }
}
