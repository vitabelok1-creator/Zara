package ru.zara.local;

import android.app.*;
import android.view.*;
import android.widget.*;
import org.json.*;

final class Drawer extends FrameLayout {
  final Main a;
  final LinearLayout panel, list;
  final int width;
  final View shade;
  final JSONArray archive;
  boolean closing;

  Drawer(Main a) {
    super(a);
    this.a = a;
    width = Math.min(a.dp(324), (int) (a.root.getWidth() * .84f));
    shade = new View(a);
    shade.setBackgroundColor(0x99000000);
    shade.setContentDescription("Закрыть меню");
    shade.setOnClickListener(v -> close(null));
    addView(shade, -1, -1);
    panel = a.box(1);
    panel.setClickable(true);
    panel.setBackgroundColor(0xff18181b);
    addView(panel, width, -1);
    setOnApplyWindowInsetsListener(
        (v, i) -> {
          android.graphics.Insets b =
              i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          panel.setPadding(a.dp(14) + b.left, b.top + a.dp(8), a.dp(14), b.bottom + a.dp(8));
          return i;
        });
    LinearLayout header = a.box(0);
    panel.addView(header, -1, -2);
    TextView title = a.label("Зара", 21, -1);
    title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
    TextView x = a.button("×", () -> close(null));
    x.setBackground(null);
    x.setTextSize(24);
    x.setContentDescription("Закрыть меню");
    header.addView(x);
    row(panel, "＋    Новый чат", true, () -> swap(-1));
    ScrollView scroll = new ScrollView(a);
    panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    list = a.box(1);
    scroll.addView(list);
    JSONArray data;
    try {
      data = new JSONArray(a.prefs.getString("archive", "[]"));
    } catch (JSONException e) {
      data = new JSONArray();
    }
    archive = data;
    TextView caption = a.label("История", 13, 0xff99999f);
    caption.setGravity(Gravity.START);
    caption.setPadding(a.dp(12), a.dp(24), 0, a.dp(6));
    list.addView(caption, -1, -2);
    row(list, "•   " + name(a.history, "Текущий чат"), false, () -> a.page(0))
        .setTextColor(Main.accent);
    for (int i = 0; i < archive.length(); i++) {
      int index = i;
      row(list, name(archive.optJSONArray(i), "Диалог"), false, () -> swap(index));
    }
    View line = new View(a);
    line.setBackgroundColor(0xff303034);
    panel.addView(line, -1, 1);
    row(panel, "Управление", false, () -> a.page(1));
    row(
        panel,
        "Голос Зары",
        false,
        () -> {
          a.voicePage = true;
          a.page(2);
        });
    row(panel, "Настройки", false, () -> a.page(2));
    panel.setTranslationX(-width);
    shade.setAlpha(0);
    setAccessibilityPaneTitle("Меню Зары");
  }

  String name(JSONArray chat, String fallback) {
    if (chat == null || chat.optJSONObject(0) == null) return fallback;
    return chat.optJSONObject(0).optString("content", fallback).replace('\n', ' ');
  }

  TextView row(LinearLayout parent, String text, boolean bold, Runnable click) {
    TextView item = a.button(text, () -> close(click));
    item.setSingleLine();
    item.setEllipsize(android.text.TextUtils.TruncateAt.END);
    item.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
    item.setTextSize(15);
    item.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x22ffffff),
            a.bg(bold ? 0xff2c2c31 : 0x00000000),
            a.bg(-1)));
    parent.addView(item, -1, -2);
    return item;
  }

  void open() {
    a.getSystemService(android.view.inputmethod.InputMethodManager.class)
        .hideSoftInputFromWindow(a.root.getWindowToken(), 0);
    a.root.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    a.frame.addView(this, -1, -1);
    requestApplyInsets();
    shade.animate().alpha(1).setDuration(170);
    panel
        .animate()
        .translationX(0)
        .setDuration(220)
        .setInterpolator(new android.view.animation.DecelerateInterpolator());
  }

  void close(Runnable action) {
    if (closing) return;
    closing = true;
    shade.animate().alpha(0).setDuration(155);
    panel
        .animate()
        .translationX(-width)
        .setDuration(170)
        .withEndAction(
            () -> {
              a.frame.removeView(this);
              a.drawer = null;
              a.root.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_AUTO);
              if (action != null) action.run();
            });
  }

  void swap(int index) {
    if (Chat.busy) {
      a.toast("Дождитесь ответа или остановите его");
      return;
    }
    Speech.stop();
    JSONArray current = Chat.read(a);
    JSONArray target = index < 0 ? new JSONArray() : archive.optJSONArray(index);
    if (target == null) return;
    JSONArray rest = new JSONArray();
    if (current.length() > 0) rest.put(current);
    for (int i = 0; i < archive.length(); i++) if (i != index) rest.put(archive.optJSONArray(i));
    a.prefs
        .edit()
        .putString("archive", rest.toString())
        .putString("history", target.toString())
        .apply();
    a.history = target;
    a.drafts[0] = "";
    if (a.page == 0) a.input.setText("");
    a.page(0);
  }
}
