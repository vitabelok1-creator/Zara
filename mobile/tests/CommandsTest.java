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
    System.out.println("7 assertions passed");
  }
}
