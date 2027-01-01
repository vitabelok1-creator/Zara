package ru.zara.local;

import android.app.*;
import android.content.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.tts.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.*;

public class Main extends Activity {
  FrameLayout frame;
  Drawer drawer;
  boolean reload;
  TextView stopAudio;
  final Map<Integer, TextView> playback = new HashMap<>();
  LinearLayout root, body, items;
  ScrollView scroll;
  TextView info;
  EditText input;
  SharedPreferences prefs;
  JSONArray history;

  boolean visible;
  static volatile Main active;
  int page;
  TextView liveText, send;
  static boolean chatRequest;
  static volatile String partial = "";
  final String[] drafts = {"", ""};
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
    root.setBackgroundColor(prefs.getBoolean("black", false) ? 0xff000000 : 0xff0c0c0e);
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
    frame = new FrameLayout(this);
    frame.addView(root, -1, -1);
    setContentView(frame);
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
    if (drawer == null) {
      drawer = new Drawer(this);
      drawer.open();
    }
  }

  void exportChats() {
    Intent i =
        new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/json")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE, "Zara.json");
    try {
      startActivityForResult(i, 90);
    } catch (ActivityNotFoundException e) {
      toast("Нет приложения для сохранения");
    }
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == 91 && result == RESULT_OK && data != null) {
      VoicePack.install(this, data.getData());
      return;
    }
    if (code != 90 || result != RESULT_OK || data == null || data.getData() == null) return;
    String json = "[" + Chat.read(this) + "," + prefs.getString("archive", "[]") + "]";
    new Thread(
            () -> {
              try (java.io.OutputStream out =
                  getContentResolver().openOutputStream(data.getData(), "wt")) {
                out.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
              } catch (Exception e) {
                h.post(() -> toast("Не удалось сохранить историю"));
                return;
              }
              h.post(() -> toast("История сохранена"));
            })
        .start();
  }

  boolean voicePage;

  void page(int n) {
    boolean openVoice = n == 2 && voicePage;
    voicePage = false;
    if (n != page) Speech.stop();
    downloading = Fetch.running;
    installed = Fetch.model(this).exists();
    listening = Listen.live != null;
    tts = Speech.ready;
    if (page < 2) drafts[page] = input.getText().toString();
    if (n < 2 && n != page) {
      input.setText(drafts[n]);
      input.setSelection(input.length());
    }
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
    info.setBackground(bg(grey));
    info.setOnClickListener(
        v -> {
          if (Listen.live != null) listen(false);
        });
    body.addView(info, -1, -2);
    stopAudio = button("■   Остановить озвучку", Speech::stop);
    stopAudio.setVisibility(View.GONE);
    body.addView(stopAudio, -1, -2);
    if (n == 2) {
      items.addView(label("Настройки", 24, -1));
      items.addView(
          label(
              "Qwen3.5 • 4B Q4_K_M\n"
                  + "Загрузка с Hugging Face один раз. После этого чат работает без сети.",
              15,
              0xffcccccc));
      if (!Speech.ready && !Speech.local())
        items.addView(
            label("Подключите голос Баи или установите русский офлайн-голос Android.", 14, accent));
      if (!Fetch.model(this).exists())
        add(
            Fetch.running ? "Приостановить" : "Скачать или продолжить • 2,74 ГБ",
            () -> {
              Intent f = new Intent(this, Fetch.class);
              if (Fetch.running) startService(f.setAction("stop"));
              else
                try {
                  startForegroundService(f);
                } catch (RuntimeException restricted) {
                  toast("Загрузка пока недоступна. Откройте приложение снова.");
                }
            });
      else items.addView(label("Модель установлена", 15, accent));
      items.addView(
          label(
              "Текстовый чат работает без микрофона. Микрофон нужен для распознавания речи. Для"
                  + " работы в фоне нужно видимое уведомление с кнопкой выключения.",
              14,
              0xffbdbdc5));
      add("Настроить разрешения", this::permissions);
      add(
          "Фон • " + (prefs.getBoolean("black", false) ? "чёрный" : "графит"),
          () -> {
            boolean dark = !prefs.getBoolean("black", false);
            prefs.edit().putBoolean("black", dark).apply();
            root.setBackgroundColor(dark ? 0xff000000 : 0xff0c0c0e);
            page(2);
          });

      add(
          Listen.live == null ? "Слушать «Зара» в фоне" : "Выключить микрофон",
          () -> {
            confirmListening();
          });
      items.addView(
          label(
              "Речь распознаётся на телефоне. Скажите «Зара», дождитесь отклика и задайте вопрос."
                  + " Ответ сохранится в чате. Бая работает без сети после подключения файла.",
              14,
              0xffbbbbbb));
      TextView speechTitle = label("Голос Зары", 20, -1);
      items.addView(speechTitle);
      if (!VoicePack.installed(this)) {
        add("Подключить Баю · ZIP", () -> VoicePack.choose(this));
        items.addView(
            label(
                "Скачайте Baya-voice-v1.zip из ваших файлов один раз. Выберите его без распаковки."
                    + " До подключения доступен только голос Android.",
                14,
                0xffbbbbbb));
      }
      if (openVoice)
        scroll.post(
            () -> {
              if (page == 2) scroll.scrollTo(0, speechTitle.getTop());
            });
      add(
          "Голосом на голосовой запрос • " + (sound() ? "да" : "нет"),
          () -> {
            prefs.edit().putBoolean("sound", !sound()).apply();
            Speech.stop();
            voicePage = true;
            page(2);
          });
      items.addView(
          label(
              "Текстовые ответы всегда без звука. Нажмите «Слушать» под ответом. Другие голоса"
                  + " зависят от синтезатора Android.",
              14,
              0xffbbbbbb));
      {
        add(
            "Темп • " + (prefs.getInt("pace", 97)) + " %",
            () ->
                new AlertDialog.Builder(this)
                    .setTitle("Скорость речи")
                    .setItems(
                        new String[] {
                          "Спокойно · 85 %", "Мягко · 97 %", "Обычно · 100 %", "Быстрее · 110 %"
                        },
                        (d, k) -> {
                          Speech.stop();
                          prefs.edit().putInt("pace", new int[] {85, 97, 100, 110}[k]).apply();
                          Speech.tune(this);
                          voicePage = true;
                          page(2);
                          Speech.speak("Привет! Я Зара. Так звучит мой голос.");
                        })
                    .show());
        items.addView(
            label(
                "Выбран голос • "
                    + (Speech.local()
                        ? "Бая · Silero"
                        : "Android · "
                            + (Speech.ready
                                ? prefs.getString("voice", "русский")
                                : "голос не установлен")),
                14,
                accent));
        add(
            "Проверить голос Зары",
            () -> {
              if (!Speech.local() && !Speech.ready) {
                VoicePack.choose(this);
                return;
              }
              Baya.log("Preview tap");
              Speech.speak("Привет, Виталий! Я Зара. Я рядом и готова помочь.");
            });
        add(
            "Прочитать свой текст",
            () -> {
              if (!Speech.local() && !Speech.ready) {
                VoicePack.choose(this);
                return;
              }
              EditText line = new EditText(this);
              line.setHint("Введите фразу для озвучки");
              line.setFilters(
                  new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(600)});
              new AlertDialog.Builder(this)
                  .setTitle("Проверить произношение")
                  .setView(line)
                  .setPositiveButton(
                      "Слушать",
                      (d, i) -> {
                        String words = line.getText().toString().trim();
                        if (!words.isEmpty()) {
                          Baya.log("Custom tap");
                          Speech.speak(words);
                        }
                      })
                  .setNegativeButton("Отмена", null)
                  .show();
            });
        add(
            "Голоса без интернета",
            () -> {
              String[] choices = new String[Speech.voices.size() + 1];
              choices[0] = "Бая · Silero";
              for (int v = 0; v < Speech.voices.size(); v++)
                choices[v + 1] = Speech.voices.get(v).getName();
              new AlertDialog.Builder(this)
                  .setTitle("Русский голос")
                  .setItems(
                      choices,
                      (d, index) -> {
                        Speech.stop();
                        if (index == 0 && !VoicePack.installed(this)) {
                          VoicePack.choose(this);
                          return;
                        }
                        prefs.edit().putBoolean("baya", index == 0).apply();
                        if (index > 0) Speech.select(this, index - 1);
                        voicePage = true;
                        page(2);
                        Speech.speak("Привет! Так звучит мой голос.");
                      })
                  .show();
            });
      }
      add(
          "Настройки синтеза Android",
          () -> {
            reload = true;
            launch(new Intent("com.android.settings.TTS_SETTINGS"));
          });
      items.addView(
          label(
              "Бая · Silero Team v5_6_ru. Отдельный голосовой пакет CC BY-NC-SA 4.0. Только для"
                  + " некоммерческого использования.",
              14,
              0xffbbbbbb));
      add(
          "Сохранить историю в файл",
          () ->
              new AlertDialog.Builder(this)
                  .setMessage("Все чаты сохранятся открытым текстом в JSON. Выберите личную папку.")
                  .setPositiveButton("Выбрать папку", (d, i) -> exportChats())
                  .setNegativeButton("Отмена", null)
                  .show());
      add(
          "Очистить все чаты",
          () ->
              new AlertDialog.Builder(this)
                  .setMessage("Удалить текущую и сохранённые беседы?")
                  .setPositiveButton(
                      "Удалить",
                      (d, i) -> {
                        if (Chat.busy) {
                          toast("Дождитесь ответа");
                          return;
                        }
                        Speech.stop();
                        prefs.edit().remove("archive").remove("history").apply();
                        history = new JSONArray();
                        page(0);
                      })
                  .setNegativeButton("Отмена", null)
                  .show());
      return;
    }
    if (n == 0) render();
    else {
      items.addView(label("Управление", 23, -1));
      add("Поиск в YouTube", () -> youtube(input.getText().toString()));
      for (String t :
          new String[] {
            "Открой камеру",
            "Открой Телеграм",
            "Открой Ютуб",
            "Открой Хром",
            "Открой часы",
            "Открой WhatsApp"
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
    ImageButton mic = new ImageButton(this);
    mic.setImageResource(getResources().getIdentifier("mic", "drawable", getPackageName()));
    mic.setBackground(bg(grey));
    mic.setMinimumWidth(dp(48));
    mic.setMinimumHeight(dp(48));
    mic.setOnClickListener(v -> listen(true));
    mic.setContentDescription("Голосовой ввод");
    compose.addView(mic);
    compose.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
    send =
        button(
            "↑",
            () -> {
              if (page == 0 && chatRequest) {
                Speech.stop();
                Brain.interrupt();
                return;
              }
              submit(input.getText().toString(), false);
            });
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
    playback.clear();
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
      if (j % 2 == 1) {
        int index = j;
        TextView audio =
            button(
                "▷  Слушать",
                () -> {
                  if (Speech.playing == index) {
                    Speech.stop();
                    return;
                  }
                  if (!Speech.ready && !Speech.local()) {
                    voicePage = true;
                    toast("Выберите русский офлайн-голос");
                    page(2);
                    return;
                  }
                  Baya.log("Listen tap");
                  Speech.speak(t.getText().toString(), index);
                });
        playback.put(index, audio);
        audio.setTextSize(13);
        audio.setTextColor(0xffbdbdc7);
        audio.setBackground(null);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(-2, -2);
        ap.gravity = Gravity.START;
        items.addView(audio, ap);
      }
    }
    liveText = label(partial, 16, -1);
    liveText.setGravity(Gravity.START);
    liveText.setVisibility(partial.isEmpty() ? View.GONE : View.VISIBLE);
    items.addView(liveText, -1, -2);
    scroll.post(() -> scroll.fullScroll(130));
  }

  boolean sound() {
    return prefs.getBoolean("sound", true);
  }

  void save() {
    prefs.edit().putString("history", history.toString()).apply();
  }

  void submit(String raw, boolean voice) {
    String t = raw.trim();
    if (t.isEmpty()) return;
    long ticket = Speech.begin(voice);
    Listen.pending = null;
    if (page == 1) {
      command(t);
      return;
    }
    if (Chat.busy) {
      toast("Подождите ответа");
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
    Brain.cancel = false;
    if (fast != null) {
      reply(fast, ticket);
      return;
    }
    Brain.cancel = false;
    chatRequest = true;
    new Thread(
            () -> {
              try {
                String a =
                    Brain.answer(
                        this,
                        history,
                        value -> {
                          partial = value;
                          if (voice)
                            h.post(
                                () -> {
                                  if (visible && page == 0 && !Brain.cancel)
                                    Speech.update(ticket, value, history.length(), false);
                                });
                        });
                h.post(() -> reply(a, ticket));
              } catch (Exception e) {
                Brain.close();
                h.post(
                    () -> {
                      Speech.cancel(ticket);
                      history.remove(history.length() - 1);
                      partial = "";
                      Chat.busy = false;
                      chatRequest = false;
                      Main target = active == null ? this : active;
                      if (target.page == 0 && target.input.length() == 0) target.input.setText(t);
                      else if (target.drafts[0].isEmpty()) target.drafts[0] = t;
                      target.refresh();
                      target.toast(
                          Brain.cancel
                              ? "Ответ остановлен"
                              : "Не удалось получить ответ. Повторите запрос.");
                    });
              }
            })
        .start();
  }

  void reply(String a, long ticket) {
    chatRequest = false;
    partial = "";
    Chat.busy = false;
    history.put(Chat.msg("assistant", a));
    while (history.length() > 120) {
      history.remove(0);
      history.remove(0);
    }
    save();
    render();
    if (active != null && active != this) active.refresh();
    if (visible && page == 0 && !Brain.cancel) Speech.answer(this, ticket, a, history.length() - 1);
  }

  void launch(Intent i) {
    try {
      startActivity(i);
    } catch (Exception e) {
      toast("Приложение недоступно");
    }
  }

  void youtube(String raw) {
    EditText e = new EditText(this);
    e.setSingleLine(true);
    e.setHint("Что найти?");
    e.setText(raw.trim());

    new AlertDialog.Builder(this)
        .setTitle("Поиск в YouTube")
        .setMessage("При нажатии «Искать» запрос откроется в YouTube или браузере. Нужен интернет.")
        .setView(e)
        .setPositiveButton(
            "Искать",
            (d, w) -> {
              String q = e.getText().toString().trim();
              if (q.isEmpty() || q.length() > 250) {
                toast("Введите от 1 до 250 символов");
                return;
              }
              Intent intent =
                  new Intent(
                          Intent.ACTION_VIEW,
                          Uri.parse("https://www.youtube.com/results")
                              .buildUpon()
                              .appendQueryParameter("search_query", q)
                              .build())
                      .setPackage("com.google.android.youtube");
              if (intent.resolveActivity(getPackageManager()) == null) {
                intent.setPackage(null);
                launch(intent);
                return;
              }

              launch(intent);
            })
        .setNegativeButton("Отмена", null)
        .show();
  }

  void command(String t) {
    String query = Commands.search(t);
    if (query != null) {
      youtube(query);
      return;
    }

    String pkg = Commands.app(t);
    if (pkg != null) {
      launch(getPackageManager().getLaunchIntentForPackage(pkg));
      return;
    }
    switch (Commands.clean(t)) {
      case "открой камеру":
        launch(new Intent("android.media.action.STILL_IMAGE_CAMERA"));
        break;
      case "открой часы":
        launch(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS));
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
    else if (!Listen.canNotify(this)) notificationHelp();
    else toast("Разрешения настроены. Микрофон включается отдельно.");
  }

  public void onRequestPermissionsResult(int code, String[] p, int[] result) {
    if (code == 10) {
      if (result.length > 0 && result[0] == 0) listen(true);
      return;
    }
    if (result.length > 0 && result[0] == 0) permissions();
    else toast("Доступ не предоставлен. Текстовый чат доступен.");
  }

  void notificationHelp() {
    new AlertDialog.Builder(this)
        .setTitle("Фоновый режим выключен")
        .setMessage(
            "Для фоновой работы нужно видимое уведомление «Микрофон Зары». Проверьте настройки"
                + " уведомлений.")
        .setPositiveButton(
            "Уведомления",
            (d, w) ->
                launch(
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())))
        .setNegativeButton("Отмена", null)
        .show();
  }

  void confirmListening() {
    if (Listen.live != null) {
      listen(false);
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("Слушать «Зара» в фоне?")
        .setMessage(
            "Даже в другом приложении микрофон будет обрабатывать речь на устройстве. Записи звука"
                + " не сохраняются. После активации распознанный вопрос и ответ останутся в"
                + " истории. Для остановки нажмите «Выключить» в уведомлении. При блокировке"
                + " телефона микрофон отключится.")
        .setPositiveButton("Включить", (d, w) -> listen(false))
        .setNegativeButton("Отмена", null)
        .show();
  }

  void listen(boolean once) {
    Speech.stop();
    Listen.pending = null;
    Intent i = new Intent(this, Listen.class);
    if (!once && Listen.live != null) {
      stopService(i);
      Speech.stop();
      return;
    }
    if (once && !granted("RECORD_AUDIO")) {
      requestPermissions(new String[] {"android.permission.RECORD_AUDIO"}, 10);
      return;
    }
    if (!granted("RECORD_AUDIO")
        || (!once && Build.VERSION.SDK_INT >= 33 && !granted("POST_NOTIFICATIONS"))) {
      permissions();
      return;
    }
    if (!once && !Listen.canNotify(this)) {
      notificationHelp();
      return;
    }
    if (once && Listen.live != null) {
      if (Listen.live.once) {
        stopService(i);
        return;
      }
      Listen.live.manual();
      return;
    }

    try {
      startForegroundService(i.putExtra("once", once));
    } catch (RuntimeException restricted) {
      toast("Откройте Зару и проверьте разрешение микрофона");
    }
  }

  Runnable tick =
      new Runnable() {
        public void run() {
          if (!visible) return;
          stopAudio.setVisibility(!Speech.audible() ? View.GONE : View.VISIBLE);
          if (page == 0)
            for (Map.Entry<Integer, TextView> e : playback.entrySet()) {
              String label = e.getKey() == Speech.playing ? "■  Стоп" : "▷  Слушать";
              if (!label.contentEquals(e.getValue().getText())) e.getValue().setText(label);
            }
          if (page == 0 && send != null) {
            String expected = chatRequest ? "■" : "↑";
            if (!expected.contentEquals(send.getText())) {
              send.setText(expected);
              send.setContentDescription(chatRequest ? "Остановить ответ" : "Отправить");
            }
          }
          if (page == 0
              && liveText != null
              && !partial.isEmpty()
              && !partial.contentEquals(liveText.getText())) {
            boolean bottom = !scroll.canScrollVertically(1);
            liveText.setText(partial);
            liveText.setVisibility(View.VISIBLE);
            if (bottom) scroll.post(() -> scroll.fullScroll(130));
          }
          if ((page == 2
                  && (downloading != Fetch.running
                      || listening != (Listen.live != null)
                      || tts != Speech.ready))
              || installed != Fetch.model(Main.this).exists()) {
            if (page == 2 && tts != Speech.ready) voicePage = true;
            page(page);
          }
          String s =
              Chat.busy
                  ? (partial.isEmpty() ? "Зара думает…" : "")
                  : !Listen.status.isEmpty()
                      ? Listen.status
                      : Fetch.running || page == 2 ? Fetch.status : "";
          if (Listen.live != null) s = (s.isEmpty() ? "Микрофон включён" : s) + "  •  Выключить";
          if (VoicePack.importing.get()) s = VoicePack.status;
          info.setText(s);
          info.setVisibility(s.isEmpty() ? 8 : 0);
          if (Listen.pending != null
              && (Chat.busy || SystemClock.elapsedRealtime() - Listen.pendingTime > 2500))
            Listen.pending = null;
          if (!Chat.busy && Listen.pending != null) {
            String q = Listen.pending;
            Listen.pending = null;
            if (page == 2) page(0);
            if (page == 1) {
              input.setText(q);
              input.setSelection(input.length());
              toast("Проверьте команду и нажмите стрелку.");
            } else submit(q, true);
          }
          h.postDelayed(this, 350);
        }
      };

  protected void onResume() {
    super.onResume();
    active = this;
    if (reload) {
      reload = false;
      Speech.restart(this);
      if (page == 2) {
        voicePage = true;
        page(2);
      }
    } else if (!Speech.ready) Speech.refresh(this);
    visible = true;
    if (!Chat.busy) refresh();
    h.post(tick);
  }

  protected void onPause() {
    active = null;
    visible = false;
    Speech.stop();
    Listen.pending = null;
    if (Listen.live != null && Listen.live.once) stopService(new Intent(this, Listen.class));
    h.removeCallbacks(tick);
    super.onPause();
  }

  public void onBackPressed() {
    if (drawer != null) drawer.close(null);
    else if (page != 0) page(0);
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
