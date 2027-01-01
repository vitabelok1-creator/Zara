package ru.zara.local;

import android.app.*;
import android.content.*;
import android.os.*;
import java.io.*;
import java.net.*;
import java.security.*;

public class Fetch extends Service {
  static final long SIZE = 2740937888L;
  static final String HASH = "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4";
  static final String URL_MODEL =
      "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/main/Qwen3.5-4B-Q4_K_M.gguf";
  static volatile String status = "";
  static volatile boolean running;
  volatile boolean stop;
  volatile HttpURLConnection connection;

  static File model(Context c) {
    return new File(c.getFilesDir(), "4b.gguf");
  }

  static Notification note(Service s, String text) {
    NotificationManager n = s.getSystemService(NotificationManager.class);
    boolean voice = s instanceof Listen;
    String channel = voice ? "voice" : "local";
    n.createNotificationChannel(
        new NotificationChannel(
            channel,
            voice ? "Микрофон Зары" : "Загрузка модели",
            NotificationManager.IMPORTANCE_LOW));
    Notification.Builder builder = new Notification.Builder(s, channel);
    if (voice && Build.VERSION.SDK_INT >= 31)
      builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
    if (voice)
      builder.setDeleteIntent(
          PendingIntent.getService(
              s, 3, new Intent(s, Listen.class).setAction("stop"), PendingIntent.FLAG_IMMUTABLE));
    return builder
        .setSmallIcon(s.getApplicationInfo().icon)
        .setContentTitle(text)
        .setContentIntent(
            PendingIntent.getActivity(
                s, 0, new Intent(s, Main.class), PendingIntent.FLAG_IMMUTABLE))
        .setOngoing(true)
        .addAction(
            0,
            s instanceof Fetch ? "Пауза" : "Выключить",
            PendingIntent.getService(
                s, 1, new Intent(s, s.getClass()).setAction("stop"), PendingIntent.FLAG_IMMUTABLE))
        .build();
  }

  public IBinder onBind(Intent i) {
    return null;
  }

  public int onStartCommand(Intent i, int flags, int id) {
    if ("stop".equals(i.getAction())) {
      stop = true;
      status = "Пауза";
      HttpURLConnection old = connection;
      if (old != null) new Thread(old::disconnect).start();
      if (!running) stopSelf();
    } else if (!running) {
      running = true;
      stop = false;
      status = "Подключаюсь…";
      startForeground(2, note(this, "Загрузка модели"));
      new Thread(
              () -> {
                try {
                  download();
                  status = "Модель готова";
                  Brain.warm(getApplicationContext());
                } catch (Exception e) {
                  status = stop ? "Пауза" : "Загрузка прервана • " + e.getMessage();
                } finally {
                  new Handler(getMainLooper())
                      .post(
                          () -> {
                            running = false;
                            stopSelf();
                          });
                }
              })
          .start();
    }
    return START_NOT_STICKY;
  }

  public void onTimeout(int id, int type) {
    stop = true;
    stopSelf();
  }

  public void onDestroy() {
    stop = true;
    super.onDestroy();
  }

  void download() throws Exception {
    File f = new File(getFilesDir(), "4b.part");
    if (model(this).exists()) return;
    byte[] buf = new byte[262144];
    if (f.length() < SIZE) {
      long pos = f.length();
      if (f.getParentFile().getUsableSpace() < SIZE - pos + 134217728)
        throw new IOException("Недостаточно места");
      for (int attempt = 0; attempt < 4 && !stop; attempt++) {
        try {
          connection = (HttpURLConnection) new URL(URL_MODEL).openConnection();
          Transfer.receive(
              f,
              SIZE,
              connection,
              () -> stop,
              pc -> {
                status = "Загрузка • " + pc + "%";
                getSystemService(NotificationManager.class).notify(2, note(this, status));
              });
          break;
        } catch (IOException e) {
          if (attempt == 3) throw new IOException("Проверьте сеть и продолжите скачивание");
          status = "Повтор соединения • " + (attempt + 1) + "/3";
          for (int k = 0; k < (12 << attempt) && !stop; k++) Thread.sleep(250);
        } finally {
          connection = null;
        }
      }
    }
    if (stop || f.length() < SIZE) throw new IOException("Продолжите загрузку");
    status = "Проверяю модель";
    getSystemService(NotificationManager.class).notify(2, note(this, status));
    MessageDigest d = MessageDigest.getInstance("SHA-256");
    try (InputStream in = new FileInputStream(f)) {
      int n;
      while ((n = in.read(buf)) > 0) {
        if (stop) throw new IOException();
        d.update(buf, 0, n);
      }
    }
    if (!HASH.equals(String.format("%064x", new java.math.BigInteger(1, d.digest())))) {
      f.delete();
      throw new IOException("Ошибка контрольной суммы");
    }
    if (!f.renameTo(model(this))) throw new IOException("Ошибка сохранения");
  }
}
