# V Band (Xincore) — разбор приложения и протокола Jieli

Начальный разбор APK, 25.12.2026. Живого подключения к часам ещё не было: всё ниже — из
статического разбора APK (strings, манифест, ресурсы, androguard/дексы). Где вывод
косвенный, это помечено словом «гипотеза».

## 1. Приложение

- Пакет `com.xincore.tech.app`, versionName `1.2.1_68` (versionCode 468), minSdk 24,
  targetSdk 36. 3 dex (~26 МБ), 3084 своих класса, APK 115 788 534 байт (APKPure).
- QR с экрана часов ведёт на `app.xincore-tech.com/vband` (Xincore, 新蕊).
- Внутри встроен Jieli SDK:
  - `com.jieli.jl_rcsp` v0.7.2 (408 классов, ядро RCSP и логика часов);
  - `com.jieli.jl_bt_ota` v1.10.0 (OTA), `com.jieli.jl_fatfs` v1.13.1, `jl_filebrowse`,
    `jl_bmp_convert`;
  - нативные: `libjl_auth.so`, `libjl_ota_auth.so`, `libjl_pack_format.so`,
    `libjl_fatfs.so`, `libjl_crc.so`, `libjl_opus.so`, `libjl_speex.so`,
    `libjl_bmp_convert.so`.
- Свой слой: `com.xincore.tech.app.bleMoudle.*` (`NpBleManager`, `BleDataProcessor`,
  `BleUUIDCfg`, `MyDeviceFilter`), `activity.home.dialLibrary.JieLiWatch.WatchManager`
  (циферблаты/авторизация через `RcspAuth`), `activity.home.OtaManager`.
- Чипы из констант SDK (`JLChipFlag`): `JL_CHIP_FLAG_695X_WATCH=8`, `701X_WATCH=9`,
  `707N_WATCH=13`; тип устройства `JL_DEVICE_TYPE_WATCH=5`. Приложение поддерживает и
  другие чипы (колонки/наушники), для часов — семейство AC695/AC701/AC707.

## 2. BLE-транспорт

- Фильтр сканирования (`MyDeviceFilter`): строки `FF1600`, `FF7800`, `03021218`,
  `1600AE`. Гипотеза: это шаблоны advertising data / manufacturer data / имени; на
  живых часах надо посмотреть, что реально приходит в advertising.
- GATT: в SDK есть UUID `0000AE00` (сервис), `0000AE01` (write), `0000AE02` (notify) —
  стандартный транспорт Jieli RCSP. В приложении также `BleUUIDCfg` с полями
  `U_SER/U_write/U_notify` и `CHAT_serviceUUID/CHAT_U_write/CHAT_U_notify` (вторая
  линейка устройств, к нашим часам скорее всего не относится).
- MTU: BLE 20..509, RCSP MTU по умолчанию 530; команда `CMD_SETTINGS_COMMUNICATION_MTU=209`.
- Устройство считается Jieli по флагу `isJieLi` (`SharedPreferencesJieLi`).

## 3. RCSP: кадры, константы, команды

Константы из `com.jieli.jl_rcsp.constant.RcspConstant`:

- префиксы кадра: `PREFIX_FLAG_FIRST=0xFE`, `SECOND=0xDC`, `THIRD=0xBA`;
  `END_FLAG=0xEF`;
- пакет (`BasePacket`): `type` (`TYPE_COMMAND=1`), `opCode`, `opCodeSn`, `status`,
  `hasResponse` (`FALG_HAVE_RESPONSE=1`), `paramLen`, `paramData`;
- флаги параметров (`CommandBase`): `FLAG_NO_PARAMETER_AND_RESPONSE=0`,
  `FLAG_HAVE_PARAMETER_NO_RESPONSE=1`, `FLAG_HAVE_PARAMETER_AND_RESPONSE=2`,
  `FLAG_NO_PARAMETER_HAVE_RESPONSE=3`;
- коды результата: `RESULT_SUCCESS=0`, `RESULT_CRC_ERROR=1`, `RESULT_SEQ_ERROR=2`,
  `RESULT_TYPE_ERROR=3`, `RESULT_WAY_ERROR=4`, `RESULT_DATA_LEN_ERROR=5`,
  `RESULT_IO_EXCEPTION=6`, `RESULT_MISS_CONFIGURE=7`, `RESULT_UNKNOWN=255`;
- авторизация: класс `RcspAuth` + `libjl_auth.so` (`JL_RCSP_LIB="jl_auth"`),
  `BluetoothOption.setUseDeviceAuth`.

Коды команд (`com.jieli.jl_rcsp.constant.Command`), основные:

