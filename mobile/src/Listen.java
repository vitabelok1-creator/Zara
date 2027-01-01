package ru.zara.local;

import android.app.*;
import android.content.*;
import android.media.*;
import android.os.*;
import java.io.*;
import java.util.zip.*;
import org.json.*;
import org.vosk.*;

public class Listen extends Service {
  static volatile Listen live;
  static volatile String status = "";
  static volatile boolean mute;
  static volatile String pending;
  static volatile long pendingTime;

  void deliver(String q) {
    Main target = Main.active;
    if (stop || target == null) return;
    long stamp = SystemClock.elapsedRealtime();
    new Handler(Looper.getMainLooper())
        .post(
            () -> {
              if (target != Main.active || Chat.busy || stop) return;
              pendingTime = stamp;
              pending = q;
            });
  }

  volatile boolean stop, once;

  Handler ui = new Handler(Looper.getMainLooper());
  static Model model;

  public IBinder onBind(Intent i) {
    return null;
  }

  public int onStartCommand(Intent i, int flags, int id) {
    if ("stop".equals(i.getAction())) {
      stop = true;
      Speech.stop();
      stopSelf();
      return START_NOT_STICKY;
    }
    if (live == this) {
      armed = System.currentTimeMillis() + 10000;
      return START_NOT_STICKY;
    }
    Speech.init(this);
    live = this;
    once = i.getBooleanExtra("once", false);
    if (!once && !canNotify(this)) {
      stopSelf();
      return START_NOT_STICKY;
    }
    try {
      startForeground(
          1, Fetch.note(this, once ? "Зара слушает" : "Зара работает в фоновом режиме"));
    } catch (SecurityException denied) {
      stopSelf();
      return START_NOT_STICKY;
    }
    ui.post(visibleCheck);
    show("Подготовка голоса…");
    new Thread(
            () -> {
              try {
                record();
                if (live == this) status = "";
              } catch (Throwable e) {
                if (live == this)
                  status = "Не удалось включить голос • " + e.getClass().getSimpleName();
              } finally {
                ui.post(
                    () -> {
                      if (live == this) stopSelf();
                    });
              }
            })
        .start();
    return START_NOT_STICKY;
  }

  void show(String t) {
    if (!stop) status = t;
  }

  static boolean canNotify(Context context) {
    NotificationManager manager = context.getSystemService(NotificationManager.class);
    NotificationChannel channel = manager.getNotificationChannel("voice");
    return manager.areNotificationsEnabled()
        && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
  }

  private final Runnable visibleCheck =
      new Runnable() {
        @Override
        public void run() {
          if (stop || live != Listen.this) return;
          if (!once && !canNotify(Listen.this)) {
            stop = true;
            stopSelf();
            return;
          }
          ui.postDelayed(this, 1500);
        }
      };

  public void onDestroy() {
    stop = true;
    if (!once && live == this) Speech.stop();
    if (live == this) {
      live = null;
      if (!status.startsWith("Не удалось")) status = "";
    }
    ui.removeCallbacks(visibleCheck);
    super.onDestroy();
  }

  static synchronized Model load(Context c) throws Exception {
    if (model != null) return model;
    File dir = new File(c.getFilesDir(), "vosk-model-small-ru-0.22"), done = new File(dir, "ready");
    if (!done.exists()) {
      try (ZipInputStream z = new ZipInputStream(c.getAssets().open("ru.zip"))) {
        byte[] b = new byte[65536];
        ZipEntry e;
        while ((e = z.getNextEntry()) != null) {
          if (e.isDirectory()) continue;
          File f = new File(c.getFilesDir(), e.getName());
          if (!f.getCanonicalPath().startsWith(dir.getCanonicalPath() + "/"))
            throw new IOException();
          f.getParentFile().mkdirs();
          try (FileOutputStream o = new FileOutputStream(f)) {
            int n;
            while ((n = z.read(b)) > 0) o.write(b, 0, n);
          }
        }
      }
      done.createNewFile();
    }
    return model = new Model(dir.getPath());
  }

  volatile long armed;
  volatile boolean manual;

  void manual() {
    manual = true;
    armed = System.currentTimeMillis() + 12000;
    show("Слушаю…");
  }

