package ru.zara.local;

import android.content.*;
import android.os.*;
import java.util.Date;
import org.json.*;

class Chat {
  static boolean busy;

  static String quick(Context c, String t) {
    switch (Commands.clean(t)) {
      case "какое сегодня число":
      case "какой сегодня день":
      case "сегодняшняя дата":
        return new java.text.SimpleDateFormat("EEEE, d MMMM yyyy", new java.util.Locale("ru", "RU"))
            .format(new Date());
      case "привет":
      case "здравствуй":
      case "зара":
        return "Привет! Я Зара. Слушаю тебя.";
      case "сколько времени":
      case "который час":
        return "Сейчас " + android.text.format.DateFormat.getTimeFormat(c).format(new Date());
      case "заряд батареи":
      case "сколько заряда":
        return "Заряд " + c.getSystemService(BatteryManager.class).getIntProperty(4) + "%";
      default:
        return Fast.calculate(t);
    }
  }

  static JSONObject msg(String role, String t) {
    try {
      return new JSONObject().put("role", role).put("content", t);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  static JSONArray read(Context c) {
    try {
      return new JSONArray(c.getSharedPreferences("local", 0).getString("history", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  static void store(Context c, JSONArray a) {
    while (a.length() > 120) {
      a.remove(0);
      a.remove(0);
    }
    c.getSharedPreferences("local", 0).edit().putString("history", a.toString()).apply();
  }
}
