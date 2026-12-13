# OpenWatch

Независимый Android-клиент для дешёвых китайских смарт-часов, которые работают с приложением
**HryFine** (пакет `com.lianhezhuli.hyfit`). Проект вырос из обратной разработки BLE-протокола
и не использует облако, аккаунты, рекламу или телеметрию.

Рабочее устройство: часы-копия Apple Watch Series 10 (46 мм, розовое золото), рекламное имя
`Watch 10 Pro Max`, приложение HryFine.

## Статус

Версия **0.1.0**. Debug APK собран и проверен на реальных часах:
`dist/OpenWatch-0.1.0-debug.apk` (18 МБ, SHA-256
`357350fcae396392fd6695ec3dc9ad6d6d1e249722ada0a8624861a6befe1b8f`).

Подтверждено 2026-12-14 на рутированном TECNO KM4 (Android 15) с HCI-логом:

- подключение к `Watch 10 Pro Max`;
- заряд 59% (`180F/2A19`);
- прошивка V1.3, проект `E39B_X8-ZJB_WB[Watch 10 Pro Max]_SStyle1_240x296_HryFine`;
- синхронизация времени, вибрация, тестовое уведомление (ACK).

Честные ограничения: часы не отдают блок возможностей (`19/00` — ACK без данных) и список
циферблатов (`0F/01` — без ответа); здоровье и активность остаются сырыми данными.
Основной телефон владельца не тестировался после финальных правок.

Подробности: [docs/limitations.md](docs/limitations.md) и [docs/PROJECT_LOG.md](docs/PROJECT_LOG.md).

## Возможности

- Поиск BLE-устройств, подключение, автоподключение, переподключение с ограничением попыток.
- Заряд и стандартная информация GATT.
- Синхронизация времени.
- Поиск часов (вибрация).
- Пересылка уведомлений и входящих звонков (через NotificationListenerService).
- Язык часов, 12/24-часовой формат, цель по шагам.
- Чтение блока возможностей прошивки, версии/проекта, списка циферблатов.
- Экспериментальный запуск сенсора пульса и запрос активности с показом сырых данных.
- Диагностический журнал с экспортом.
- Русский и английский интерфейс, тёмная тема Material 3.

Полная таблица: [docs/supported-features.md](docs/supported-features.md).

## Архитектура

```
app (Compose, DataStore, сервисы)
 └── bluetooth (GATT, сканер, менеджер соединения)
      └── protocol (кадры, команды, парсеры, очередь) ──> core (модели, WatchDevice)
```

Протокол и модели не зависят от Android, поэтому тесты идут на JVM. Подробнее:
[docs/architecture.md](docs/architecture.md).

## Сборка

```bash
./gradlew :protocol:test
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Требования и установка SDK: [docs/building.md](docs/building.md).

## Быстрая проверка протокола без телефона

```bash
python3 -m venv .venv
.venv/bin/pip install -r tools/requirements.txt
.venv/bin/python tools/hry_probe.py --list
.venv/bin/python tools/hry_probe.py --name "Watch 10"
```

Инструмент отправляет только безопасные запросы. Перед запуском отключите Bluetooth на
телефоне с HryFine: большинство таких часов держат только одно соединение.

## Документация

- [Архитектура](docs/architecture.md)
- [Исследование протокола](docs/protocol-research.md)
- [Поддерживаемые функции](docs/supported-features.md)
- [Тестирование](docs/testing.md)
- [Сборка и установка](docs/building.md)
- [Ограничения](docs/limitations.md)
- [Журнал проекта](docs/PROJECT_LOG.md)
- [План работ](docs/ROADMAP.md)

## Приватность и безопасность

- Нет `INTERNET`, сторонних SDK и аналитики.
- Уведомления, настройки и журнал остаются на телефоне.
- `allowBackup=false`.
- Команды сброса, прошивки, OTA и привязки отсутствуют в коде.
- BLE-протокол HryFine не шифрует прикладные данные; это ограничение самого устройства.

## Лицензия

MIT. См. [LICENSE](LICENSE).

## Благодарности

Протокол восстановлен по открытым исследованиям:
`InsertX2k/hryfine_ultra3_com_protocol`, `jsphu/polosmart-pbs163-ble`,
`develmts/Jieli-watch-research`, обсуждению Gadgetbridge #6849. Проект не связан с HryFine,
LHZL и производителем часов.
