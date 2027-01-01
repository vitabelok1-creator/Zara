package ru.zara.local;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import android.util.Log;
import java.io.*;
import java.util.concurrent.*;
import java.util.zip.*;

final class Elena {
  static final String PREVIEW = "Привет! Я Зара. Я рядом и готова помочь.";
  static final String TAG = "ZaraVoice";
  static final ExecutorService worker = Executors.newSingleThreadExecutor();
  static final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
  static final Object gate = new Object();
  static volatile Job active;
  static volatile boolean warm;
  static volatile byte[] preview;
  static volatile boolean preparing;

  static long now() {
    return SystemClock.elapsedRealtime();
  }

  static void log(String s) {
    Log.i(TAG, s);
  }

  static synchronized File prepare(Context c) throws IOException {
    File dir = new File(c.getFilesDir(), "elena-v1");
    File ok = new File(dir, "ready");
    if (ok.exists()) return dir;
    long start = now();
    try (ZipInputStream zip =
        new ZipInputStream(new BufferedInputStream(c.getAssets().open("elena.zip")))) {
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
    if (!ok.createNewFile()) throw new IOException();
    log("Unpacked ms=" + (now() - start));
    return dir;
  }

  static Process launch(Context c, File dir, float tempo) throws IOException {
    return new ProcessBuilder(
            c.getApplicationInfo().nativeLibraryDir + "/libelena.so",
            dir.getAbsolutePath(),
            Float.toString(tempo))
        .redirectError(new File("/dev/null"))
        .start();
  }

  static void send(Process p, String text) throws IOException {
    try (OutputStream out = p.getOutputStream()) {
      out.write(text.replaceAll("\\s+", " ").getBytes("UTF-8"));
    }
  }

  // Only the fixed sample is retained. Never cache a user message.
  static synchronized void prime(Context c) {
    if (preparing || preview != null) return;
    preparing = true;
    new Thread(
            () -> {
              long start = now();
              Process proc = null;
              ScheduledFuture<?> timeout = null;
              try {
                File dir = prepare(c);
                File cached = new File(c.getCacheDir(), "elena-preview-v1.pcm");
                if (cached.length() > 4 && cached.length() < 600000) {
                  byte[] data = new byte[(int) cached.length()];
                  try (DataInputStream in = new DataInputStream(new FileInputStream(cached))) {
                    in.readFully(data);
                  }
                  validate(data);
                  preview = data;
                  log("Preview restored");
                  return;
                }
                Process p = launch(c, dir, .97f);
                proc = p;
                timeout = timer.schedule(() -> p.destroyForcibly(), 300, TimeUnit.SECONDS);
                send(p, PREVIEW);
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                try (InputStream in = p.getInputStream()) {
                  byte[] b = new byte[8192];
                  for (int n; (n = in.read(b)) != -1; ) {
                    if (out.size() + n > 600000) throw new IOException();
                    out.write(b, 0, n);
                  }
                }
                if (p.waitFor() != 0) throw new IOException();
                byte[] data = out.toByteArray();
                validate(data);
                preview = data;
                warm = true;
                log("Preview synthesized bytes=" + data.length + " ms=" + (now() - start));
                File tmp = new File(c.getCacheDir(), "elena-preview-v1.tmp");
                try (FileOutputStream f = new FileOutputStream(tmp)) {
                  f.write(data);
                }
                if (!tmp.renameTo(cached)) log("Preview cache unavailable");
              } catch (Exception e) {
                log("Preview prepare error=" + e.getClass().getSimpleName());
              } finally {
                if (timeout != null) timeout.cancel(false);
                if (proc != null) proc.destroy();
                preparing = false;
              }
            },
            "ElenaPrepare")
        .start();
  }

  static void validate(byte[] data) throws IOException {
    int hz = Integer.reverseBytes(new DataInputStream(new ByteArrayInputStream(data)).readInt());
    if ((hz != 24000 && hz != 16000) || data.length < 2048 || data.length % 2 != 0)
      throw new IOException();
  }

  static void stop() {
    synchronized (gate) {
      Job old = active;
      active = null;
      if (old != null) old.abort("cancelled");
    }
  }

  static void play(Context c, String text, String id, float tempo, boolean manual) {
    Job j = new Job(c, text, id, tempo, manual);
    synchronized (gate) {
      active = j;
    }
    j.guard =
        timer.schedule(
            () -> {
              synchronized (gate) {
                if (j.valid() && !j.accepted) {
                  j.abort("start_timeout");
                  Speech.failed(id);
                }
              }
            },
            j.startLimit,
            TimeUnit.MILLISECONDS);
    worker.execute(j);
  }

  static final class Job implements Runnable {
    final Context c;
    final String text, id;
    final float tempo;
    final long start = now(), startLimit;
    volatile Process p;
    volatile String reason = "";
    volatile boolean accepted;
    ScheduledFuture<?> guard;
    volatile String stage = "queued";

    Job(Context c, String text, String id, float tempo, boolean manual) {
      this.c = c;
      this.text = text;
      this.id = id;
      this.tempo = tempo;
      startLimit = manual ? (warm ? 12000 : 20000) : (warm ? 5000 : 9000);
    }

    boolean valid() {
      return active == this && reason.isEmpty() && id.equals(Speech.speaking);
    }

    void abort(String why) {
      if (!reason.isEmpty()) return;
      reason = why;
      log(why + " stage=" + stage + " ms=" + (now() - start));
      Process old = p;
      if (old != null) timer.execute(() -> old.destroyForcibly());
    }

    public void run() {
      AudioTrack track = null;
      boolean done = false;
      try {
        if (!valid()) return;
        byte[] sample = PREVIEW.equals(text) && Math.round(tempo * 100) == 97 ? preview : null;
        InputStream raw;
        if (sample != null) {
          raw = new ByteArrayInputStream(sample);
          log("Preview source=device");
        } else {
          stage = "unpack";
          File dir = prepare(c);
          if (!valid()) return;
          stage = "process";
          p = launch(c, dir, tempo);
          if (!valid()) return;
          send(p, text);
          raw = p.getInputStream();
        }
        stage = "header";
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(raw))) {
          int hz = Integer.reverseBytes(input.readInt());
          if (hz != 16000 && hz != 24000) throw new IOException("rate");
          if (!valid()) return;
          stage = "track";
          int mono = AudioFormat.CHANNEL_OUT_MONO, pcm = AudioFormat.ENCODING_PCM_16BIT;
          int min = AudioTrack.getMinBufferSize(hz, mono, pcm);
          if (min <= 0) throw new IOException("buffer");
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
                  .setBufferSizeInBytes(Math.max(hz / 5, min))
                  .build();
          if (track.getState() != AudioTrack.STATE_INITIALIZED) throw new IOException("track");
          byte[] b = new byte[4096];
          int n, total = 0, carry = 0;
          long progress = now();
          stage = "pcm";
          while (valid() && (n = input.read(b, carry, b.length - carry)) > 0) {
            n += carry;
            carry = n % 2;
            n -= carry;
            for (int at = 0; at < n; ) {
              int wrote;
              synchronized (gate) {
                if (!valid()) return;
                if (!accepted && now() - start >= startLimit) {
                  abort("start_timeout");
                  Speech.failed(id);
                  return;
                }
                wrote = track.write(b, at, n - at, AudioTrack.WRITE_NON_BLOCKING);
                if (wrote < 0) throw new IOException("write");
                if (wrote > 0 && !accepted) {
                  track.play();
                  accepted = true;
                  guard.cancel(false);
                  if (sample == null) warm = true;
                  Speech.started(id);
                  log("First PCM submitted bytes=" + wrote + " ms=" + (now() - start));
                }
              }
              if (wrote == 0) {
                if (now() - progress > 5000) throw new IOException("stall");
                SystemClock.sleep(6);
                continue;
              }
              progress = now();
              total += wrote;
              at += wrote;
            }
            if (carry != 0) b[0] = b[n];
          }
          if (!valid()) return;
          if (total == 0 || carry != 0 || (p != null && p.waitFor() != 0))
            throw new IOException("incomplete");
          stage = "drain";
          long limit = now() + 3500;
          while (valid() && track.getPlaybackHeadPosition() < total / 2 && now() < limit)
            SystemClock.sleep(12);
          if (!valid()) return;
          int head = track.getPlaybackHeadPosition();
          log("Playback frames=" + head + " expected=" + total / 2);
          if (head < total / 2) throw new IOException("drain");
          done = true;
        }
      } catch (Exception e) {
        if (valid()) Log.w(TAG, "error stage=" + stage + " type=" + e.getClass().getSimpleName());
      } finally {
        guard.cancel(false);
        if (track != null) {
          try {
            track.pause();
            track.flush();
          } catch (RuntimeException ignored) {
          }
          track.release();
        }
        if (p != null) p.destroy();
        synchronized (gate) {
          if (valid()) {
            active = null;
            if (done) Speech.finish(id);
            else Speech.failed(id);
          }
        }
      }
    }
  }
}
