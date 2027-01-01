package ru.zara.local;

import java.math.*;
import java.util.regex.*;

class Fast {
  static final Pattern MATH =
      Pattern.compile(
          "^(?:(?:сколько будет|посчитай|вычисли) )?(-?[0-9]{1,12}(?:[.,][0-9]{1,6})?)"
              + " *([+×*/÷−-]|плюс|минус|умножить на|разделить на)"
              + " *(-?[0-9]{1,12}(?:[.,][0-9]{1,6})?)$");

  static String calculate(String raw) {
    Matcher m = MATH.matcher(Commands.clean(raw));
    if (!m.matches()) return null;
    BigDecimal a = new BigDecimal(m.group(1).replace(',', '.')),
        b = new BigDecimal(m.group(3).replace(',', '.')),
        v;
    String prefix = "";
    switch (m.group(2)) {
      case "+":
      case "плюс":
        v = a.add(b);
        break;
      case "-":
      case "−":
      case "минус":
        v = a.subtract(b);
        break;
      case "×":
      case "*":
      case "умножить на":
        v = a.multiply(b);
        break;
      default:
        if (b.signum() == 0) return "На ноль делить нельзя.";
        try {
          v = a.divide(b);
        } catch (ArithmeticException repeating) {
          v = a.divide(b, new MathContext(12, RoundingMode.HALF_UP));
          prefix = "≈ ";
        }
    }
    return prefix + v.stripTrailingZeros().toPlainString().replace('.', ',');
  }

  static int timer(String t) {
    Matcher m =
        Pattern.compile(
                "^(?:поставь )?таймер на ([0-9]{1,3})"
                    + " (секунд(?:а|ы|у)?|минут(?:а|ы|у)?|час(?:а|ов)?)$")
            .matcher(Commands.clean(t));
    if (!m.matches()) return 0;
    int n =
        Integer.parseInt(m.group(1))
            * (m.group(2).startsWith("час") ? 3600 : m.group(2).startsWith("мин") ? 60 : 1);
    return n <= 86400 ? n : 0;
  }

  static int alarm(String t) {
    Matcher m =
        Pattern.compile("^(?:(?:поставь|заведи) )?будильник на ([0-9]{1,2})(?:[: ]([0-9]{2}))?$")
            .matcher(Commands.clean(t));
    if (!m.matches()) return -1;
    int h = Integer.parseInt(m.group(1)),
        min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
    return h < 24 && min < 60 ? h * 60 + min : -1;
  }
}
