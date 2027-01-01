package ru.zara.local;

import android.content.*;
import android.os.*;
import android.speech.tts.*;
import java.util.*;

class Speech {
  static TextToSpeech engine;
  static Context app;
  static Phrases stream;
  static long current;
  static boolean authorized;
  static int message;

  static boolean local() {
    return VoicePack.installed(app)
        && app.getSharedPreferences("local", 0).getBoolean("baya", true);
  }

  static void started(String id) {
    h.post(
        () -> {
          if (id.equals(speaking)) started = true;
        });
  }

  static void failed(String id) {
    h.post(
        () -> {
          if (!id.equals(speaking)) return;
          stop();
          if (Main.active != null)
            Main.active.toast("Не удалось озвучить. Проверьте выбор голоса.");
        });
  }

  static boolean ready, loaded;
  static final ArrayList<Voice> voices = new ArrayList<>();
  static final Handler h = new Handler(Looper.getMainLooper());
  static volatile String speaking = "";

  static final Route route = new Route();
  static int playing = -1;
  static long engineVersion;

  static void restart(Context c) {
    stop();
    if (engine != null) engine.shutdown();
    engine = null;
    loaded = ready = false;
    voices.clear();
    init(c);
  }

  static int rank(Voice v) {
    String name = v.getName().toLowerCase(Locale.ROOT);
    return v.getQuality()
        + (name.contains("female")
                || name.contains("женск")
                || name.contains("irina")
                || name.contains("ирина")
                || name.contains("elena")
                || name.contains("елена")
            ? 1000
            : 0);
  }

  static void select(Context c, int index) {
    if (index < 0 || index >= voices.size()) return;
    Voice v = voices.get(index);
    ready = engine.setVoice(v) == TextToSpeech.SUCCESS;
    if (ready) tune(c);
    if (ready) c.getSharedPreferences("local", 0).edit().putString("voice", v.getName()).apply();
  }

  static void refresh(Context c) {
    if (!loaded || engine == null) return;
    Set<Voice> set = engine.getVoices();
    voices.clear();
    ready = false;
    if (set == null) return;
    String chosen = c.getSharedPreferences("local", 0).getString("voice", "");
    for (Voice v : set) {
      if (v.getLocale().getLanguage().equals("ru")
          && !v.isNetworkConnectionRequired()
          && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))
        voices.add(v);
    }
    voices.sort((a, b) -> Integer.compare(rank(b), rank(a)));
    for (int j = 0; j < voices.size(); j++)
      if (voices.get(j).getName().equals(chosen)) {
        select(c, j);
        if (ready) return;
      }
    for (int j = 0; j < voices.size() && !ready; j++) select(c, j);
  }

  static void init(Context c) {
    if (engine != null) return;
    app = c.getApplicationContext();
    long version = ++engineVersion;
    engine =
        new TextToSpeech(
            app,
            s ->
                h.post(
                    () -> {
                      if (version != engineVersion || s != 0) return;
                      loaded = true;
                      refresh(app);
                      tune(app);
                      engine.setOnUtteranceProgressListener(
                          new UtteranceProgressListener() {
                            public void onStart(String id) {
                              h.post(
                                  () -> {
                                    if (id.equals(speaking)) started = true;
                                  });
                            }

                            public void onDone(String id) {
                              finish(id);
                            }

                            public void onError(String id) {
                              failed(id);
                            }

                            public void onStop(String id, boolean interrupted) {
                              failed(id);
                            }
                          });
                    }));
  }

  static void tune(Context c) {
    if (engine == null) return;
    engine.setPitch(1f);
    engine.setSpeechRate(c.getSharedPreferences("local", 0).getInt("pace", 97) / 100f);
  }

  static boolean started;
  static final Runnable unmute =
      () -> {
        if (speaking.isEmpty()) Listen.mute = false;
      };

  static void clear() {
    speaking = "";
    playing = -1;
    h.removeCallbacks(unmute);
    if (Listen.mute) h.postDelayed(unmute, 400);
  }

  static void finish(String id) {
    h.post(
        () -> {
          if (id.equals(speaking)) {
            clear();
            pump();
          }
        });
  }

  static boolean audible() {
    return !speaking.isEmpty() || (stream != null && authorized);
  }

  static void cancel(long ticket) {
    if (ticket == current) stop();
  }

  static void stop() {
    stream = null;
    Baya.stop();
    route.reset(false, 0);
    if (!speaking.isEmpty() && engine != null && !local()) engine.stop();
    clear();
  }

  static long begin(boolean voice) {
    stop();
    current = route.reset(voice, SystemClock.elapsedRealtime());
    authorized = false;
    if (voice) stream = new Phrases();
    return current;
  }

  static void update(long ticket, String value, int index, boolean end) {
    if (ticket != current || stream == null) return;
    message = index;
    stream.update(value, end);
    pump();
  }

  static void pump() {
    if (stream == null || !speaking.isEmpty()) return;
    String phrase = stream.next();
    if (phrase.isEmpty()) {
      if (stream.complete) stream = null;
      return;
    }
    if (!authorized) {
      authorized =
          route.take(
              current,
              app.getSharedPreferences("local", 0).getBoolean("sound", true),
              SystemClock.elapsedRealtime());
      if (!authorized) {
        stream = null;
        return;
      }
    }
    play(phrase, message);
  }

  static void answer(Context c, long ticket, String text, int index) {
    update(ticket, text, index, true);
  }

  static void speak(String text) {
    speak(text, -1);
  }

  static void speak(String text, int index) {
    stop();
    play(text, index);
  }

  static void play(String text, int index) {
    if (!ready && !local()) {
      stop();
      return;
    }
    String id = UUID.randomUUID().toString();
    speaking = id;
    started = false;
    playing = index;
    h.removeCallbacks(unmute);
    Listen.mute = true;
    String t =
        text.replaceAll("(?s)```.*?```", " Фрагмент кода в чате. ").replaceAll("[*#`]", "").trim();
    if (t.length() > TextToSpeech.getMaxSpeechInputLength())
      t = t.substring(0, TextToSpeech.getMaxSpeechInputLength());
    if (t.isEmpty()) {
      clear();
      pump();
      return;
    }
    if (local())
      Baya.play(
          app,
          t,
          id,
          app.getSharedPreferences("local", 0).getInt("pace", 97) / 100f,
          stream == null);
    else if (engine.speak(t, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
      failed(id);
      return;
    }
    if (!local())
      h.postDelayed(
          () -> {
            if (id.equals(speaking) && !started) failed(id);
          },
          2500);
    h.postDelayed(
        () -> {
          if (id.equals(speaking)) stop();
        },
        360000);
  }
}
