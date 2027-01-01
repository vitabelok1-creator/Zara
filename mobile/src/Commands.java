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

  static boolean activate(String hit, double confidence) {
    return confidence >= 0.85 && (hit.equals("зара") || hit.equals("зара [unk]"));
  }

  static String app(String s) {
    switch (clean(s)) {
      case "открой телеграм":
      case "запусти телеграм":
        return "org.telegram.messenger";
      case "открой whatsapp":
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

  static String search(String s) {
    String t = clean(s);
    java.util.regex.Matcher m =
        java.util.regex.Pattern.compile(
                "^(?:(?:найди|поищи|открой)(?: видео)? (?:на |в"
                    + " )?(?:ютубе?|youtube)|ютуб|youtube)[: ,]+(.+)$")
            .matcher(t);
    return m.matches() ? m.group(1).trim() : null;
  }
}
