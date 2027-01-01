package ru.zara.local;

import java.util.*;

class Main {
  static Main active;

  void toast(String text) {}
}

class VoicePack {
  static boolean installed(Context c) {
    return false;
  }
}

class Baya {
  static void stop() {}

  static void play(Context c, String text, String id, float rate, boolean manual) {
    throw new AssertionError();
  }
}

class Listen {
  static boolean mute;
}

class Looper {
  static Looper getMainLooper() {
    return null;
  }
}

class SystemClock {
  static long elapsedRealtime() {
    return Handler.time;
  }
}

class Handler {
  static long time;

  Handler(Looper l) {}

  Map<Runnable, Long> tasks = new LinkedHashMap<>();

  void post(Runnable r) {
    postDelayed(r, 0);
  }

  void postDelayed(Runnable r, long t) {
    tasks.put(r, time + t);
  }

  void removeCallbacks(Runnable r) {
    tasks.remove(r);
  }

  void advance(long ms) {
    time += ms;
    for (Runnable r : new ArrayList<>(tasks.keySet()))
      if (tasks.getOrDefault(r, Long.MAX_VALUE) <= time) {
        tasks.remove(r);
        r.run();
      }
  }
}

class Context {
  boolean enabled = true;
  String voice = "";

  Context getSharedPreferences(String k, int i) {
    return this;
  }

  Context getApplicationContext() {
    return this;
  }

  boolean getBoolean(String k, boolean d) {
    return !k.equals("elena") && enabled;
  }

  String getString(String k, String d) {
    return voice;
  }

  int getInt(String k, int d) {
    return d;
  }

  Context edit() {
    return this;
  }

  Context putString(String k, String v) {
    voice = v;
    return this;
  }

  void apply() {}
}

class Voice {
  String n;

  Voice(String n) {
    this.n = n;
  }

  String getName() {
    return n;
  }

  int getQuality() {
    return 100;
  }

  Locale getLocale() {
    return Locale.forLanguageTag("ru");
  }

  boolean isNetworkConnectionRequired() {
    return n.equals("cloud");
  }

  Set<String> getFeatures() {
    return Collections.emptySet();
  }
}

abstract class UtteranceProgressListener {
  abstract void onStart(String s);

  abstract void onDone(String s);

  abstract void onError(String s);

  abstract void onStop(String s, boolean b);
}

class TextToSpeech {
  static class Engine {
    static final String KEY_FEATURE_NOT_INSTALLED = "missing";
  }

  static final int SUCCESS = 0, QUEUE_FLUSH = 0;
  int stops, calls;
  UtteranceProgressListener cb;

  TextToSpeech(Context c, java.util.function.IntConsumer init) {
    init.accept(0);
  }

  void setOnUtteranceProgressListener(UtteranceProgressListener l) {
    cb = l;
  }

  int setVoice(Voice v) {
    return SUCCESS;
  }

  Set<Voice> getVoices() {
    return new HashSet<>(
        Arrays.asList(new Voice("cloud"), new Voice("default"), new Voice("Ирина")));
  }

  void setPitch(float p) {
    assert p == 1f;
  }

  void setSpeechRate(float r) {
    assert r == .97f;
  }

  void stop() {
    stops++;
  }

  void shutdown() {}

  static int getMaxSpeechInputLength() {
    return 4000;
  }

  int speak(String t, int q, Object p, String id) {
    assert q == QUEUE_FLUSH;
    calls++;
    return SUCCESS;
  }
}

class Check {
  public static void main(String[] args) {
    Context c = new Context();
    Speech.init(c);
    Handler h = Speech.h;
    h.advance(0);
    TextToSpeech e = Speech.engine;
    assert Speech.voices.size() == 2 && c.voice.equals("Ирина");
    Speech.answer(c, Speech.begin(false), "text", 1);
    assert e.calls == 0;
    Speech.answer(c, Speech.begin(true), "voice", 3);
    assert e.calls == 1 && Listen.mute && Speech.playing == 3;
    String old = Speech.speaking;
    Speech.speak("manual", 5);
    assert e.stops == 1 && e.calls == 2;
    e.cb.onStop(old, true);
    e.cb.onStart(Speech.speaking);
    h.advance(0);
    h.advance(3000);
    assert Speech.playing == 5 && Listen.mute;
    e.cb.onDone(Speech.speaking);
    h.advance(0);
    assert Speech.playing == -1 && Listen.mute;
    h.advance(400);
    assert !Listen.mute;
    c.enabled = false;
    Speech.answer(c, Speech.begin(true), "off", 1);
    assert e.calls == 2;
    Speech.speak("manual", 1);
    h.advance(2501);
    h.advance(0); // timeout posts failure back to main
    assert e.stops == 2 && Speech.speaking.isEmpty();
    c.enabled = true;
    long late = Speech.begin(true);
    Speech.stop();
    Speech.answer(c, late, "late", 1);
    assert e.calls == 3;
    long live = Speech.begin(true);
    Speech.update(live, "Первое!", 1, false);
    assert e.calls == 4;
    Speech.update(live, "Первое! Второе.", 1, false);
    Speech.answer(c, live, "Первое! Второе.", 1);
    assert e.calls == 4;
    e.cb.onDone(Speech.speaking);
    h.advance(0);
    assert e.calls == 5;
    e.cb.onDone(Speech.speaking);
    h.advance(0);
    assert e.calls == 5 && !Speech.audible();
    Phrases p = new Phrases();
    p.update("Число 3.14. Следующее", false);
    assert p.next().equals("Число 3.14.");
    assert p.next().isEmpty();
    p.update("Число 3.14. Следующее слово", true);
    assert p.next().equals("Следующее слово");
    System.out.println("First phrase before final response, decimal and duplicate checks OK");
    System.out.println(
        "TTS fake: offline selection, route, mute, stale callback, flush, timeout and cancellation"
            + " OK");
  }
}
