# V Band (Xincore) — Jieli RCSP по декомпилу APK

Статический разбор `vband.apk` 1.2.1_68 (jadx 1.5.1, `classes2.dex`/`classes3.dex`).
Живого GATT-обмена с V Band-часами на момент разбора ещё не было; всё ниже — из кода,
неподтверждённые на железе места помечены как гипотезы.

Пути классов — относительно корня декомпила (`sources/...`). Дополнение к
`docs/vband-research.md`, исходный файл не перезаписывает.

## 0. Главное

В приложении два независимых BLE-транспорта, и «базовые» данные идут не через Jieli RCSP:

1. **Основной протокол Xincore/nopointer** — сервис `6E40FC00` (write `6E40FC20`,
   notify `6E40FC21`, read/notify `6E40FC31`). Простые байтовые команды без обёртки:
   время, заряд, шаги, сон, пульс/SpO2/давление, настройки, уведомления, погода,
   история, будильники. Классы: `NpBleManager`, `BleDataProcessor`,
   `DevDataBaleUtils`, `DevDataResolveUtils`, `MsgPushHelper`, `GpsLocationHelper`.
2. **Jieli RCSP** — сервис `0000AE00` (write `0000AE01`, notify `0000AE02`).
   Через него приложение делает только авторизацию `RcspAuth`, `CMD_GET_TARGET_INFO`,
   `CMD_GET_EXTERNAL_FLASH_MSG` и работу с файлами/циферблатами/OTA/записью через
   `WatchManager` (`WatchOpImpl`). Вызовов `WatchOpImpl.syncWeatherInfo`,
   `pushMessageInfo`, `requestDeviceConfigure`, `RequestHealthDataCmd`,
   `HealthSettingCmd`, `GetSysInfoCmd`/`SetSysInfoCmd`/`UpdateSysInfoCmd` в коде
   `com.xincore` нет.

Вывод для OpenWatch: для часов V Band (если они Jieli) ожидать оба сервиса сразу:
`6E40FC00` для основных данных и `AE00` для RCSP-авторизации/циферблатов/OTA.
Живой GATT покажет, какие сервисы реально есть у конкретных часов.

## 1. Jieli: точка входа, UUID, MTU, порядок подключения, RcspAuth (п. а)

### Где создаётся

- `com.xincore.tech.app.activity.home.dialLibrary.JieLiWatch.WatchManager` —
  ленивый синглтон `getInstance()`, создаётся конструктором `new WatchManager()`.
  Наследует `WatchOpImpl` (конструктор `super(1)` — режим watch), а тот —
  `RcspOpImpl`. Отдельного `new RcspOpImpl` в приложении нет: это и есть единственный
  экземпляр RCSP-стека.
- В конструкторе `WatchManager`:
  - `npBleManager.registerConnCallback(this)` и `registerBleEventCallback(this)`;
  - создаётся `mRcspAuth = new RcspAuth(...)` (сразу грузит `libjl_auth.so` и зовёт
    `nativeInit()`, лог «WatchManager===инициализация»);
  - `registerOnWatchCallback(onWatchCallback)`.
- Первый вызов `WatchManager.getInstance()` — из `NpBleManager.loadCfg()` при
  обнаружении сервиса `0000AE00` (а также из `OtaManager`/`DeviceFragment`).

### UUID

Из `com.jieli.jl_bt_ota.constant.BluetoothConstant`:

| Роль | UUID |
|---|---|
| Jieli service | `0000ae00-0000-1000-8000-00805F9B34FB` |
| Jieli write (без response) | `0000ae01-0000-1000-8000-00805F9B34FB` |
| Jieli notify | `0000ae02-0000-1000-8000-00805F9B34FB` |
| Основной сервис приложения | `6E40FC00-B5A3-F393-E0A9-E50E24DCCA9E` |
| Основной write | `6E40FC20-B5A3-F393-E0A9-E50E24DCCA9E` |
| Основной notify | `6E40FC21-B5A3-F393-E0A9-E50E24DCCA9E` |
| Read/notify запись | `6E40FC31-B5A3-F393-E0A9-E50E24DCCA9E` |
| Чат-сервис | `00003802-...`, notify `00004a02-...` |

`BleUUIDCfg.CHAT_U_write = 00002902-...` (это UUID CCCD, а не write-характеристики).

### MTU

