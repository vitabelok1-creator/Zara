# Zara 1.0.0 — phone test plan

Test on the target Xiaomi device after installing the debug APK.

## A. First launch
- [ ] App opens and displays the dark Z screen.
- [ ] Grant microphone permission.
- [ ] Tap «СЛУШАТЬ» and test «Открой YouTube».
- [ ] Test «Найди видео про Rust».
- [ ] Confirm unsupported commands return a clear explanation.

## B. Background wake phrase
- [ ] Tap «ФОН» while Zara is visible.
- [ ] Allow the notification permission.
- [ ] On first start, wait for the Russian Vosk model to download.
- [ ] Confirm the ongoing notification says Zara is listening.
- [ ] Press Home, say «Зара», then say a short command.
- [ ] Confirm the notification shows the captured command.
- [ ] Tap the notification and confirm Zara opens and processes the command.
- [ ] Stop listening using the notification action and confirm the notification disappears.

## C. Accessibility
- [ ] Open Zara settings and tap «Настройки доступности».
- [ ] Enable Zara in Android Accessibility settings.
- [ ] In a safe test app, focus a text field and say «Введи тест».
- [ ] Say «Прокрути вниз» and «Прокрути вверх».
- [ ] Say «Назад».
- [ ] Test «Нажми ...» on a visible, non-sensitive button.

## D. Floating panel
- [ ] Enable «ОКНО» and grant overlay permission.
- [ ] Confirm the panel appears above another app.
- [ ] Move, collapse, expand, and close it.
- [ ] Confirm the notification stop action removes the panel.

## E. Xiaomi reliability
- [ ] Check whether the listener survives screen-off for 5–10 minutes.
- [ ] Check whether the listener survives switching between apps.
- [ ] Review Settings → Apps → Zara → Autostart / Battery saver if Android stops it.
- [ ] Observe battery drain and false wake-ups over a normal day.

Do not test sending, deleting, purchasing, or payment commands; those actions are intentionally blocked in this release.