| Код | Имя | Код | Имя |
|---|---|---|---|
| 1 | CMD_DATA | 160 | CMD_GET_HEALTH_DATA |
| 2 | CMD_GET_TARGET_FEATURE_MAP | 161 | CMD_APP_PUSH_INFO_DATA_TO_DEVICE |
| 3 | CMD_GET_TARGET_INFO | 162 | CMD_DEVICE_PUSH_INFO_DATA_TO_APP |
| 7 | CMD_GET_SYS_INFO | 163 | CMD_DEVICE_PUSH_SENSOR_LOG_TO_APP |
| 8 | CMD_SET_SYS_INFO | 164 | CMD_NFC_OPERATION |
| 10 | CMD_PHONE_CALL_REQUEST | 165 | CMD_HEALTH_SETTING |
| 12/13 | START/STOP_FILE_BROWSE | 166 | CMD_SPORTS_INFO_STATUS_SYNC |
| 14 | CMD_FUNCTION | 192 | CMD_ADV_SETTINGS |
| 15/16 | LRC_GET_START/STOP | 193 | CMD_ADV_GET_INFO |
| 22/23 | START/STOP_FILE_TRANSFER | 194 | CMD_ADV_DEVICE_NOTIFY |
| 24 | CMD_NOTIFY_FILE_TRANSFER_OP | 196 | CMD_ADV_DEV_REQUEST_OPERATION |
| 25 | CMD_SEARCH_DEVICE | 208 | CMD_NOTIFY_DEVICE_APP_INFO |
| 26 | CMD_EXTERNAL_FLASH_IO_CTRL | 209 | CMD_SETTINGS_COMMUNICATION_MTU |
| 27..30 | большие файлы (циферблаты/ресурсы) | 212 | CMD_GET_DEV_MD5 |
| 31..36 | файлы: browse/delete/format/read | 214 | CMD_GET_EXTERNAL_FLASH_MSG |
| 37 | CMD_RTC_EXPAND | 216 | CMD_SET_DEVICE_STORAGE |
| 38 | CMD_BATCH | 217 | CMD_GET_DEVICE_CONFIG_INFO |
| 39 | CMD_DEV_PARAM_EXTEND | 225..232 | OTA (offset/inquire/enter/exit/block/reboot/...) |
| 40 | CMD_SMALL_FILE_TRANSFER | 240 | CMD_CUSTOM |
| 41 | CMD_READ_ERROR_MSG | 242 | CMD_NOTIFY_FILE_STRUCTURE_CHANGE |
| 48 | CMD_DATA_TRANSFER | 255 | CMD_EXTRA_CUSTOM |
| 49 | CMD_QUERY_CONNECTED_PHONE_BT_INFO | | |
| 50 | CMD_AI_OPERATE | | |
| 51 | CMD_PUBLIC_SETTINGS | | |

Параметры — LTV (LTV-упаковка: `RcspUtil.packLTVPacket/packLTVPacket2`,
`DataUtil.parseLTVData/parseLTVData2`, модель `LtvBean`; тип+длина+значение).

## 4. Операции над часами (IWatchOp / WatchOpImpl)

Методы `IWatchOp` (то, что SDK умеет для часов):

- конфигурация: `requestDeviceConfigure`, `getWatchConfigure`, `requestDevicePower`;
- уведомления: `pushMessageInfo`, `removeMessageInfo`, `getWatchMessage`
  (`NotificationMsg`: op `PUSH=0`/`REMOVE=1`, appName, title, content, time, flag);
- погода: `syncWeatherInfo` (`PushInfoDataToDeviceCmd.Weather`: city, province,
  temperature, humidity, weather, windDirection, windPower, time);
- циферблаты/ресурсы: `listWatchList`, `getCurrentWatchInfo`, `setCurrentWatchInfo`,
  `getWatchFileSize`, `openWatchFile`, `getWatchSysLeftSize`, `updateWatchResource`,
  `jumpToUpdateResource`, `writeResourceOTAFlag`, `getCustomWatchBgInfo`,
  `enableCustomWatchBg`;
- файлы: `createWatchFile`, `deleteWatchFile`, `replaceWatchFile`, `cancelTransfer`;
- прочее: `registerOnWatchCallback`, `release`; `sendRcspCommand` — произвольная команда.

Модели конфигурации (`WatchConfigure`):

- `FunctionOption`: `isSupportAlarmSetting`, `isSupportContacts`,
  `isSupportDialExpandInfo`, `isSupportFileBrowse`, `isSupportMessageSync`,
  `isSupportMusicTransfer`, `isSupportNetworkModule`, `isSupportPlatformInfo`,
  `isSupportSearchDevice`, `isSupportWeatherSync`, `isSupportAICloud`,
  `isSupportAIDial`;
