package ru.zara.local;

// Main-thread-only. Each new action invalidates the previous reply.
final class Route {
  private long generation, deadline;

  long reset(boolean voice, long now) {
    deadline = voice ? now + 12000L : -1;
    return ++generation;
  }

  boolean take(long ticket, boolean enabled, long now) {
    if (ticket != generation) return false;
    boolean play = enabled && now <= deadline;
    deadline = -1;
    return play;
  }
}
