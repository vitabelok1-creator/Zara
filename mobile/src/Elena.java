package ru.zara.local;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import java.io.*;
import java.util.concurrent.*;
import java.util.zip.*;

final class Elena {
  static final ExecutorService worker = Executors.newSingleThreadExecutor();
  static volatile Process process;

  static File prepare(Context c) throws IOException {
    File dir = new File(c.getFilesDir(), "elena-v1");
    File ok = new File(dir, "ready");
    if (ok.exists()) return dir;
    try (ZipInputStream zip = new ZipInputStream(c.getAssets().open("elena.zip"))) {
      ZipEntry entry;
      byte[] b = new byte[32768];
      while ((entry = zip.getNextEntry()) != null) {
        if (entry.isDirectory()) continue;
        File f = new File(dir, entry.getName());
        if (!f.getCanonicalPath().startsWith(dir.getCanonicalPath() + "/")) throw new IOException();
        f.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
          int n;
          while ((n = zip.read(b)) > 0) out.write(b, 0, n);
        }
      }
    }
    ok.createNewFile();
    return dir;
  }

  static void stop() {
    Process p = process;
    if (p != null) p.destroy();
  }

  static void play(Context c, String text, String id, float tempo) {
    worker.execute(
        () -> {
          AudioTrack track = null;
          Process p = null;
          boolean done = false;
          long start = SystemClock.elapsedRealtime();
          try {
            File dir = prepare(c);
            if (!id.equals(Speech.speaking)) return;
            p =
                new ProcessBuilder(
                        c.getApplicationInfo().nativeLibraryDir + "/libelena.so",
                        dir.getAbsolutePath(),
                        Float.toString(tempo))
                    .redirectError(new File("/dev/null"))
                    .start();
            process = p;
            if (!id.equals(Speech.speaking)) return;
            try (OutputStream out = p.getOutputStream()) {
              out.write(text.replaceAll("\\s+", " ").getBytes("UTF-8"));
            }
            try (DataInputStream input =
                new DataInputStream(new BufferedInputStream(p.getInputStream()))) {
              int hz = Integer.reverseBytes(input.readInt());
              if (hz != 16000 && hz != 24000) throw new IOException();
              int mono = AudioFormat.CHANNEL_OUT_MONO, pcm = AudioFormat.ENCODING_PCM_16BIT;
              track =
                  new AudioTrack.Builder()
                      .setAudioAttributes(
                          new AudioAttributes.Builder()
                              .setUsage(AudioAttributes.USAGE_MEDIA)
                              .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                              .build())
                      .setAudioFormat(
                          new AudioFormat.Builder()
                              .setEncoding(pcm)
                              .setChannelMask(mono)
                              .setSampleRate(hz)
                              .build())
                      .setBufferSizeInBytes(
                          Math.max(hz / 5, AudioTrack.getMinBufferSize(hz, mono, pcm)))
                      .build();
              byte[] b = new byte[2048];
              int n, total = 0, carry = 0;
              while ((n = input.read(b, carry, b.length - carry)) > 0) {
                n += carry;
                carry = n % 2;
                n -= carry;
                for (int at = 0; at < n; ) {
                  if (!id.equals(Speech.speaking)) return;
                  if (total == 0) {
                    track.play();
                    Speech.started(id);
                  }
                  int wrote = track.write(b, at, n - at, AudioTrack.WRITE_NON_BLOCKING);
                  if (wrote < 0) throw new IOException();
                  if (wrote == 0) {
                    SystemClock.sleep(6);
                    continue;
                  }
                  total += wrote;
                  at += wrote;
                  if (total == wrote)
                    android.util.Log.i(
                        "ZaraVoice",
                        "First PCM submitted ms=" + (SystemClock.elapsedRealtime() - start));
                }
                if (carry != 0) b[0] = b[n];
              }
              if (total == 0 || p.waitFor() != 0) throw new IOException();
              long limit = SystemClock.elapsedRealtime() + 1800;
              while (id.equals(Speech.speaking)
                  && track.getPlaybackHeadPosition() < total / 2
                  && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(12);
              done = true;
            }
          } catch (Exception e) {
            android.util.Log.w(
                "ZaraVoice", "Playback unavailable: " + e.getClass().getSimpleName());
          } finally {
            if (track != null) {
              try {
                track.pause();
                track.flush();
              } catch (Exception ignored) {
              }
              track.release();
            }
            if (p != null) p.destroy();
            process = null;
            if (done) Speech.finish(id);
            else Speech.failed(id);
          }
        });
  }
}
