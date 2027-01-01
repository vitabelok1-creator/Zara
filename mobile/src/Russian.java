package ru.zara.local;

import java.util.*;
import java.util.regex.*;

final class Russian {
  static final String ABC = "_~|!+,-.:;?абвгдежзийклмнопрстуфхцчшщъыьэюяё–… ";
  static final String[] small =
      "ноль один два три четыре пять шесть семь восемь девять десять одиннадцать двенадцать тринадцать четырнадцать пятнадцать шестнадцать семнадцать восемнадцать девятнадцать"
          .split(" ");
  static final String[] tens =
      "__ __ двадцать тридцать сорок пятьдесят шестьдесят семьдесят восемьдесят девяносто"
          .split(" ");
  static final String[] hundreds =
      "__ сто двести триста четыреста пятьсот шестьсот семьсот восемьсот девятьсот".split(" ");
  static final String[][] units = {
    {"", "", ""},
    {"тысяча", "тысячи", "тысяч"},
    {"миллион", "миллиона", "миллионов"},
    {"миллиард", "миллиарда", "миллиардов"}
  };
  static final Map<String, String> accents = new HashMap<>();

  static {
    for (String s :
        ("прив+ет вит+алий з+ара б+ая р+ядом гот+ова пом+очь сег+одня с+ейчас погов+орим г+олос"
             + " гол+оса г+олосом в+ремя утр+ом в+ечером сл+ушаю тво+я тво+и голосов+ая пом+ощница"
             + " мог+у назв+ать зар+яд батар+еи реш+ить прост+ой прим+ер разд+еле управл+ение"
             + " откр+ыть н+екоторые прилож+ения п+осле загр+узки мод+ели отвеч+аю вопр+осы р+усски"
             + " интерн+ета пров+ерка пров+ерить звуч+ит хорош+о отлич+но спок+ойной н+очи д+оброе"
             + " +утро спас+ибо од+ин с+орок дв+адцать тр+идцать чет+ыре пятьдес+ят шестьдес+ят"
             + " с+емьдесят в+осемьдесят девян+осто проц+ентов нул+я пог+ода")
            .split(" ")) accents.put(s.replace("+", ""), s);
  }

  static String number(String s) {
    if (s.length() > 12 || s.length() > 1 && s.startsWith("0")) {
      StringBuilder b = new StringBuilder();
      for (char c : s.toCharArray()) b.append(small[c - '0']).append(' ');
      return b.toString().trim();
    }
    long n = Long.parseLong(s);
    if (n == 0) return small[0];
    String result = "";
    for (int group = 0; n != 0; group++, n /= 1000) {
      int v = (int) (n % 1000);
      if (v == 0) continue;
      int last = v % 10, rem = v % 100;
      int form = rem >= 11 && rem <= 14 ? 2 : last == 1 ? 0 : last >= 2 && last <= 4 ? 1 : 2;
      String t = v >= 100 ? hundreds[v / 100] + " " : "";
      if (rem >= 20) {
        t += tens[rem / 10] + " ";
        rem %= 10;
      }
      if (rem != 0)
        t += (group == 1 && rem == 1 ? "одна" : group == 1 && rem == 2 ? "две" : small[rem]) + " ";
      result = t + units[group][form] + " " + result;
    }
    return result.trim().replaceAll(" +", " ");
  }

  static String normalize(String raw) {
    String s =
        raw.toLowerCase(Locale.ROOT)
            .replace('—', '–')
            .replaceAll("(?<=\\d)[.,](?=\\d)", " запятая ")
            .replaceAll("(?<!\\d)-(?=\\d)", " минус ")
            .replace("%", " процентов ")
            .replace("android", "андроид")
            .replace("youtube", "ютуб")
            .replace("wi-fi", "вай фай")
            .replaceAll("([аоуыиэяюеё])\u0301", "+$1");
    Matcher m = Pattern.compile("[0-9]+").matcher(s);
    StringBuffer b = new StringBuffer();
    while (m.find()) m.appendReplacement(b, " " + number(m.group()) + " ");
    m.appendTail(b);
    s =
        b.toString()
            .replaceAll("[^а-яё+!,.:;?–… -]", " ")
            .replaceAll(" +", " ")
            .replaceAll(" +([,.!?;:])", "$1")
            .trim();
    m = Pattern.compile("[а-яё+]+").matcher(s);
    b.setLength(0);
    while (m.find()) m.appendReplacement(b, accents.getOrDefault(m.group(), m.group()));
    m.appendTail(b);
    return b.toString();
  }

  static long[] tokens(String s) {
    long[] a = new long[s.length() + 2];
    a[0] = 2;
    a[a.length - 1] = 1;
    for (int i = 0; i < s.length(); i++) {
      a[i + 1] = ABC.indexOf(s.charAt(i));
      if (a[i + 1] < 3) throw new IllegalArgumentException();
    }
    return a;
  }

  static List<String> parts(String s) {
    List<String> result = new ArrayList<>();
    while (!s.isEmpty()) {
      int max = result.isEmpty() ? 90 : 160;
      int cut = Math.min(s.length(), max);
      for (int i = 0; i < cut; i++) {
        char c = s.charAt(i);
        if (".!?…".indexOf(c) >= 0 && i + 1 < cut && s.charAt(i + 1) == ' ') {
          cut = i + 1;
          break;
        }
      }
      if (cut == max && s.length() > max) {
        int space = s.lastIndexOf(' ', max);
        if (space > 0) cut = space;
      }
      String t = s.substring(0, cut).trim();
      if (t.matches(".*[а-яё].*")) result.add(t);
      s = s.substring(cut).trim();
    }
    return result;
  }
}
