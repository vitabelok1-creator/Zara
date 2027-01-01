package ru.zara.local;

import android.content.*;
import android.os.*;
import android.speech.tts.*;
import java.util.*;

class Speech {
  static TextToSpeech engine;
  static boolean ready, loaded;
  static final ArrayList<Voice> voices = new ArrayList<>();
  static final Handler h = new Handler(Looper.getMainLooper());
  static volatile String speaking = "";

  static int rank(Voice v) {
    String name = v.getName().toLowerCase(Locale.ROOT);
    return v.getQuality() + (name.contains("female") || name.contains("женск") ? 1000 : 0);
  }

  static void select(Context c, int index) {
    if (index < 0 || index >= voices.size()) return;
    Voice v = voices.get(index);
    ready = engine.setVoice(v) == TextToSpeech.SUCCESS;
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
    Context app = c.getApplicationContext();
    engine =
        new TextToSpeech(
            app,
            s ->
                h.post(
                    () -> {
                      if (s != 0) return;
                      loaded = true;
                      refresh(app);
                      engine.setPitch(1.03f);
                      engine.setSpeechRate(.94f);
                      engine.setOnUtteranceProgressListener(
                          new UtteranceProgressListener() {
                            public void onStart(String id) {}

                            public void onDone(String id) {
                              finish(id);
                            }

                            public void onError(String id) {
                              finish(id);
                            }

                            public void onStop(String id, boolean interrupted) {
                              finish(id);
                            }
                          });
                    }));
  }

  static void finish(String id) {
    h.postDelayed(
        () -> {
          if (id.equals(speaking)) {
            Listen.mute = false;
            speaking = "";
          }
        },
        350);
  }

  static void stop() {
    speaking = "";
    if (engine != null) engine.stop();
    Listen.mute = false;
  }

  static void say(Context c, String t) {
    if (c.getSharedPreferences("local", 0).getBoolean("sound", true)) speak(t);
  }

  static void speak(String text) {
    h.post(
        () -> {
          if (!ready) return;
          String id = UUID.randomUUID().toString();
          speaking = id;
          Listen.mute = true;
          String t =
              text.replaceAll("(?s)```.*?```", " Фрагмент кода в чате. ")
                  .replaceAll("[*#`]", "")
                  .trim();
          if (t.length() > TextToSpeech.getMaxSpeechInputLength())
            t = t.substring(0, TextToSpeech.getMaxSpeechInputLength());
          if (t.isEmpty()
              || engine.speak(t, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS)
            finish(id);
        });
  }
}
