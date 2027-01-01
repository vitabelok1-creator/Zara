package ru.zara.local;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.pytorch.*;

public final class Probe extends Instrumentation {
  static void log(String s) {
    Log.i("ZaraBench", s);
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    start();
  }

  static View find(View v, String name) {
    if (v instanceof TextView && ((TextView) v).getText().toString().contains(name)) return v;
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        View r = find(g.getChildAt(i), name);
        if (r != null) return r;
      }
    }
    return null;
  }

  static void click(Main a, String name) {
    View v = find(a.getWindow().getDecorView(), name);
    if (v == null) throw new AssertionError("missing " + name);
    if (!v.performClick()) throw new AssertionError("tap failed " + name);
  }

  static void awaitAudio() {
    for (int i = 0; i < 1200 && !Speech.speaking.isEmpty(); i++) SystemClock.sleep(250);
  }

  void awaitButton(Main a, String name) {
    boolean[] present = {false};
    for (int j = 0; j < 200; j++) {
      runOnMainSync(() -> present[0] = find(a.getWindow().getDecorView(), name) != null);
      if (present[0]) return;
      SystemClock.sleep(100);
    }
    throw new AssertionError("button timeout " + name);
  }

  public void onStart() {
    Bundle result = new Bundle();
    try {
      Intent i =
          new Intent()
              .setClassName("ru.zara.mobile", "ru.zara.local.Main")
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      Main a = (Main) startActivitySync(i);
      log("activity ready");
      File f = new File(a.getExternalFilesDir(null), "Baya.zip");
      log("ZIP bytes " + f.length());
      if (!VoicePack.installed(a)) {
        runOnMainSync(
            () ->
                a.onActivityResult(91, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(f))));
        while (VoicePack.importing.get()) SystemClock.sleep(250);
      }
      if (!VoicePack.installed(a)) throw new AssertionError("model missing");
      log("verified");
      runOnMainSync(
          () -> {
            a.voicePage = true;
            a.page(2);
            click(a, "Проверить голос Зары");
          });
      awaitAudio();
      log("preview completed or timed out");
      // Direct comparison outside the timed UI for diagnosing slow translation or unsupported
      // operators.
      long start = SystemClock.elapsedRealtime();
      LitePyTorchAndroid.setNumThreads(3);
      if (Baya.model == null)
        Baya.model = LiteModuleLoader.load(VoicePack.model(a).getAbsolutePath());
      long[] ids = Russian.tokens(Russian.normalize("Май."));
      for (int k = 0; k < 2; k++) {
        long before = SystemClock.elapsedRealtime();
        float[] y =
            Baya.model
                .forward(IValue.from(Tensor.fromBlob(ids, new long[] {1, ids.length})))
                .toTensor()
                .getDataAsFloatArray();
        float max = 0;
        for (float z : y) max = Math.max(max, Math.abs(z));
        if (!(max > 0.01f)) throw new AssertionError("silence");
        log(
            "direct samples="
                + y.length
                + " ms="
                + (SystemClock.elapsedRealtime() - before)
                + " total="
                + (SystemClock.elapsedRealtime() - start));
      }
      runOnMainSync(
          () -> {
            a.page(0);
            a.input.setText("18+24");
            a.send.performClick();
          });
      if (!Speech.speaking.isEmpty()) throw new AssertionError("text must be silent");
      runOnMainSync(() -> click(a, "Слушать"));
      awaitAudio();
      awaitButton(a, "▷  Слушать");
      runOnMainSync(
          () -> {
            click(a, "Слушать");
            Speech.stop();
          });
      if (!Speech.speaking.isEmpty()) throw new AssertionError("stop");
      log("routing OK");
      finish(Activity.RESULT_OK, result);
    } catch (Throwable t) {
      Log.e("ZaraBench", "probe error", t);
      result.putString("failure", t.toString());
      finish(Activity.RESULT_CANCELED, result);
    }
  }
}
