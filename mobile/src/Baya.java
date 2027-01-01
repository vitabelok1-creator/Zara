package ru.zara.local;

import android.content.Context;
import android.media.*;
import android.os.SystemClock;
import android.util.Log;
import java.io.*;
import java.util.concurrent.*;
import org.pytorch.*;

final class Baya {
  static final String TAG = "ZaraVoice";
  static final ExecutorService worker = Executors.newSingleThreadExecutor();
  static final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor();
  static final Object gate = new Object();
  static Job active;
  static volatile org.pytorch.Module model;

  static long now() {
    return SystemClock.elapsedRealtime();
  }

  static void log(String msg) {
    Log.i(TAG, msg);
  }

  static void stop() {
    synchronized (gate) {
      if (active != null) {
        active.end("cancelled");
        active = null;
      }
    }
  }

  static void play(Context c, String text, String id, float pace, boolean manual) {
    Job job = new Job(c, text, id, pace, manual);
    synchronized (gate) {
      active = job;
    }
    job.guard =
        timer.schedule(
            () -> {
              synchronized (gate) {
                if (job.valid() && !job.accepted) {
                  job.end("timeout");
                  active = null;
                  Speech.failed(id);
                }
              }
            },
            job.limit,
            TimeUnit.MILLISECONDS);
    worker.execute(job);
  }

  static final class Job implements Runnable {
    final Context c;
    final String text, id;
    final float pace;
    final long start = now(), limit;
    volatile boolean ended, accepted;
    volatile String stage = "queue";
    ScheduledFuture<?> guard;

    Job(Context c, String text, String id, float pace, boolean manual) {
      this.c = c;
      this.text = text;
      this.id = id;
      this.pace = pace;
      limit = manual ? (model == null ? 25000 : 12000) : (model == null ? 10000 : 5000);
    }

    boolean valid() {
      return !ended && id.equals(Speech.speaking);
    }

    void end(String reason) {
      ended = true;
      log(reason + " stage=" + stage + " ms=" + (now() - start));
    }

    public void run() {
      AudioTrack track = null;
      boolean done = false;
      try {
        if (!valid()) return;
        stage = "normalize";
        String s = Russian.normalize(text);
        if (s.isEmpty()) throw new IOException("empty");
        stage = "load";
        if (model == null) {
          if (!VoicePack.installed(c)) throw new IOException("missing");
          org.pytorch.LitePyTorchAndroid.setNumThreads(3);
          model = LiteModuleLoader.load(VoicePack.model(c).getAbsolutePath());
          log("Loaded ms=" + (now() - start));
        }
        if (!valid()) return;
        int hz = 24000, mono = AudioFormat.CHANNEL_OUT_MONO, pcm = AudioFormat.ENCODING_PCM_16BIT;
        int total = 0;
        for (String part : Russian.parts(s)) {
          if (!valid()) return;
          stage = "synthesis";
          long[] ids = Russian.tokens(part);
          long t = now();
          float[] samples =
              model
                  .forward(IValue.from(Tensor.fromBlob(ids, new long[] {1, ids.length})))
                  .toTensor()
                  .getDataAsFloatArray();
          log("Synth ms=" + (now() - t) + " samples=" + samples.length);
          if (!valid()) return;
          if (samples.length == 0) throw new IOException("empty samples");
          stage = "track";
          if (track == null) {
            int min = AudioTrack.getMinBufferSize(hz, mono, pcm);
            if (min <= 0) throw new IOException("bad buffer");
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
            if (track.getState() != AudioTrack.STATE_INITIALIZED) throw new IOException("init");
            if (pace != 1f)
              track.setPlaybackParams(
                  new PlaybackParams().allowDefaults().setSpeed(pace).setPitch(1f));
          }
          stage = "pcm";
          int offset = 0;
          long progress = now();
          short[] block = new short[2048];
          while (offset < samples.length) {
            int size = Math.min(block.length, samples.length - offset);
            for (int j = 0; j < size; j++)
              block[j] =
                  (short) Math.round(Math.max(-1f, Math.min(1f, samples[offset + j])) * 32767f);
            int n;
            synchronized (gate) {
              if (!valid()) return;
              if (!accepted && now() - start >= limit) {
                end("timeout");
                active = null;
                Speech.failed(id);
                return;
              }
              n = track.write(block, 0, size, AudioTrack.WRITE_NON_BLOCKING);
              if (n < 0) throw new IOException("write");
              if (n > 0 && !accepted) {
                track.play();
                accepted = true;
                guard.cancel(false);
                Speech.started(id);
                log("First PCM submitted bytes=" + n * 2 + " ms=" + (now() - start));
              }
            }
            if (n == 0) {
              if (now() - progress > 5000) throw new IOException("stall");
              SystemClock.sleep(6);
              continue;
            }
            progress = now();
            offset += n;
            total += n;
          }
        }
        if (track == null) throw new IOException("no audio");
        stage = "drain";
        long until = now() + 4000;
        while (valid() && track.getPlaybackHeadPosition() < total && now() < until)
          SystemClock.sleep(12);
        if (!valid()) return;
        int head = track.getPlaybackHeadPosition();
        log("Playback frames=" + head + " expected=" + total);
        if (head < total) throw new IOException("drain");
        done = true;
      } catch (Exception | LinkageError e) {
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
        synchronized (gate) {
          if (active == this && valid()) {
            active = null;
            if (done) Speech.finish(id);
            else Speech.failed(id);
          }
        }
      }
    }
  }
}