- BLE: `RcspConstant.BLE_MTU_MIN = 20`, `BLE_MTU_MAX = 509`,
  `DEFAULT_PROTOCOL_MTU = 530` (дефолт `DeviceStatusManager` для RCSP до обновления).
- `NpBleManager.requestMTU()` для Jieli (`SharedPreferencesJieLi == true`) циклит
  запрос: `lastMtuJL` стартует с 352, при каждом запросе 352→350→351→352, т.е.
  первый запрос — **350**. Для не-Jieli — 240/241/242.
- `WatchManager.onMtuEventBack(device, mtu, status)` ставит `this.MTU = mtu - 6`
  (в конструкторе по умолчанию `MTU = 235`) и вызывает `initCode()` — именно здесь
  стартует авторизация.
- `WatchManager.subcontract(data, isWatch)`: режет сырой буфер на куски по `MTU`
  байт и отправляет их в `NpBleManager.WriteDataJieLi` (AE01) по очереди, только
  когда `isWatch == true` (передача файлов/циферблатов/записей/OTA). Обычные
  RCSP-команды (`isWatch == false`) уходят одним пакетом в AE01.
- RCSP-уровень: `DataHandlerModify` проверяет длину кадра против
  `getMaxCommunicationMtu(device)` (дефолт 530); MTU обновляется ответом
  `CMD_SETTINGS_COMMUNICATION_MTU = 209` (`SettingsMtuCmd`) или атрибутом 13
  `ATTR_TYPE_PROTOCOL_MTU` в ответе `CMD_GET_TARGET_INFO`.

### Порядок подключения

1. Скан с `MyDeviceFilter` (см. раздел 3), выбор устройства, подключение через
   `NpBleManager` (nordicsemi BLE).
2. `NpBleManager.loadCfg()` после `CONNECTED`:
   - пауза 300 мс, обход GATT-сервисов;
   - если найден `0000AE00` → `isJleLiWatch = true`,
     `WatchManager.getInstance().initJL(...)`,
     `SharedPreferencesIsAuthPass.save(false)`, `SharedPreferencesJieLi.save(true)`;
   - `requestMTU()` (для Jieli 350/351/352);
   - включаются нотификации: AE00/AE02 (`UUID_SERVICE/UUID_NOTIFICATION`),
     6E40FC00/6E40FC21 (`U_SER/U_notify`), 3802/4A02 (`CHAT_*`), если есть
     `6E40FC31` — `CH_read`;
   - в `6E40FC00/6E40FC20` (без response) уходят команды основного протокола:
     `[0x14]` заряд, `[0x01,...]` время, `[0x1F]` прошивка, `[0x02,0x01,...]`
     профиль пользователя/цель шагов, чтение настроек `[0x62,2/3/4/5/8]`,
     `[0x03,0x00]` функции устройства, затем с задержкой 500 мс ещё пачка
     (показатели, IMEI, телефон, история тела, инфо циферблата).
3. Ответ MTU → `WatchManager.onMtuEventBack` → `MTU = mtu - 6` → `initCode()` →
   `mRcspAuth.startAuth(remoteDevice)`. `initCode()` берёт MAC из
   `SharedPrefereceDevice.read()`; если устройство не сохранено — авторизация не
   стартует.
4. Успех авторизации → `isAuthPass = true`, `notifyBtDeviceConnection(device, 1)`,
   `SharedPreferencesIsAuthPass.save(true)`.
5. `RcspOpImpl.handleDeviceConnection` → `handleDeviceConnectedEvent` → если
   `DeviceInfo` ещё нет, `syncDeviceInfo()`: отправляется `GetTargetInfoCmd` (id 3)
   с `mask = -1 (0xFFFFFFFF)`, `platform = 0` (`buildGetDeviceInfoCmdForAll()`).
6. Ответ target info → `DeviceInfo` сохранён → `onRcspInit(true)` →
   `WatchOpImpl.handleRcspInit`: если устройство поддерживает внешний flash,
   запрашивается `CMD_GET_EXTERNAL_FLASH_MSG` (214); по `system == 0` создаётся
   `FatFsWatch`, иначе `RcspWatch`; `init()` → `onWatchSystemInit(0)` →
   `WatchManager` через 300 мс вызывает `InitCallback.onInit(true)`.
7. Входящие AE02 уходят в `WatchManager.onBleEventCallbackChanged`: пока
   `!isAuthPass` — только в `mRcspAuth.handleAuthData(...)`; после — в
   `notifyReceiveDeviceData(...)` (RCSP-стек).

