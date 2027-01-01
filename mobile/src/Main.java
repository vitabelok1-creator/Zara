package ru.zara.local;

import android.app.*;
import android.content.*;
import android.graphics.drawable.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public class Main extends Activity {
  LinearLayout root, body, items;
  ScrollView scroll;
  TextView info;
  EditText input;
  SharedPreferences prefs;
  JSONArray history;

  boolean visible;
  static Main active;
  int page;
  boolean downloading, installed, listening, tts;
  Handler h = new Handler(Looper.getMainLooper());
  static final int grey = 0xff202024, accent = 0xffbb95ff;

  int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  LinearLayout box(int direction) {
    LinearLayout b = new LinearLayout(this);
    b.setOrientation(direction);
    b.setGravity(17);
    return b;
  }

  GradientDrawable bg(int color) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(22));
    return g;
  }

  TextView label(String t, int size, int color) {
    TextView v = new TextView(this);
    v.setText(t);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setGravity(17);
    v.setPadding(dp(12), dp(9), dp(12), dp(9));
    return v;
  }

  TextView button(String t, Runnable r) {
    TextView v = label(t, 16, -1);
    v.setMinHeight(dp(48));
    v.setMinWidth(dp(48));
    v.setOnClickListener(x -> r.run());
    v.setBackground(bg(grey));
    return v;
  }

  void add(String t, Runnable r) {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = dp(9);
    items.addView(button(t, r), p);
  }

  void toast(String t) {
    Toast.makeText(this, t, 0).show();
  }

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    prefs = getSharedPreferences("local", 0);
    try {
      history = new JSONArray(prefs.getString("history", "[]"));
    } catch (Exception e) {
      history = new JSONArray();
    }
    getWindow().setDecorFitsSystemWindows(false);
    root = box(1);
    root.setBackgroundColor(0xff0c0c0e);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          android.graphics.Insets a =
              i.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.ime()
                      | WindowInsets.Type.displayCutout());
          v.setPadding(a.left + dp(12), a.top, a.right + dp(12), a.bottom);
          return i;
        });
    setContentView(root);
    LinearLayout bar = box(0);
    root.addView(bar, -1, -2);
    TextView menu = button("☰", () -> menu());
    menu.setContentDescription("Меню");
    menu.setBackground(null);
    menu.setTextSize(22);
    bar.addView(menu);
    bar.addView(label("Зара", 18, -1), new LinearLayout.LayoutParams(0, -2, 1));
    TextView settings = button("⚙", () -> page(2));
    settings.setContentDescription("Настройки");
    settings.setBackground(null);
    settings.setTextSize(23);
    bar.addView(settings);
    body = box(1);
    root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    input = new EditText(this);
    input.setTextColor(-1);
    input.setHintTextColor(0xffaaaab0);
    input.setTextSize(16);
    input.setMaxLines(5);
    input.setBackground(null);
    page(0);
    Speech.init(this);
    Brain.warm(getApplicationContext());
  }

  void menu() {
    new AlertDialog.Builder(this)
        .setItems(
            new String[] {"Чат", "Управление", "Настройки", "Очистить диалог"},
            (d, i) -> {
              if (i < 3) page(i);
              else if (!Chat.busy)
                new AlertDialog.Builder(this)
                    .setMessage("Удалить историю с телефона?")
                    .setPositiveButton(
                        "Удалить",
                        (x, y) -> {
                          history = new JSONArray();
                          save();
                          page(0);
                        })
                    .setNegativeButton("Отмена", null)
                    .show();
            })
        .show();
  }

  void page(int n) {
    downloading = Fetch.running;
    installed = Fetch.model(this).exists();
    listening = Listen.live != null;
    tts = Speech.ready;
    page = n;
    body.removeAllViews();
    body.setAlpha(.55f);
    body.animate().alpha(1).setDuration(160);
    scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    items = box(1);
    items.setGravity(49);
    scroll.addView(items);
    body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    info = label("", 13, 0xffb7b7bf);
    body.addView(info, -1, -2);
    if (n == 2) {
      items.addView(label("Настройки", 24, -1));
      items.addView(
          label(
              "Qwen3.5 • 4B Q4_K_M\n"
                  + "Загрузка с Hugging Face один раз. После этого чат работает без сети.",
              15,
              0xffcccccc));
      if (!Speech.ready)
        items.addView(
            label(
                "Нет офлайн-голоса. Установите русскую речь в настройках синтеза Android.",
                14,
                accent));
      if (!Fetch.model(this).exists())
        add(
            Fetch.running ? "Приостановить" : "Скачать или продолжить • 2,74 ГБ",
            () -> {
              Intent f = new Intent(this, Fetch.class);
              if (Fetch.running) startService(f.setAction("stop"));
              else startForegroundService(f);
            });
      else items.addView(label("Модель установлена", 15, accent));
      add("Настроить разрешения", () -> permissions());
      add(
          Listen.live == null ? "Слушать «Зара» в фоне" : "Выключить микрофон",
          () -> {
            listen(false);
          });
      items.addView(
          label(
              "В фоне микрофон обрабатывает речь на телефоне. Скажите «Зара», затем вопрос. Ответ"
                  + " сохранится в чате. Для озвучивания нужен офлайн-голос Android.",
              14,
              0xffbbbbbb));
      add(
          "Озвучивать ответы • " + (sound() ? "да" : "нет"),
          () -> {
            prefs.edit().putBoolean("sound", !sound()).apply();
            page(2);
          });
      add(
          "Выбрать русский голос Android",
          () -> launch(new Intent("com.android.settings.TTS_SETTINGS")));
      return;
    }
    if (n == 0) render();
    else {
      items.addView(label("Управление", 23, -1));
      for (String t :
          new String[] {
            "Открой камеру",
            "Открой Телеграм",
            "Открой Ютуб",
            "Открой Хром",
            "Громче",
            "Тише",
            "Пауза",
            "Следующий трек"
          }) add(t, () -> command(t));
      add(
          "Скопировать черновик",
          () -> {
            if (input.length() > 0) {
              getSystemService(ClipboardManager.class)
                  .setPrimaryClip(ClipData.newPlainText("Черновик", input.getText().toString()));
              toast("Скопировано. Вставьте в нужный чат.");
            }
          });
    }
    LinearLayout compose = box(0);
    compose.setBackground(bg(grey));
    if (input.getParent() != null) ((ViewGroup) input.getParent()).removeView(input);
    input.setHint(n == 0 ? "Сообщение…" : "Команда или черновик…");
    TextView mic = button("◉", () -> listen(true));
    mic.setContentDescription("Голосовой ввод");
    compose.addView(mic);
    compose.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
    TextView send = button("↑", () -> submit(input.getText().toString()));
    send.setTextColor(accent);
    send.setTextSize(23);
    send.setContentDescription("Отправить");
    compose.addView(send);
    body.addView(compose, -1, -2);
    LinearLayout nav = box(0);
    for (int j = 0; j < 2; j++) {
      int k = j;
      TextView v = button(j == 0 ? "Чат" : "Управление", () -> page(k));
      v.setBackground(null);
      v.setTextSize(14);
      v.setTextColor(n == j ? accent : 0xffaaaaaf);
      nav.addView(v, new LinearLayout.LayoutParams(0, -2, 1));
    }
    body.addView(nav, -1, -2);
  }

  void render() {
    if (page != 0) return;
    items.removeAllViews();
    items.setGravity(history.length() == 0 ? 17 : 49);
    if (history.length() == 0) {
      ImageView logo = new ImageView(this);
      logo.setImageResource(getApplicationInfo().icon);
      items.addView(logo, dp(72), dp(72));
      items.addView(label("Чем могу помочь?", 22, -1));
      if (!Fetch.model(this).exists()) items.addView(button("Настроить офлайн-чат", () -> page(2)));
    }
    for (int j = 0; j < history.length(); j++) {
      TextView t = label(history.optJSONObject(j).optString("content"), 16, -1);
      t.setGravity(3);
      t.setTextIsSelectable(true);
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
      p.gravity = j % 2 == 0 ? 5 : 3;
      p.topMargin = dp(9);
      if (j % 2 == 0) {
        t.setBackground(bg(grey));
        p.leftMargin = dp(36);
      }
      items.addView(t, p);
    }
    scroll.post(() -> scroll.fullScroll(130));
  }

  boolean sound() {
    return prefs.getBoolean("sound", true);
  }

  void save() {
    prefs.edit().putString("history", history.toString()).apply();
  }

  void submit(String raw) {
    String t = raw.trim();
    if (t.isEmpty() || Chat.busy) return;
    if (page == 1) {
      command(t);
      return;
    }
    if (t.length() > 2000) {
      toast("Сократите сообщение до 2000 символов");
      return;
    }
    String fast = Chat.quick(this, t);
    if (fast == null && !Fetch.model(this).exists()) {
      toast("Сначала скачайте модель. Вопрос сохранён в поле ввода.");
      input.setText(t);
      page(2);
      return;
    }
    input.setText("");
    Chat.busy = true;
    history.put(Chat.msg("user", t));
    render();
    if (fast != null) {
      reply(fast);
      return;
    }
    new Thread(
            () -> {
              try {
                String a = Brain.answer(this, history);
                h.post(() -> reply(a));
              } catch (Exception e) {
                Brain.close();
                h.post(
                    () -> {
                      history.remove(history.length() - 1);
                      Chat.busy = false;
                      input.setText(t);
                      render();
                      toast("Не удалось получить ответ. Повторите запрос.");
                    });
              }
            })
        .start();
  }

  void reply(String a) {
    Chat.busy = false;
    history.put(Chat.msg("assistant", a));
    while (history.length() > 120) {
      history.remove(0);
      history.remove(0);
    }
    save();
    render();
    if (active != null && active != this) active.refresh();
    if (visible) Speech.say(this, a);
  }

  void launch(Intent i) {
    try {
      startActivity(i);
    } catch (Exception e) {
      toast("Приложение недоступно");
    }
  }

  void command(String t) {
    AudioManager a = getSystemService(AudioManager.class);
    String pkg = Commands.app(t);
    if (pkg != null) {
      launch(getPackageManager().getLaunchIntentForPackage(pkg));
      return;
    }
    switch (Commands.clean(t)) {
      case "открой камеру":
        launch(new Intent("android.media.action.STILL_IMAGE_CAMERA"));
        break;
      case "громче":
      case "тише":
        a.adjustStreamVolume(3, Commands.clean(t).equals("тише") ? -1 : 1, 1);
        break;
      case "пауза":
      case "следующий трек":
        int key = Commands.clean(t).equals("пауза") ? 127 : 87;
        for (int i = 0; i < 2; i++) a.dispatchMediaKeyEvent(new KeyEvent(i, key));
        break;
      default:
        input.setText(t);
        toast("Оставила как черновик");
    }
  }

  boolean granted(String p) {
    return checkSelfPermission("android.permission." + p) == 0;
  }

  void permissions() {
    if (!granted("RECORD_AUDIO"))
      requestPermissions(new String[] {"android.permission.RECORD_AUDIO"}, 1);
    else if (Build.VERSION.SDK_INT >= 33 && !granted("POST_NOTIFICATIONS"))
      requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, 1);
    else if (!Settings.canDrawOverlays(this))
      new AlertDialog.Builder(this)
          .setMessage("Разрешить компактную капсулу поверх приложений? Это необязательно.")
          .setPositiveButton(
              "Открыть",
              (d, w) ->
                  launch(
                      new Intent(
                          Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                          Uri.parse("package:" + getPackageName()))))
          .setNegativeButton("Пропустить", null)
          .show();
    else toast("Разрешения настроены");
  }

  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    if (result.length > 0 && result[0] == 0) permissions();
    else
      launch(
          new Intent(
              Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
              Uri.parse("package:" + getPackageName())));
  }

  void listen(boolean once) {
    Intent i = new Intent(this, Listen.class);
    if (!once && Listen.live != null) {
      stopService(i);
      Speech.engine.stop();
      return;
    }
    if (!granted("RECORD_AUDIO")
        || (!once && Build.VERSION.SDK_INT >= 33 && !granted("POST_NOTIFICATIONS"))) {
      permissions();
      return;
    }
    if (once && Listen.live != null) {
      Listen.live.manual();
      return;
    }
    if (Speech.engine != null) Speech.engine.stop();
    Listen.mute = false;
    startForegroundService(i.putExtra("once", once));
  }

  Runnable tick =
      new Runnable() {
        public void run() {
          if (!visible) return;
          if ((page == 2
                  && (downloading != Fetch.running
                      || listening != (Listen.live != null)
                      || tts != Speech.ready))
              || installed != Fetch.model(Main.this).exists()) page(page);
          String s =
              Chat.busy
                  ? "Зара думает…"
                  : !Listen.status.isEmpty()
                      ? Listen.status
                      : Fetch.running || page == 2 ? Fetch.status : "";
          info.setText(s);
          info.setVisibility(s.isEmpty() ? 8 : 0);
          if (!Chat.busy && Listen.pending != null) {
            String q = Listen.pending;
            Listen.pending = null;
            if (page == 2) page(0);
            submit(q);
          }
          h.postDelayed(this, 350);
        }
      };

  protected void onResume() {
    super.onResume();
    active = this;
    visible = true;
    if (!Chat.busy) refresh();
    h.post(tick);
  }

  protected void onPause() {
    active = null;
    visible = false;
    h.removeCallbacks(tick);
    super.onPause();
  }

  public void onBackPressed() {
    if (page != 0) page(0);
    else super.onBackPressed();
  }

  protected void onDestroy() {
    if (active == this) active = null;
    super.onDestroy();
  }

  void refresh() {
    history = Chat.read(this);
    render();
  }
}