- `NecessaryFunc`: `isSupportOTA`, `isSupportResourceUpdate`, `isSupportDialBrowse`,
  `isSupportDialOp`, `isSupportDialSwitch`;
- `SystemSetup`: `isSupportDNDMode`, `isSupportScreenSetting`,
  `isSupportVibrationSetting`, `isSupportExerciseSetting`,
  `isSupportBtDisconnectSetting`;
- `SportHealthConfigure` — типы `GSENSOR=0`, `RATE=1`, `BLOOD_OXYGEN=2`, `ALTITUDE=3`,
  `GPS=4`, `SPORT_MODE=254`, `COMBINE=255`; флаги `isEnableSportStep`, `isOpen`,
  `isSupportCount/InDoor/OutDoor/Record`, `isOpen` для SpO2.

Здоровье / настройки (`AttrAndFunCode`, `HealthSettingCmd`):

- типы данных `CMD_GET_HEALTH_DATA`: `HEART_RATE=0`, `AIR_PRESSURE=1`, `ALTITUDE=2`,
  `STEP=3`, `PRESSURE=4`, `BLOOD_OXYGEN=5`, `TRAINING_LOAD=6`,
  `MAX_OXYGEN_UPTAKE=7`, `SPORT_RECOVERY_TIME=8`;
- настройки `CMD_HEALTH_SETTING`: `SENSOR=1`, `SEDENTARY_REMINDER=2`,
  `HEART_RATE_MEASURE=3`, `EXERCISE_HEART_RATE_REMINDER=4`,
  `AUTOMATIC_PRESSURE_DETECTION=5`, `SLEEP_DETECTION=6`, `FALL_DETECTION=7`,
  `LIFT_WRIST_DETECTION=8`, `USER_INFO=9`, `DISCONNECT_REMINDER=10`,
  `BLOOD_OXYGEN_MEASUREMENT_ALERT=11`, `EMERGENCY_CONTACT=12`;
- `LiftWristDetection`: статусы `CLOSE=0`, `ALL_DAY=1`, `CUSTOM_TIME=2`; режимы
  `BRIGHT=0`, `SHAKE=1`; окно start/end hour/min.

## 5. Функции приложения (UI-инвентарь)

Универсальное приложение Xincore (поддерживает много моделей), поэтому список шире, чем
реальные возможности дешёвых часов. Что реально умеют наши часы, покажет
`WatchConfigure`/`FunctionOption` с устройства.

- Устройство: настройки единиц, напоминание о воде, сидячий режим, температура,
  пульс, DND/«не беспокоить», настройки уведомлений, OTA, будильники, контакты,
  локальная музыка, книга (e-book), запись, навигация (AMap), NFC, QR-коды, чаты (LingXi/AI).
- Циферблаты: выбор/дополнительные/свой циферблат (`dialLibrary/JieLiWatch`).
- Здоровье: пульс, HRV, SpO2, давление, сахар/жир/мочевая кислота (калибровки), температура,
  PPG, ЭКГ, стресс, женский календарь, эмоции (в т.ч. «музыка эмоций»), сон, шаги,
  спорт (много режимов: бег, ходьба, велосипед, плавание, баскетбол, футбол, йога...).
- История по дням/неделям/месяцам/годам; режим заботы (родственники), гео-забор,
  местоположение часов, очередь сообщений.
- Экранные настройки `SystemSetup`: DND, экран, вибрация, спорт, отключение BT.

## 6. Что надо подтвердить на живых часах

- Имя/адрес, версия прошивки, `JLChipFlag` (AC695/AC701/AC707 — по `CMD_GET_TARGET_INFO`).
- Реальный GATT: сервис/характеристики (ожидаем AE00/AE01/AE02), MTU.
- Приходит ли `WatchConfigure` и какие флаги `FunctionOption`/`NecessaryFunc`/`SystemSetup`/
  `SportHealthConfigure` включены у этой модели.
- Нужна ли авторизация `RcspAuth` (libjl_auth) для базовых команд.
- Формат кадра RCSP в этой версии SDK (`DataHandlerOld`), сверить с HCI-логом.
- Что из UI-функций V Band реально доступно на этих часах.

## 7. План проверки

1. adb на рутованном телефоне: HCI snoop log + официальное V Band, либо свой BLE-клиент.
2. Захватить подключение: advertising, GATT, handshake/авторизацию, `CMD_GET_TARGET_INFO`,
   `CMD_GET_DEVICE_CONFIG_INFO`/`WatchConfigure`.
3. Снять `WatchConfigure` и зафиксировать точный набор функций устройства.
4. Сверить с HryFine-часами и составить матрицу «функция / HryFine / V Band / OpenWatch».