### RcspAuth: когда вызывается и что делает

`com.jieli.jl_rcsp.impl.RcspAuth` + нативные методы `libjl_auth.so`
(`nativeInit`, `getRandomAuthData`, `getEncryptedAuthData`, `setLinkKey`).
Криптография внутри `.so` не разбиралась.

- `startAuth(device)` вызывается только из `WatchManager.initCode()` (через
  `onMtuEventBack`; повторно `initJL` может вызвать `initCode` при новом MTU).
- Сразу отправляет raw-команду сброса флага авторизации
  `FEDCBAC00600020001EF` (разбор: `FE DC BA | C0 | 06 | 0002 | 00 01 | EF`).
- Через 500 мс отправляет `getRandomAuthData()` (17 байт, случайные данные) в AE01
  через `WatchManager.sendDataToDevice` → `WriteDataJieLi`.
- `handleAuthData(device, data)` принимает только валидные данные: длина 5 и
  `b[0] == 2`, либо длина 17 и `b[0] == 0/1`.
  - Первый ответ устройства (17 байт, `b[0] == 1`) сравнивается с
    `getEncryptedAuthData(randomData)`; при совпадении отправляется
    `getAuthOkData() = {02 70 61 73 73}` (`\x02pass`).
  - Следующий ответ: если 17 байт с `b[0] == 0` — отправляется
    `getEncryptedAuthData(этот_ответ)`; если равен `{02 70 61 73 73}` — успех.
- Таймаут ожидания 3000 мс, 2 повтора отправки; коды ошибок: 40977 таймаут,
  40978 остановлено, 40979 ошибка отправки, 40980 не совпали данные.
- Итог: по коду приложения **авторизация обязательна для Jieli-ветки**. До
  `onAuthSuccess` RCSP-стек не получает ни одного байта из AE02, а без успеха не
  вызывается `syncDeviceInfo`/watch init. При неудаче `isAuthPass = false`,
  сохраняется `SharedPreferencesIsAuthPass = false`. Проверить на живой прошивке,
  принимает ли она базовые команды без auth, пока нельзя.

## 2. RCSP-кадры: формат, длина, контрольная сумма, MTU (п. б)

Активный обработчик в этой версии SDK — **`DataHandlerModify`**
(`RcspOpImpl.sUseNewDataHandler = true`), он использует
`ParseHelper.packSendBasePacket` для отправки и `BasePacketParse` для приёма.
`DataHandlerOld` помечен `@Deprecated`, включается только если сбросить флаг, но
проводной формат у него тот же (отдельный `findPacketData`).

### Формат кадра

```
FE DC BA | flags | opCode | paramLen (BE16) | payload[paramLen] | EF
```

- `flags`:
  - бит 7 (`0x80`) — `type`: `1` команда от телефона, `0` ответ/событие от часов;
  - бит 6 (`0x40`) — `hasResponse`: `1` ждать ответ;
  - остальные биты не используются.
  (В коде `CHexConver.getBooleanArrayBig` возвращает биты LSB-first, поэтому
  `booleanArrayBig[7]` = бит 7, `[6]` = бит 6.)
- `opCode` — 1 байт, код команды/ответа (см. `com.jieli.jl_rcsp.constant.Command`).
- `paramLen` — 2 байта big-endian, длина `payload`.
- `payload`:
  - `type = 1` (команда): `[opCodeSn] + (opCode==1 ? [xmOpCode] : []) + данные`;
  - `type = 0` (ответ): `[status] + [opCodeSn] + (opCode==1 ? [xmOpCode] : []) + данные`;
  - `paramLen` включает в себя `status`/`sn`/`xmOpCode`, т.е. `4 + paramLen` —
    это длина от `flags` до конца `payload`.
- Общий размер кадра: `paramLen + 8` (3 префикса + flags/opCode/len 4 + payload +
  1 байт `EF`).
- **Контрольной суммы/CRC в кадре нет.** Проверяется только префикс
  `FE DC BA`, длина и завершающий `EF`. `RESULT_CRC_ERROR` относится к передаче
  файлов/больших данных, не к RCSP-кадру.
- Пример (сброс auth из `RcspAuth`):
  `FE DC BA C0 06 00 02 00 01 EF` → flags `C0` (type=1, hasResponse=1),
  opCode `06`, paramLen `2`, payload `[sn=00, data=01]`, конец `EF`.

### Приём и склейка по BLE

