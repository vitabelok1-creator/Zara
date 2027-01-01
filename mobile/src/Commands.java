package ru.zara.local;

import java.util.Locale;

class Commands {
  static String clean(String s) {
    return s.toLowerCase(Locale.ROOT).replace('ё', 'е').trim().replaceAll("[.!?]+$", "");
  }

  static String wake(String s) {
    String t = clean(s);
    return t.matches("зара([ ,].*)?") ? t.substring(4).replaceFirst("^[ ,]+", "") : null;
  }

  static String app(String s) {
    switch (clean(s)) {
      case "открой телеграм":
      case "запусти телеграм":
        return "org.telegram.messenger";
      case "открой ватсап":
      case "открой вотсап":
        return "com.whatsapp";
      case "открой хром":
        return "com.android.chrome";
      case "открой ютуб":
        return "com.google.android.youtube";
      default:
        return null;
    }
  }
}
