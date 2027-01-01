package ru.zara.local;

import android.content.Context;
import android.os.*;
import android.speech.tts.*;

class Speech {
  static TextToSpeech engine;
  static boolean ready;

  static void init(Context c) {
    if (engine != null) return;
    engine =
        new TextToSpeech(
            c.getApplicationContext(),
            s ->
                new Handler(Looper.getMainLooper())
                    .post(
                        () -> {
                          if (s != 0 || engine.getVoices() == null) return;
                          for (Voice v : engine.getVoices())
                            if (v.getLocale().getLanguage().equals("ru")
                                && !v.isNetworkConnectionRequired()) {
                              ready = engine.setVoice(v) == 0;
                              if (ready && v.getName().contains("female")) break;
                            }
                          engine.setPitch(1.05f);
                          engine.setSpeechRate(.94f);
                          engine.setOnUtteranceProgressListener(
                              new UtteranceProgressListener() {
                                public void onStart(String id) {
                                  Listen.mute = true;
                                }

                                public void onDone(String id) {
                                  Listen.mute = false;
                                }

                                public void onError(String id) {
                                  Listen.mute = false;
                                }

                                public void onStop(String id, boolean interrupted) {
                                  Listen.mute = false;
                                }
                              });
                        }));
  }

  static void say(Context c, String text) {
    if (ready && c.getSharedPreferences("local", 0).getBoolean("sound", true))
      engine.speak(text, 0, null, "answer");
  }
}