  void record() throws Exception {
    try (Recognizer rec = new Recognizer(load(this), 16000f);
        Recognizer wake = new Recognizer(model, 16000f, "[\"зара\",\"[unk]\"]")) {
      if (stop) return;
      wake.setWords(true);
      AudioRecord a =
          new AudioRecord(
              MediaRecorder.AudioSource.VOICE_RECOGNITION,
              16000,
              16,
              2,
              Math.max(16384, AudioRecord.getMinBufferSize(16000, 16, 2)));
      try {
        if (a.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException();
        a.startRecording();
        if (a.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException();
        short[] b = new short[1600];
        long end = System.currentTimeMillis() + 18000;
        show(once ? "Слушаю…" : "Скажите «Зара»");
        while (!stop) {
          int n = a.read(b, 0, b.length);
          if (stop) return;
          if (n <= 0) throw new IOException();
          long now = System.currentTimeMillis();
          if (once && now > end) return;
          if (getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
          if (mute) {
            rec.reset();
            wake.reset();
            continue;
          }
          if (armed > 0 && now > armed) {
            armed = 0;
            manual = false;
            show("Скажите «Зара»");
          }
          boolean complete = rec.acceptWaveForm(b, n);
          if (!once && armed == 0 && wake.acceptWaveForm(b, n)) {
            JSONObject result = new JSONObject(wake.getResult());
            JSONArray words = result.optJSONArray("result");
            double confidence =
                words != null && words.optJSONObject(0) != null
                    ? words.optJSONObject(0).optDouble("conf", 0)
                    : 0;
            if (Commands.activate(result.optString("text", ""), confidence)) {
              if (complete) {
                String full = Commands.wake(new JSONObject(rec.getResult()).optString("text", ""));
                if (full != null && !full.isEmpty()) {
                  wake.reset();
                  ui.post(() -> ask(full));
                  continue;
                }
              }
              armed = now + 12000;
              show("Слушаю…");
              rec.reset();
              wake.reset();
              getSystemService(AudioManager.class).playSoundEffect(0);
              continue;
            }
          }
          if (!complete) continue;
          String t = new JSONObject(rec.getResult()).optString("text", "").trim();
          if (t.isEmpty() || (!once && armed == 0)) continue;
          String q = Commands.wake(t);
          if (q == null) {
            if (!once && armed == 0) continue;
            q = t;
          }
          if (q.isEmpty()) {
            armed = now + 12000;
            show("Слушаю…");
            getSystemService(AudioManager.class).playSoundEffect(0);
            continue;
          }
          armed = 0;
          wake.reset();
          if (once) {
            deliver(q);
            return;
          }
          if (manual) {
            manual = false;
            deliver(q);
            show("Скажите «Зара»");
            continue;
          }
          final String question = q;
          ui.post(() -> ask(question));
        }
      } finally {
        a.release();
      }
    }
  }

  void ask(String q) {
    if (stop || Chat.busy || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())
      return;
    long ticket = Speech.begin(true);
    String fast = Chat.quick(this, q);
    if (fast == null && !Fetch.model(this).exists()) {
      show("Нужна модель");
      Speech.answer(this, ticket, "Сначала скачайте модель в настройках", -1);
      return;
    }
    Brain.cancel = false;
    Chat.busy = true;
    show("Зара думает…");
    JSONArray a = Chat.read(this).put(Chat.msg("user", q));
    new Thread(
            () -> {
              try {
                String answer =
                    fast == null
                        ? Brain.answer(
                            this,
                            a,
                            value ->
                                ui.post(
                                    () -> {
                                      if (!stop
                                          && !getSystemService(android.app.KeyguardManager.class)
                                              .isKeyguardLocked())
                                        Speech.update(ticket, value, a.length(), false);
                                    }))
                        : fast;
                ui.post(
                    () -> {
                      Chat.busy = false;
                      Chat.store(this, a.put(Chat.msg("assistant", answer)));
                      if (Main.active != null) Main.active.refresh();
                      if (!stop) {
                        show("Скажите «Зара»");
                        if (!getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())
                          Speech.answer(this, ticket, answer, a.length() - 1);
                      }
                    });
              } catch (Exception e) {
                Brain.close();
                ui.post(
                    () -> {
                      Chat.busy = false;
                      Speech.cancel(ticket);
                      if (!stop) show("Повторите вопрос");
                    });
              }
            })
        .start();
  }
}
