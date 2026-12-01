# Иврит с нуля — Android-приложение

Тот же тренажёр, что и в `ivrit/`, упакованный в нативное Android-приложение (Kotlin + WebView). Работает полностью офлайн: интернет не нужен ни при сборке (кроме загрузки зависимостей Gradle), ни при использовании.

## Сборка через Android Studio (самый простой путь)

1. Установи **Android Studio** (2024.2 или новее). JDK 17 входит в состав Studio.
2. `File → Open…` → выбери папку `ivrit-android`.
3. Дождись окончания **Gradle Sync** (первый раз скачаются зависимости).
4. Подключи телефон с включённой отладкой по USB или запусти эмулятор.
5. Нажми зелёную стрелку **Run 'app'**.

Готовый APK без запуска: `Build → Build Bundle(s) / APK(s) → Build APK(s)`.
Файл появится по пути:

```
app/build/outputs/apk/debug/app-debug.apk
```

Просто скопируй его на телефон и открой — Android предложит установить (нужно разрешить установку из неизвестных источников).

## Сборка из командной строки

Нужны JDK 17 и Android SDK с установленным platform 35 и build-tools.

```bash
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew assembleDebug
```

## Что внутри

- `app/src/main/assets/` — копия веб-приложения: `index.html`, `data.js`, `audio.js`, `app.js`, `styles.css` и 95 MP3 в `audio/`.
- `MainActivity.kt` — WebView + `WebViewAssetLoader`. Файлы отдаются под адресом `https://appassets.androidplatform.net/assets/`, поэтому `localStorage` и аудио работают так же, как в обычном браузере.
- Кнопка «назад» сначала возвращает по вкладкам приложения, и только потом закрывает экран.
- Разрешения INTERNET не требуется: все запросы перехватываются локально.

## Как обновить содержимое

Отредактируй файлы в `app/src/main/assets/` (например, добавь слова в `data.js`) или скопируй обновлённые файлы из `../ivrit/`, затем пересобери APK.

Если меняешь список произносимых строк, пересоздай аудио:

```bash
cd ../ivrit && python3 generate_audio.py
```

После этого скопируй `audio.js` и папку `audio/` в `app/src/main/assets/`.

## Пакет

`applicationId = com.example.ivrit`, `minSdk = 24` (Android 7.0), `targetSdk = 34`.
