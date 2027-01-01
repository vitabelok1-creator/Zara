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
    assert Commands.video("Лес, 200 просмотров, 5 минут");
    assert !Commands.video("Реклама Лес, 200 просмотров, 5 минут");
    assert !Commands.video("Подписаться на канал");
    assert !Commands.video("Отправить • 19 просмотров 05:22");
    assert "42".equals(Fast.calculate("Сколько будет 37 плюс 5?"));
    assert "0,3".equals(Fast.calculate("0.1+0,2"));
    assert Fast.calculate("1/0").contains("ноль");
    assert Fast.calculate("объясни 7+5") == null;
    assert Fast.calculate("1/3").startsWith("≈");
    assert Fast.timer("Заранее поставь таймер на 7 минут") == 0;
    assert Fast.timer("таймер на 7 минут") == 420;
    assert Fast.timer("таймер на 999 часов") == 0;
    assert Fast.alarm("поставь будильник на 08:45") == 525;
    assert Fast.alarm("будильник на 24:30") == -1;
    assert Fast.alarm("будильник на 8 и отправь сообщение") == -1;
    assert Commands.activate("зара", 1);
    assert !Commands.activate("зара", 0.492801);
    assert !Commands.activate("[unk] зара", 1);
    assert Commands.activate("зара [unk]", .86);
    System.out.println("28 command assertions passed");
  }
}
