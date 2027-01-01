// Exercise actual Elena.java with the real Linux engine and a deterministic PCM sink.
package ru.zara.local;

import java.io.*;
import java.util.*;

class Context {
  String nativeLibraryDir = System.getProperty("user.dir");

  Context getApplicationInfo() {
    return this;
  }

  File getFilesDir() {
    return new File(".");
  }

  File getCacheDir() {
    return getFilesDir();
  }

  Context getAssets() {
    return this;
  }

  InputStream open(String name) throws IOException {
    return new FileInputStream(name);
  }
}

class Log {
  static List<String> lines = Collections.synchronizedList(new ArrayList<>());

  static void i(String tag, String s) {
    lines.add(s);
    System.out.println(s);
  }

  static void w(String tag, String s) {
    i(tag, s);
  }
}

class SystemClock {
  static long elapsedRealtime() {
    return System.nanoTime() / 1000000;
  }

  static void sleep(int ms) {
    try {
      Thread.sleep(ms);
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }
}

class AudioAttributes {
  static final int USAGE_MEDIA = 1, CONTENT_TYPE_SPEECH = 1;

  static class Builder {
    Builder setUsage(int n) {
      return this;
    }

    Builder setContentType(int n) {
      return this;
    }

    AudioAttributes build() {
      return new AudioAttributes();
    }
  }
}

class AudioFormat {
  static final int CHANNEL_OUT_MONO = 1, ENCODING_PCM_16BIT = 2;

  static class Builder {
    Builder setEncoding(int n) {
      return this;
    }

    Builder setChannelMask(int n) {
      return this;
    }

    Builder setSampleRate(int n) {
      assert n == 24000;
      return this;
    }

    AudioFormat build() {
      return new AudioFormat();
    }
  }
}

class AudioTrack {
  static final int WRITE_NON_BLOCKING = 1, STATE_INITIALIZED = 1;
  static volatile int mode;
  static volatile boolean blocked;
  int bytes = 0;
  boolean played;

  static int getMinBufferSize(int h, int m, int p) {
    return 4096;
  }

  static class Builder {
    Builder setAudioAttributes(AudioAttributes a) {
      return this;
    }

    Builder setAudioFormat(AudioFormat a) {
      return this;
    }

    Builder setBufferSizeInBytes(int n) {
      return this;
    }

    AudioTrack build() {
      return new AudioTrack();
    }
  }

  int getState() {
    return STATE_INITIALIZED;
  }

  void play() {
    assert bytes > 0 && !played;
    played = true;
  }

  int write(byte[] data, int pos, int size, int modeFlag) {
    assert modeFlag == WRITE_NON_BLOCKING;
    if (mode == 1) {
      blocked = true;
      return 0;
    }
    if (mode == 2) return -6;
    int n = Math.min(350, size);
    bytes += n;
    return n;
  }

  int getPlaybackHeadPosition() {
    return bytes / 2;
  }

  void pause() {}

  void flush() {}

  void release() {}
}

class Speech {
  static volatile String speaking = "";
  static int starts, ends, errors;

  static void started(String id) {
    assert id.equals(speaking);
    starts++;
  }

  static void finish(String id) {
    ends++;
  }

  static void failed(String id) {
    errors++;
  }
}

class Playback {
  static void join() throws Exception {
    Elena.worker.submit(() -> {}).get(30, java.util.concurrent.TimeUnit.SECONDS);
  }

  static void play(Context c, String s) {
    Elena.play(c, s, Speech.speaking = UUID.randomUUID().toString(), 0.97f, true);
  }

  public static void main(String[] args) throws Exception {
    try {
      Context c = new Context();
      Elena.prime(c);
      for (int i = 0; Elena.preparing && i < 1000; i++) Thread.sleep(10);
      assert Elena.preview != null;
      play(c, Elena.PREVIEW);
      join();
      assert Speech.starts == 1 && Speech.ends == 1;
      play(c, "Сорок два.");
      join();
      assert Speech.starts == 2 && Speech.ends == 2;
      AudioTrack.mode = 1;
      play(c, Elena.PREVIEW);
      for (int i = 0; !AudioTrack.blocked && i < 300; i++) Thread.sleep(5);
      assert AudioTrack.blocked;
      Elena.stop();
      join();
      assert Speech.starts == 2 && Speech.ends == 2 && Speech.errors == 0;
      AudioTrack.mode = 2;
      play(c, Elena.PREVIEW);
      join();
      assert Speech.starts == 2 && Speech.errors == 1;
      AudioTrack.mode = 0;
      play(c, "Длинная фраза для проверки отмены. Повторять не нужно.");
      for (int i = 0; Elena.active != null && Elena.active.p == null && i < 500; i++)
        Thread.sleep(1);
      Elena.stop();
      join();
      assert Speech.errors == 1 && Speech.starts == 2;
      play(c, "Привет!");
      join();
      assert Speech.starts == 3 && Speech.ends == 3 && Speech.errors == 1;
      System.out.println("Host playback tests OK");
    } finally {
      Elena.worker.shutdownNow();
      Elena.timer.shutdownNow();
    }
  }
}
