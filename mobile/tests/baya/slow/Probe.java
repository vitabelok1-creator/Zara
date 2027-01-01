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
    for (int i = 0; i < 7200 && !Speech.speaking.isEmpty(); i++) SystemClock.sleep(250);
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
      if (!VoicePack.installed(a)) throw new AssertionError("model missing");
      runOnMainSync(() -> {
        a.page(0);
        a.input.setText("1+1");
        a.send.performClick();
      });
      if (!Speech.speaking.isEmpty()) throw new AssertionError("text must be silent");
      for (int k=0;k<2;k++){
        runOnMainSync(() -> {
          click(a,"Слушать");
          synchronized(Baya.gate){
            try{
              Baya.Job job=Baya.active;
              job.guard.cancel(false); Speech.h.removeCallbacksAndMessages(null);
              java.lang.reflect.Field limit=Baya.Job.class.getDeclaredField("limit");
              limit.setAccessible(true);
              limit.setLong(job,1800000L);
              log("test-only timeout="+job.limit);
            }catch(Exception e){throw new AssertionError(e);}
          }
        });
        awaitAudio();
        awaitButton(a, "▷  Слушать");
      }
      runOnMainSync(()->click(a,"▷  Слушать"));
      awaitButton(a,"■  Стоп");
      runOnMainSync(()->click(a,"■  Стоп"));
      if(!Speech.speaking.isEmpty()) throw new AssertionError("stop");
      log("cancel OK");
      finish(Activity.RESULT_OK, result);
    } catch (Throwable t) {
      Log.e("ZaraBench", "probe error", t);
      result.putString("failure", t.toString());
      finish(Activity.RESULT_CANCELED, result);
    }
  }
}
