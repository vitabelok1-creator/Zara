package ru.zara.local;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.*;

public class Video extends AccessibilityService {
  static final String PKG = "com.google.android.youtube";
  static Video current;
  final Handler h = new Handler(Looper.getMainLooper());
  final Runnable timeout = this::stop;
  LinearLayout bar;
  String query;
  int selected;
  String preview;

  protected void onServiceConnected() {
    current = this;
  }

  public void onInterrupt() {
    stop();
  }

  public void onDestroy() {
    if (current == this) current = null;
    stop();
    super.onDestroy();
  }

  void begin(String q) {
    stop();
    query = q;
    h.postDelayed(timeout, 120000);
    h.postDelayed(this::check, 900);
  }

  void stop() {
    query = null;
    preview = null;
    selected = 0;
    h.removeCallbacks(timeout);
    h.removeCallbacks(watch);
    hide();
  }

  void hide() {
    if (bar != null) {
      getSystemService(WindowManager.class).removeView(bar);
      bar = null;
    }
  }

  public void onAccessibilityEvent(AccessibilityEvent event) {
    if (query != null && bar == null && PKG.contentEquals(String.valueOf(event.getPackageName())))
      check();
  }

  AccessibilityNodeInfo root() {
    if (query == null || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked())
      return null;
    AccessibilityNodeInfo r = getRootInActiveWindow();
    return r != null && PKG.contentEquals(String.valueOf(r.getPackageName())) ? r : null;
  }

  void check() {
    if (query == null) return;
    if (root() == null) {
      hide();
      preview = null;
    } else if (bar == null) show();
    h.removeCallbacks(watch);
    h.postDelayed(watch, 1000);
  }

  final Runnable watch = this::check;

  void key(String title, Runnable run) {
    TextView v = new TextView(this);
    v.setText(title);
    v.setTextSize(15);
    v.setTextColor(-1);
    int d = Math.round(getResources().getDisplayMetrics().density * 12);
    v.setPadding(d, d, d, d);
    v.setMaxLines(2);
    v.setMaxWidth(d * 17);
    v.setOnClickListener(x -> run.run());
    bar.addView(v);
  }

  void show() {
    hide();
    bar = new LinearLayout(this);
    bar.setBackgroundColor(0xf01b1922);
    bar.setGravity(Gravity.CENTER);
    if (preview == null) {
      key("↑", () -> scroll(false));
      key("↓", () -> scroll(true));
      key("Ввод", this::fill);
      key("Видео", () -> choose(false));
    } else {
      key("▶ " + preview, () -> choose(true));
      key(
          "›",
          () -> {
            selected++;
            choose(false);
          });
    }
    key("×", this::stop);
    WindowManager.LayoutParams p =
        new WindowManager.LayoutParams(
            -2,
            -2,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
    p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
    p.y = 120;
    try {
      getSystemService(WindowManager.class).addView(bar, p);
    } catch (RuntimeException e) {
      bar = null;
      stop();
    }
  }

  void hint(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  List<AccessibilityNodeInfo> nodes() {
    ArrayList<AccessibilityNodeInfo> a = new ArrayList<>();
    AccessibilityNodeInfo r = root();
    if (r == null) {
      stop();
      return a;
    }
    a.add(r);
    for (int i = 0; i < a.size() && a.size() < 350; i++) {
      AccessibilityNodeInfo n = a.get(i);
      for (int j = 0; j < n.getChildCount() && a.size() < 350; j++) {
        AccessibilityNodeInfo c = n.getChild(j);
        if (c != null && PKG.contentEquals(String.valueOf(c.getPackageName())) && !c.isPassword())
          a.add(c);
      }
    }
    return a;
  }

  void scroll(boolean down) {
    for (AccessibilityNodeInfo n : nodes())
      if (n.isVisibleToUser()
          && n.isScrollable()
          && n.performAction(
              down
                  ? AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                  : AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return;
    hint("Список недоступен");
  }

  void fill() {
    for (AccessibilityNodeInfo n : nodes()) {
      if (!n.isVisibleToUser() || !n.isEditable() || !n.isFocused() || n.isPassword()) continue;
      String id = String.valueOf(n.getViewIdResourceName());
      if (!id.equals(PKG + ":id/search_edit_text") && !id.equals(PKG + ":id/search_box")) continue;
      Bundle b = new Bundle();
      b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query);
      if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) return;
    }
    hint("Нажмите на строку поиска YouTube. Ввод доступен только в ней.");
  }

  void choose(boolean confirm) {
    List<AccessibilityNodeInfo> videos = new ArrayList<>();
    for (AccessibilityNodeInfo n : nodes()) {
      if (!n.isEnabled()
          || !n.isVisibleToUser()
          || !n.isClickable()
          || n.isEditable()
          || n.isPassword()) continue;
      if (Commands.video(String.valueOf(n.getContentDescription()))) videos.add(n);
    }
    if (videos.isEmpty()) {
      hint("Нет доступных видео. Выберите ролик в YouTube.");
      if (query != null) {
        preview = null;
        show();
      }
      return;
    }
    AccessibilityNodeInfo n = videos.get(selected % videos.size());
    String title = n.getContentDescription().toString();
    if (confirm
        && title.equals(preview)
        && n.refresh()
        && title.contentEquals(String.valueOf(n.getContentDescription()))
        && root() != null) {
      if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) stop();
      else hint("Откройте ролик в YouTube");
    } else {
      preview = title;
      show();
    }
  }
}
