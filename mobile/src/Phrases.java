package ru.zara.local;

// A single cumulative snapshot, never a queue of partial completions.
final class Phrases {
  String latest = "";
  int offset;
  boolean complete;

  void update(String value, boolean end) {
    if (complete) return;
    String s = value.trim();
    if (!s.startsWith(latest)) return;
    latest = s;
    complete = end;
  }

  String next() {
    while(offset<latest.length() && Character.isWhitespace(latest.charAt(offset))) offset++;
    int limit = latest.length(), end = offset;
    boolean code = false;
    for (int i = offset; i < limit; i++) {
      if (latest.startsWith("```", i)) {
        code = !code;
        i += 2;
        continue;
      }
      if (code) continue;
      char c = latest.charAt(i);
      if (c == '\n'
          || ((c == '!' || c == '?' || c == '…' || c == '.' || (c == ',' && i - offset > 65))
              && (i + 1 == limit
                  ? c != '.' || complete
                  : Character.isWhitespace(latest.charAt(i + 1))))
          || (i - offset >= 160 && Character.isWhitespace(c))) {
        end = i + 1;
        break;
      }
    }
    if (end == offset && complete) end = limit;
    String result = latest.substring(offset, end).trim();
    offset = end;
    return result;
  }
}
