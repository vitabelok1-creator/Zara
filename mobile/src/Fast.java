package ru.zara.local;

import java.math.*;
import java.util.regex.*;

class Fast {
  static final Pattern MATH =
      Pattern.compile(
          "^(?:(?:сколько будет|посчитай|вычисли) )?(-?[0-9]{1,12}(?:[.,][0-9]{1,6})?)"
              + " *([+×*/÷−-]|плюс|минус|умножить на|разделить на)"
              + " *(-?[0-9]{1,12}(?:[.,][0-9]{1,6})?)$");

  static String reply(String raw) {
    String question = Commands.clean(raw).replaceAll("[\\s\\p{Zs}]+", " ").trim();
    switch (question.replaceFirst("^зара[, ]+", "").replaceFirst("[.!?… ]+$", "")) {
      case "кто ты":
      case "что ты умеешь":
      case "расскажи о себе":
      case "расскажи о своих возможностях":
      case "расскажи о себе и своих возможностях":
      case "расскажи о себе и о своих возможностях":
        return "Я Зара, твоя голосовая помощница. Могу назвать время, дату и заряд батареи,"
            + " решить простой пример. В разделе «Управление» могу открыть некоторые приложения."
            + " После загрузки модели отвечаю на вопросы по-русски без интернета.";
      default:
        return calculate(raw);
    }
  }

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
}