- `BasePacketParse` держит общий `ByteArrayOutputStream` для хвостов:
  `findPacketData(maxReceiveMtu, chunk)` дописывает входящий фрагмент к
  накопленному буферу, ищет `FE DC BA`, читает `paramLen`, отбрасывает кадр, если
  `paramLen > mtu - 8` (дефолтный `maxReceiveMtu = 530`), проверяет
  `byte[offset + 4 + paramLen] == EF`; неполный хвост остаётся в буфере до
  следующей нотификации. Мусор/несовпадение ищет следующий префикс.
- `DataHandlerOld.findPacketData` делает то же самое вручную (буфер `e/f`),
  проверка длины: `paramLen <= getMaxCommunicationMtu(device)` (дефолт 530).
- Отправка (`DataHandlerModify`): если длина кадра больше
  `getMaxCommunicationMtu(device)` — кадр отклоняется (`over communication mtu`).
  У `DataHandlerOld` условие `len > mtu + 8` (выглядит как особенность старого
  обработчика). После успешной отправки команды с `hasResponse=1` ждёт ответ с тем
  же `opCode` + `opCodeSn`; таймаут по умолчанию 2000 мс, до 3 повторов; статус
  `3` (busy) повторяется до 3 раз через 500 мс.
- На уровне BLE `WatchManager` дополнительно режет данные для `isWatch`-режима по
  `MTU = negotiated BLE MTU - 6` (см. раздел 1); обычные команды идут одним
  AE01-write.

## 3. Как приложение узнаёт Jieli-часы при скане (п. в)

`com.xincore.tech.app.bleMoudle.MyDeviceFilter` (используется в
`AddBandWristbandActivity.onceScan()`: `BleScanner.setBleDeviceFilter(MyDeviceFilter.getInstance())`,
`startScan()`, таймаут 30 с).

`BleDevice.scanBytes` — сырые байты `ScanResult.getScanRecord().getBytes()`
(Android), `BleUtil.byte2HexStr` даёт HEX в верхнем регистре.

Условия фильтра:

- имя не пустое и не `"null"`;
- `scanBytes != null`;
- длина HEX ≥ 30 (то есть ≥ 15 байт рекламы);
- HEX содержит подстроку **`03021218`** ИЛИ **`1600AE`**.

Поля `filterStr = "FF1600"` и `filterStr2 = "FF7800"` объявлены, но в `filter()`
**не используются**.

Расшифровка подстрок (по структуре AD):

- `03 02 12 18` — AD length `3`, type `0x02` (Incomplete List of 16-bit Service
  UUIDs), UUID `0x1812` в LE (`12 18`) = HID over GATT. Гипотеза: многие часы
  рекламируют HID-сервис (кнопка/камера), поэтому это один из шаблонов Xincore.
- `16 00 AE` — AD type `0x16` (Service Data — 16-bit UUID), UUID `0xAE00` в LE
  (`00 AE`) = сервис Jieli RCSP. Длина AD перед `0x16` может быть любой, фильтр
  ловит именно type+UUID. Это основной признак Jieli-часов в рекламе.
- `FF1600` / `FF7800` — вероятно, старые шаблоны `0xFF` (Manufacturer Specific
  Data) с company ID `0x0016`/`0x0078`; в текущем коде не работают.

Дополнительно после коннекта `NpBleManager.loadCfg()` проверяет наличие GATT-сервиса
`0000AE00`; если он есть — устройство считается Jieli (`isJieLi`), запускается
`WatchManager`/`RcspAuth`.

## 4. Базовые команды приложения (п. г)

Важно: **это не Jieli RCSP**, а основной протокол Xincore на `6E40FC00`.
Write идёт в `6E40FC20` без response (`writeCharacteristicWithOutResponse`),
ответы/события приходят в `6E40FC21`; многобайтовые числа — big-endian
(`BleUtil.byte2IntLR`). Длина/CRC в командах не передаются. Ниже — что именно шлёт
приложение (по `DevDataBaleUtils`, `BleDataProcessor`, `MsgPushHelper`,
`GpsLocationHelper`, `DevStepUtil`, `DevMeasureUtil`, `DevSleepUtil`).

### Время, заряд, устройство

