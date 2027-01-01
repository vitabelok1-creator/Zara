package ru.zara.local;

import android.content.*;
import android.net.Uri;
import java.io.*;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;

final class VoicePack {
  static final long SIZE = 91896307L;
  static final String HASH = "84a08a704dfcdab21d4b6b7509c6914b67a098cb59038124fd45469c5cff14b3";
  static final AtomicBoolean importing = new AtomicBoolean();
  static volatile String status = "";

  static File model(Context c) {
    return new File(c.getFilesDir(), "baya-v1.ptl");
  }

  static boolean installed(Context c) {
    return c != null && model(c).length() == SIZE;
  }

  static void choose(Main a) {
    if (importing.get()) {
      a.toast(status);
      return;
    }
    new android.app.AlertDialog.Builder(a)
        .setTitle("Бая · 91,9 МБ")
        .setMessage(
            "Выберите загруженный Baya-voice-v1.zip. Синтез выполняется на телефоне.\n\n"
                + "Silero Team, v5_6_ru. Выделено звуковое ядро, закреплены Бая и 24 кГц. Отдельный"
                + " ресурс CC BY-NC-SA 4.0. Только некоммерческое использование с указанием"
                + " авторства и сохранением лицензии. Условия внутри архива.")
        .setNegativeButton("Отмена", null)
        .setPositiveButton(
            "Выбрать ZIP",
            (d, i) -> {
              try {
                a.startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"),
                    91);
              } catch (ActivityNotFoundException e) {
                a.toast("Нет приложения для выбора файла");
              }
            })
        .show();
  }

  static void install(Main a, Uri uri) {
    if (uri == null || !importing.compareAndSet(false, true)) return;
    Speech.stop();
    Context c = a.getApplicationContext();
    status = "Проверяю файл Баи…";
    a.toast(status);
    new Thread(
            () -> {
              File partial = new File(c.getFilesDir(), "baya-v1.part");
              boolean ok = false;
              try (InputStream raw = c.getContentResolver().openInputStream(uri);
                  ZipInputStream zip = new ZipInputStream(new BufferedInputStream(raw, 65536))) {
                ZipEntry entry = zip.getNextEntry();
                if (entry == null
                    || !"Baya.ptl".equals(entry.getName())
                    || entry.getSize() != SIZE
                    || entry.getMethod() != ZipEntry.STORED) throw new IOException();
                copy(zip, partial);
                if (!partial.renameTo(model(c))) throw new IOException();
                ok = true;
              } catch (Exception e) {
                android.util.Log.w("ZaraVoice", "Import failed " + e.getClass().getSimpleName());
              }
              status =
                  ok
                      ? "Бая готова · работает без сети"
                      : "Проверьте архив и место на телефоне. Выберите файл повторно.";
              if (ok) c.getSharedPreferences("local", 0).edit().putBoolean("baya", true).apply();
              importing.set(false);
              a.runOnUiThread(
                  () -> {
                    Main screen = Main.active;
                    if (screen != null) {
                      screen.toast(status);
                      if (screen.page == 2) {
                        screen.voicePage = true;
                        screen.page(2);
                      }
                    }
                  });
            },
            "VoiceImport")
        .start();
  }

  static void copy(InputStream in, File file) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    byte[] buf = new byte[65536];
    long pos = 0;
    try (RandomAccessFile out = new RandomAccessFile(file, "rw")) {
      long prior = out.length();
      while (pos < SIZE) {
        int n = in.read(buf, 0, (int) Math.min(buf.length, SIZE - pos));
        if (n <= 0) throw new EOFException();
        digest.update(buf, 0, n);
        if (pos + n > prior) {
          out.seek(pos);
          out.write(buf, 0, n);
        }
        pos += n;
        status = "Подключаю Баю · " + pos * 100 / SIZE + " %";
      }
      if (in.read() != -1) throw new IOException();
      out.setLength(SIZE);
      out.getFD().sync();
    }
    if (!HASH.equals(hex(digest.digest()))) {
      file.delete();
      throw new IOException();
    }
    digest.reset();
    try (FileInputStream stored = new FileInputStream(file)) {
      for (int n; (n = stored.read(buf)) != -1; ) digest.update(buf, 0, n);
    }
    if (!HASH.equals(hex(digest.digest()))) {
      file.delete();
      throw new IOException();
    }
  }

  static String hex(byte[] b) {
    StringBuilder h = new StringBuilder();
    for (byte v : b) h.append(String.format(java.util.Locale.ROOT, "%02x", v & 255));
    return h.toString();
  }
}
