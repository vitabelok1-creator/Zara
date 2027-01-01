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

  static File model(Context c) {
    return new File(c.getFilesDir(), "4b.gguf");
  }

  static Notification note(Service s, String text) {
    NotificationManager n = s.getSystemService(NotificationManager.class);
    n.createNotificationChannel(
        new NotificationChannel("local", "Зара", NotificationManager.IMPORTANCE_LOW));
    return new Notification.Builder(s, "local")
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
    if ("stop".equals(i.getAction())) stop = true;
    else if (!running) {
      running = true;
      stop = false;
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
      HttpURLConnection c = (HttpURLConnection) new URL(URL_MODEL).openConnection();
      c.setConnectTimeout(20000);
      c.setReadTimeout(20000);
      c.setRequestProperty("Accept-Encoding", "identity");
      if (pos > 0) c.setRequestProperty("Range", "bytes=" + pos + "-");
      int code = c.getResponseCode();
      if (code == 200) pos = 0;
      else if (code != 206
          || !String.valueOf(c.getHeaderField("Content-Range")).startsWith("bytes " + pos + "-"))
        throw new IOException("HTTP " + code);
      try (InputStream in = c.getInputStream();
          FileOutputStream out = new FileOutputStream(f, pos > 0)) {
        int last = -1;
        while (!stop && pos < SIZE) {
          int k = in.read(buf);
          if (k < 0) break;
          out.write(buf, 0, k);
          pos += k;
          int pc = (int) (pos * 100 / SIZE);
          if (last != pc) {
            last = pc;
            status = "Загрузка • " + pc + "%";
            getSystemService(NotificationManager.class).notify(2, note(this, status));
          }
        }
      } finally {
        c.disconnect();
      }
    }
    if (stop || f.length() < SIZE) throw new IOException("Продолжите загрузку");
    status = "Проверяю модель";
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