| Что | Байты запроса | Ответ/примечание |
|---|---|---|
| Время | `01` + unix time BE4 + TZ offset сек BE4 + `1/2` (24ч/12ч) + language + chineseFlag + `01` (13 байт) | `currentTime()`; шлётся при коннекте, при возврате в приложение и раз в 10 мин (`MainActivity`, `ReceiverCfgHelper`, `WristbandSettingActivity`) |
| Заряд | `14` | ответ `94 <процент>` (`BleDataProcessor`, case 148) |
| Прошивка | `1F` (`AmapSensorType.TYPE_HEART_BEAT = 31`) | ответ `9F` + release date ASCII 11 + версия BE2 |
| Функции устройства | `03 00` | ответ `83` + битовые маски (HR, BP, SpO2, OTA, weather, step, sleep, ...) |
| Профиль/цель | `02 01` + вес×10 BE2 + возраст + рост + шаг/stride + пол (1/0) + цель шагов BE4 (12 байт) | `packUserAndTarget()`; шлётся при коннекте и смене профиля |
| Чтение настроек | `62 <sub>` (`98`): `2` уведомления/подсветка/HR, `3` будильники, `4` сидячий/DND/вода, `5` циферблаты, `6` будильники 4/5/6, `8` сахар/давление и т.п. | ответ `E2 <sub> ...` (`DevDataResolveUtils.getReadDataBy`) |
| Найти браслет | `51 00/01` | `createFindBrand` |
| Камера | `52 00/01` | `createCamera` |
| Сброс | `71 01 02 03` | `resetSys` |

### Шаги, пульс, сон, измерения

| Что | Байты запроса | Ответ/примечание |
|---|---|---|
| Шаги за день | `13 <yy> <MM> <dd>` | ответ `93` — 17-байтные куски: `[93, yy, MM, dd, hour, steps BE4, cal BE2, dist BE4, activeTime BE2]`; `hour == FF` — конец дня. Также событие `B3`: `[B3, 01, steps BE4, cal BE2, dist BE4, activeTime BE4]` (сумма за сегодня) |
| Сон за день | `15 <yy> <MM> <dd>` | ответ `95` — куски `[95, ...]` с записями по 6 байт (timestamp BE4 + duration + sleepType); `95 FF FF` — конец/нет данных |
| История пульс/давление/SpO2 | `16 <yy> <MM> <dd>` | ответ `96` — по 2 записи в пакете: timestamp BE4, HR, BP high, BP low, SpO2; маркер `FF FF` в `data[1..2]` — конец |
| История температуры | `1A <yy> <MM> <dd>` (`26`) | ответ `9A`, маркер `FFFF` — конец |
| Старт/стоп измерения | `60 <type> <00/01>` (`96`), type: `0` HR, `1` BP, `2` SpO2, `3` HR+SpO2+BP, `4` ECG, `5` TEMP | статус `E0/E8/EA/EB`, реальные данные `E1` (`[E1, hr, bpH, bpL, ox, avgHr, maxHr, minHr]`) и `97` (`[97, hr, bpH, bpL, ox]`) |

### Настройки

Основная запись — `02 <sub> ...`:

| sub | Что | Формат |
|---|---|---|
| `01` | профиль/цель | те же 12 байт, что `packUserAndTarget` |
| `02` | уведомления/подсветка/HR | `[02,02, skype, line, call, sms, wechat, qq, kakao, facebook, twitter, whatsapp, linkedin, viber, instagram, messenger, other, lightScreen, hrCycle, hrDuration]` (20 байт) |
| `03` | будильники | `[02,03, (enable,hour,min,repeat)×4]` (19 байт) |
| `04` | сидячий/DND/вода | `[02,04, longSitOn, duration, startH,startM,endH,endM, dndOn, dndStartH,M,endH,M, drinkOn, duration, startH,M,endH,M]` (20 байт) |
| `05` | циферблат/индексы | `[02,05, dialIndex, tempIndex, dlhIndex]` |
| `06` | будильники 4/5/6 | `[02,06, ...]` |
| `08` | сахар/давление/урик/жир/напоминания | `[02,08, ...]` (`arrBytePackDataForSugar`, `arrBytePackDataPressureMode`, ...) |

Дополнительно: юниты `11 <index> 00 00`, отключение/подключение напоминания о
разрыве `70 00/01`, измерение `60 ...`, температура `packTempSetting`,
женский календарь `packWomanData`.

### Уведомления и звонки

