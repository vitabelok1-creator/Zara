package ru.zara.local;

class RouteTest {
  public static void main(String[] args) {
    Route r = new Route();
    assert !r.take(r.reset(false, 1), true, 2);
    assert !r.take(r.reset(true, 3), false, 4);
    long voice = r.reset(true, 10);
    assert r.take(voice, true, 11);
    assert !r.take(voice, true, 12);
    long old = r.reset(true, 13);
    long active = r.reset(true, 14);
    assert !r.take(old, true, 15);
    assert r.take(active, true, 16);
    long stopped = r.reset(true, 20);
    r.reset(false, 21);
    assert !r.take(stopped, true, 22);
    assert !r.take(r.reset(true, 30), true, 12031);
    System.out.println("8 speech routing assertions passed");
  }
}
