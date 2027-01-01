package ru.zara.local;

class CommandsTest {
  public static void main(String[] args) {
    assert "".equals(Commands.wake("Зара!"));
    assert "который час".equals(Commands.wake("Зара, который час?"));
    assert Commands.wake("заранее спасибо") == null;
    assert Commands.wake("это Зара") == null;
    assert Commands.app("открой телеграм и напиши другу") == null;
    assert Commands.app("отправь сообщение") == null;
    assert "org.telegram.messenger".equals(Commands.app("Открой Телеграм!"));
    assert "звуки леса".equals(Commands.search("Найди на Ютубе звуки леса"));
    assert Commands.search("напиши в ютуб комментарий") == null;
    assert "42".equals(Fast.calculate("Сколько будет 37 плюс 5?"));
    assert "0,3".equals(Fast.calculate("0.1+0,2"));
    assert Fast.calculate("1/0").contains("ноль");
    assert Fast.calculate("объясни 7+5") == null;
    assert Fast.calculate("1/3").startsWith("≈");
    assert Commands.activate("зара", 1);
    assert !Commands.activate("зара", 0.492801);
    assert !Commands.activate("[unk] зара", 1);
    assert Commands.activate("зара [unk]", .86);
    System.out.println("18 command assertions passed");
  }
}