- `MsgPushHelper` → `DevDataBaleUtils.createPushMsgContent(text, type)`:
  - пакеты по 20 байт: `[0x73, seq, type, ...utf8 до 17 байт]`, максимум 10
    сегментов, затем терминатор `[0x73, 0xFF, type, 0...]`;
  - текст формируется как `from + ":\n" + content`;
  - `type`: `0` звонок/имя звонящего, `1` SMS, `2` WeChat, `3` QQ, `5` Facebook,
    `6` Twitter, `7` WhatsApp, `8` LinkedIn, `9` Skype, `10` Line, `11` Kakao,
    `12` Viber, `13` Instagram, `14` DingDing/прочее, `15` Messenger, `16` прочее
    (в т.ч. Telegram-ветка).
- Входящий звонок: ответ/сброс — `[0x55, 2, 0, 0]` / `[0x55, 1, 0, 0]`
  (`MsgPushHelper.onPhoneInComing`).
- Настройка, какие уведомления слать, — команда `[02,02,...]` выше; чтение —
  `[62,02]`.

### Погода

- `packageWeather` / `packageWeather2` / `packageWeather3`: 18 байт,
  `[0x05]` + 3 дня:
  - день 0: `code`, `sign temp`, `abs temp`, `sign min`, `abs min`, `sign max`,
    `abs max` (7 байт);
  - дни 1–2: `code`, `sign min`, `abs min`, `sign max`, `abs max` (по 5 байт);
  - `sign`: `0` если температура > 0, иначе `1`; температура в °C;
  - коды для AMap-строк (`getCodeByWeather`): `0`阴, `1`晴, `2`多云, `3`阵雨,
    `4`雷阵雨, `5`雷雨, `6`大雨, `7`中雨, `8`小雨, `9`大雪, `10`中雪, `11`小雪,
    `12`雾, `13`霾. Для OpenWeatherMap/yahoo берётся код провайдера
    (`packageWeather/2`).
  - ответ на запись погоды: `0x85` (133, `BleDataProcessor`).
- УФ/давление: `[0x04, (int)(uvi*10), pressureHi, pressureLo, 0]`
  (`Syn_atmospheric_UVI`).

### Jieli RCSP-команды в SDK (приложением для базового не используются)

На случай, если у часов всё же окажется только RCSP-транспорт, в SDK есть
готовые команды (`com.jieli.jl_rcsp.constant.Command`, `WatchOpImpl`):
`CMD_GET_TARGET_INFO=3`, `CMD_GET_SYS_INFO=7`, `CMD_SET_SYS_INFO=8`,
`CMD_SYS_INFO_AUTO_UPDATE=9`, `CMD_GET_DEVICE_CONFIG_INFO=217` (`WatchConfigure`),
`CMD_SETTINGS_COMMUNICATION_MTU=209`, `CMD_APP_PUSH_INFO_DATA_TO_DEVICE=161`
(погода/сообщения в LTV), `CMD_GET_HEALTH_DATA=160`, `CMD_HEALTH_SETTING=165`,
`CMD_GET_EXTERNAL_FLASH_MSG=214`. Синхронизация времени в SDK:
`CommandBuilder.buildSyncTimeCmd` = `SetSysInfoCmd(8)` с function `2` (RTC),
attr `0` = `[year BE2, month, day, hour, min, sec]`. Заряд в RCSP —
`GetSysInfoCmd(7)` function `0xFF` (public), attr `0`. Повторяю: в
`com.xincore` вызовов этих методов для базовых функций нет.

## 5. Что ещё проверить на живых часах

- Реклама V Band: проверить наличие `16 00 AE` (Jieli RCSP service data) или
  `03 02 12 18` (HID) и имя/адрес. Повторный скан 25.12 с ноутбука (30 с) V Band
  не показал — только U77Plus (HryFine) и ELK-контроллеры; возможно, часы не
  рекламируются в сне или нужен официальный мастер подключения/нажатие кнопки.
- Реальный GATT после подключения: сервисы `0000AE00` и `6E40FC00` (оба или один?),
  MTU, порядок нотификаций.
- Проходит ли `RcspAuth` и какой ответ часов на `FEDCBAC00600020001EF`.
- Нужно ли часам `CMD_GET_TARGET_INFO`/`WatchConfigure` (`217`) для базовых
  функций или основной протокол `6E40FC00` полностью самодостаточен.
- Сверить байты команд `6E40FC00` с HCI-логом: время `01`, заряд `14`, шаг `13`,
  сон `15`, здоровье `16`, настройки `02 02/03/04`, уведомление `73`, погода `05`.
