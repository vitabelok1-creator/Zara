package ru.zara.local;

import java.util.*;

class RussianTest {
  public static void main(String[] args) {
    assert Arrays.equals(
        Russian.tokens("прив+ет."), new long[] {2, 26, 27, 19, 13, 4, 16, 29, 7, 1});
    assert "с+орок два".equals(Russian.normalize("42"));
    assert Russian.normalize("Привет, Виталий. Я Зара!").equals("прив+ет, вит+алий. я з+ара!");
    assert Russian.normalize("Ёлка").equals("ёлка");
    assert Russian.normalize("зАмО́К").equals("зам+ок");
    assert Russian.number("1002").equals("одна тысяча два");
    assert Russian.number("2112").equals("две тысячи сто двенадцать");
    assert Russian.number("0001").equals("ноль ноль ноль один");
    assert Russian.normalize("-3,5").equals("минус три запятая пять");
    assert Russian.parts(Russian.normalize("Утро. День! Вечер?")).size() == 3;
    assert Russian.parts("...").isEmpty();
    for (String s : Russian.parts(Russian.normalize("Привет! Это тест номер 42."))) {
      System.out.println(s + " " + Arrays.toString(Russian.tokens(s)));
    }
  }
}
