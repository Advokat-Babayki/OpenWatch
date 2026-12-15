# Сборка и установка

## 1. Требования

- JDK 17 или новее (проверено на OpenJDK 21).
- Android SDK Platform 35 и Build-Tools 35.0.0.
- Gradle не обязателен: используется wrapper 8.9.
- Свободное место: около 3 ГБ с кэшем зависимостей.
- Linux, macOS или Windows.

## 2. Установка Android SDK (Linux, без root)

```bash
mkdir -p ~/Android/Sdk/cmdline-tools
cd /tmp
curl -LO https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
unzip -q commandlinetools-linux-13114758_latest.zip -d ~/Android/Sdk/cmdline-tools-tmp
mv ~/Android/Sdk/cmdline-tools-tmp/cmdline-tools ~/Android/Sdk/cmdline-tools/latest
rm -rf ~/Android/Sdk/cmdline-tools-tmp

export ANDROID_HOME=$HOME/Android/Sdk
yes | $ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager --licenses
$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager \
  "platform-tools" "platforms;android-35" "build-tools;35.0.0"
```

В корне проекта создайте `local.properties`:

```properties
sdk.dir=/home/ВАШ_ПОЛЬЗОВАТЕЛЬ/Android/Sdk
```

Файл уже добавлен в `.gitignore`.

NixOS: SDK можно поставить и через `nix-shell`, но путь должен быть указан в
`local.properties`. Системную конфигурацию проект не меняет.

## 3. Сборка

```bash
cd OpenWatch
./gradlew :protocol:test
./gradlew :app:assembleDebug
```

Debug APK:

```
app/build/outputs/apk/debug/app-debug.apk
```

Release-сборка (без подписи):

```bash
./gradlew :app:assembleRelease
```

Для установки подпишите APK своим ключом (`apksigner`) или соберите debug.
R8 включён в release; правила — `app/proguard-rules.pro`.

## 4. Установка

По USB с включённой отладкой:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Или скопируйте APK на телефон и откройте файл, разрешив установку из неизвестных источников.

После первого запуска:

1. Разрешите Bluetooth (Android 12+ — «Устройства поблизости»).
2. Разрешите уведомления (Android 13+), иначе foreground-уведомление будет скрыто.
3. Для пересылки уведомлений откройте «Уведомления» → «Открыть настройки» и включите
   OpenWatch в списке доступа к уведомлениям.
4. Отключите Bluetooth на телефоне, где открыт HryFine, иначе часы не примут второе соединение.

## 5. Проверка

```bash
./gradlew :protocol:test
adb shell pm list packages | grep openwatch
adb logcat -s OpenWatch
```

Логи приложения пишутся в файл
`/sdcard/Android/data/com.openwatch.app/files/openwatch.log` (до 1 МБ) и доступны через ADB.
Единственный сетевой запрос — Open-Meteo для погоды (передаётся только название города).

## 6. Частые проблемы

| Симптом | Причина | Решение |
|---|---|---|
| `SDK location not found` | нет `local.properties` | указать `sdk.dir` |
| `Failed to install ... build-tools` | не приняты лицензии | `sdkmanager --licenses` |
| `Unsupported class file major version` | старый JDK | JDK 17+ |
| Часы не находятся | подключены к телефону | выключить Bluetooth на телефоне |
| Подключение таймаутит | часы заняты или далеко | поднести, разбудить, перезапустить Bluetooth |
| Уведомления не приходят | нет доступа | включить Notification access |
| Сборка падает на зависимостях | нет сети | кэш Gradle или прокси |
