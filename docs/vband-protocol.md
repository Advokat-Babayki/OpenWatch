# V Band / Nopointer (U77Plus) — BLE-протокол

Снято 25.12.2026 по APK V Band `1.2.1_68` (jadx) и живым часам **U77Plus**
(`C8:03:38:CA:FD:70`, random-адрес). Живые данные: HCI-лог KM4 с официальным V Band и
HCI-лог прямого подключения с KM4 (без V Band, см. §5).

Это **не Jieli RCSP**: сервисов `AE00/AE01/AE02` на U77Plus нет, `RcspAuth` не нужен.
Jieli SDK в APK относится к другим моделям. У U77Plus свой простой протокол Nopointer
поверх сервиса `6E40FC00`; в коде APK — `NpBleManager`, `BleDataProcessor`,
`DevDataBaleUtils`, `DevDataResolveUtils`.

## 1. GATT U77Plus

Сервис `6E40FC00-B5A3-F393-E0A9-E50E24DCCA9E`:

| Характеристика | Свойства | Назначение |
|---|---|---|
| `6E40FC20-...` (handle 0x000e) | `0x0c`: write + write-without-response | запросы (команды) |
| `6E40FC21-...` (handle 0x0010) | `0x10`: notify; CCCD 0x2902 (handle 0x0011) | ответы/события |
| `6E40FC31-...` (`BleUUIDCfg.CH_read`) | **отсутствует на U77Plus** | опциональная характеристика recording-потока (notify); при наличии приложение включает на ней notify и отдаёт данные в callback записи |

Доп. сервис `00002600-...` (характеристики `7000` props `0x28`, `7001` props `0x06`)
присутствует, но приложением не используется. Стандартные `1800/1801/180A` — GAP/GATT/Device Info.
UUID `6E40FF02/FF03` из строк APK — это OTA-сервис HTX (`SampleGattAttributes`), на U77Plus
в GATT их нет.

- CCCD `00002902-...` на `FC21`: запись `01 00` (Write Request) включает notify.
- MTU: в живом HCI `Exchange MTU` (Android запросил 517), часы ответили **247 (0x00F7)**.
  В `NpBleManager.requestMTU()` приложение просит 240/241/242 (для Jieli-ветки 350/351/352);
  в `DevDataBaleUtils` прикладные константы нарезки длинных данных: `MTU=235`, `Mtu=225`.
- Реклама: пакет `02 01 06 09 09 "U77Plus\0" 09 FF 16 00 C8 03 38 CA FD 70`
  (company id `0x0016`, payload = MAC); scan response
  `03 02 12 18 11 07 9E CA DC 24 0E E5 A9 E0 93 F3 A3 B5 00 FC 40 6E`
  (`0x1812` HID + 128-bit `6E40FC00...`). Фильтр `MyDeviceFilter` ищет в scan bytes
  `03021218` или `1600AE`.
- Бондинг/шифрование не требуется, авторизации в Nopointer нет.

## 2. Формат кадра

Заголовка, длины, CRC и номера пакета **нет**. Кадр = сырой payload:
`[команда][данные...]`. Многобайтовые числа — **big-endian** (`BleUtil.byte2IntLR`
читает первый байт как старший; `byte2IntRL` — little-endian). Строки — ASCII/UTF-8.

- Запрос пишется в `FC20`; ответ приходит notify в `FC21`.
- В `NpBleManager.writeData()`/`writeDataWithOutTips()` используется Write Command
  (`ATT 0x52`, write-without-response); в `privateWriteData()` — Write Request (`ATT 0x12`).
  В живом логе рукопожатие и настройки шли WriteCmd, запросы истории (`13/15/16`) — WriteReq.
- `sendAction(String)` в `BleDataProcessor` — это **не кадр протокола**, а
  `sendBroadcast(new Intent(action))` для действий камеры; к BLE отношения не имеет.
- Ответ на однобайтовую команду обычно `команда | 0x80`: `01→81`, `02→82`, `03→83`,
  `13→93`, `14→94`, `15→95`, `16→96`, `17→97`, `1A→9A`, `1B→9B`, `1F→9F`, `62→E2`, `67→E7`.
  Команды с подкомандой (`0x32 xx`, `0x02 xx`, `0x62 xx`) сохраняют префикс/подкоманду
  (`62 05 → E2 05`).
- Таймаут приложения: 5 с на ответ, 1 повтор (`BleDataProcessor.onBeforeWriteData`);
  для части команд таймаут сбрасывается сразу по факту записи (`handWithWriteDataFlag`).

**Многочастные ответы.** Общего механизма склейки нет; длинные данные делятся по команде:

- `0x73` (уведомление): блоки по 20 байт: `73 <index> <type> <до 17 байт UTF-8>`;
  последний блок — `73 FF <type> 00...` (индекс `FF`). Максимум 10 блоков данных + финальный.
- `0x32 0x35` (NFC JSON): блоки `32 35 00 <hi> <lo> <JSON>`, где `00 00` — продолжение,
  `FF FE` — последний, `FF FF` — одиночный; приёмник склеивает строку до `FFFE/FFFF`
  (`BleDataProcessor.lengthNfcString`).
- История (`93/95/96/9A`) — поток самостоятельных пакетов фиксированной длины; конец дня
  помечается маркером (`FF` в поле часа для шагов, `FF FF` для сна/здоровья/температуры).
- В живом логе U77Plus все notify были 2–20 байт, по одному кадру на notify; при
  необходимости длинные PDU режет сам BLE-стек (L2CAP), приложение видит целый ATT notify.
- Некоторые ответы короче, чем ждёт парсер (например `E7` dial info пришёл 10 байт вместо
  полных 17) — парсеры должны проверять длину.

Живой пример (V Band, HCI): `01 6b2d8f21 00003840 01 07 00 01` → notify `81 00`;
`03 00` → notify `83 55 37 37 54 4e 45 57 00 01 01 07 01 01 03 01 03 07 00 00`.

## 3. Команды

### Базовое

| Запрос | Ответ | Смысл / формат |
|---|---|---|
| `01` | `81 00` | время: `01 <unix4 BE> <tz_offset_sec4 BE> <24h:1/12h:2> <lang> <chinese:0/1> 01` (13 байт). Живой: `01 6b2d8f21 00003840 01 07 00 01` → `81 00` |
| `14` | `94 <percent>` | заряд. Живой: `14` → `94 55` (85%) |
| `03 00` | `83 ...` | список функций, см. §4. Живой ответ: `83 55 37 37 54 4E 45 57 00 01 01 07 01 01 03 01 03 07 00 00` |
| `1F` | `9F <date11 ASCII><ver_major><ver_minor>` | прошивка. Живой: `1F` → `9F 53 65 70 20 32 35 2C 32 30 32 30 03 06` = `"Sep 25,2020"`, версия `3.06` |
| `02 01 ...` | `82 01 00` | профиль/цель (12 байт: weight×10 BE, age, height, поле 76 по умолчанию, sex, goal steps BE) |
| `17 00 00 00` | `97 ...`; итог `B3 ...` приходит событием | шаги за сегодня/итог (обработчик `case 179`): `[1]=1`, `[2..5]=шаги`, `[6..7]=ккал`, `[8..11]=дистанция`, `[12..15]=время активности/60`. Живой B3: `B3 01 00 00 00 00 00 00 00 00 00 00 00 00 00 00` (пришёл событием сразу после `01` при подключении). На запрос `17` часы ответили `97 4E 72 53 00` — ждать надо `97`, а B3 обрабатывать как push |

### История и измерения

| Запрос | Ответ | Формат |
|---|---|---|
| `13 <yy> <MM> <dd>` | `93` (17 байт) | шаги за день (`19` dec). `[1]=год-2000, [2]=месяц, [3]=день, [4]=час (0..23; FF = конец дня), [5..8]=шаги, [9..10]=калории, [11..14]=дистанция, [15..16]=время активности`. Живой пустой день: `93 1A 0C 19 FF 00...` (17 байт) |
| `15 <yy> <MM> <dd>` | `95` (17 байт) | сон (`21` dec). `[1..2]=FFFF` — конец дня/нет данных; иначе две записи по 6 байт с `[3]`: timestamp4 BE, duration1, type1 (1 deep, 2 light, 3 awake, 4 REM). Живой: `95 FF FF 6B 2D 79 C0 ...` |
| `16 <yy> <MM> <dd>` | `96` (20 байт) | здоровье (`22` dec): `[1..2]=FFFF` — конец дня; две записи по 8 байт с `[3]`: timestamp4, HR, BP high, BP low, SpO2. Живой: `96 FF FF 6B 2D 79 C0 00...` |
| `1A <yy> <MM> <dd>` | `9A` | температура (`26` dec): до 3 записей по 6 байт (timestamp4 + temp×10 BE 2); конец дня `9A FF FF` |
| `18/19/1B <дата>` | `98/99/9B` | сахар / мочевая кислота / липиды (по флагам; у U77Plus флаги выключены) |
| `60 <type> <01/00>` | `E0 <type> <state>` / `E1 ...` / `97 ...` | старт/стоп измерения: type 0=HR, 1=BP, 2=SpO2, 3=HR+BP+SpO2, 4=train. `E0 type 1/0` — статус; `E1`: HR, BP high, BP low, SpO2, avgHR, maxHR, minHR; `97`: HR, BP high, BP low, SpO2 |
| `6A <01/00>` | `EA` — статус; `EB <temp_hi> <temp_lo>` — температура ×10 (°C) | старт/стоп термометра |
| `6E <enable> <interval>` | — | настройка периодического замера температуры (живой `6E 00 1E` = выкл, 30) |
| `32 <sub> ...` | `32 <sub> ...` | многофункциональные: `32 27 <дата>` давление, `32 28` IMEI, `32 29` типы 4G, `32 2A` телефон, `32 2C <дата>` синхронизация истории, `32 2F` статус подключения (`readConnectedStatus`) |

В живом логе V Band после подключения также ушли `18 1A0C19`, `19 1A0C19`, `1B 1A0C19`,
`32 27 1A0C19`, `32 28`, `32 2A`, `32 29`, `24 00 <start4> <end4>` (история состава тела),
`67` (инфо циферблата).

### Настройки (то, что в заметках было «60/62»)

`0x62` — **чтение**, `0x02` — **запись**; ответ чтения `E2 <sub> ...`, ответ записи
`82 <sub> <status>` (живой `82 01 00`). `0x60` — это управление измерением, не настройки;
`0x3C` (60 dec) — кадр передачи картинки циферблата.

| sub | Чтение | Запись | Что |
|---|---|---|---|
| `02` | `62 02` → `E2 02` | `02 02` + 20 байт | фильтры уведомлений (Skype, Line, Call, Message, WeChat, QQ, Kakao, FB, Twitter, WhatsApp, LinkedIn, Viber, Instagram, Messenger, Other), light screen, HR cycle/duration. Живой `E2 02`: включён только Call (байт 4 = 01), `duration=30` (байт 19 = 1E) |
| `03` | `62 03` → `E2 03` | `02 03` + 19 байт | будильники 1–3 (3×4 байта: enable, hour, minute, repeat bitmask 0..6) |
| `06` | `62 06` → `E2 06` | `02 06` + 19 байт | будильники 4–6 (если `clockCount == 6`; у U77Plus `clockCount = 3`) |
| `04` | `62 04` → `E2 04` | `02 04` + 19 байт | долгое сидение, режим «не беспокоить», напоминание о воде |
| `05` | `62 05` → `E2 05` | `02 05` + 3 байта | циферблат: последний выбранный, tempIndex, dlhIndex. Живой `E2 05 09 0A`: индекс 9, всего 10 |
| `08` | `62 08` → `E2 08` | `02 08` + 14 байт | сахар/давление/мочевая/липиды + калибровки. В живом логе `62 08` ответа не дал (флаги сахара/липидов у U77Plus 0) |
| `09` | — | `02 09` + ... | одиночная калибровка |

Доп. настройки: `11 <index> 00 00` — единицы; `70 <0/1>` — напоминание о разрыве связи;
`71 01 02 03` — сброс/перезагрузка. Живые ответы `E2 04`:
`E2 04 00 1E 09 00 16 00 00 00 00 00 17 3B 00 1E 09 00 15 00` (сидение выкл, 30 мин,
09:00–22:00; DND выкл, 00:00–23:59; вода выкл, 30 мин, 09:00–21:00).
Живой `E2 03`: `E2 03 00 00 00 FF 00 00 00 FF 00 00 00 FF 00 00 00 00 00 00 00`.

### Уведомления, поиск, звонки, камера

- **Уведомления на часы**: `73 <index> <type> <UTF-8 до 17 байт>` (20 байт), финальный
  `73 FF <type> 00...`. Типы из `MsgPushHelper`: `0` звонок/имя, `1` SMS,
  `2` WeChat, `3` QQ/TIM, `5` Facebook, `6` Twitter, `7` WhatsApp, `8` LinkedIn,
  `9` Skype, `10` LINE, `11` Kakao, `12` Viber, `13` Instagram, `14` DingTalk/Other,
  `15` Messenger, `16` Telegram. Перед отправкой проверяются флаги `E2 02`.
- **Поиск часов (телефон ищет часы)**: `51 01` → через 3 с `51 00` (`createFindBrand`).
  Часы вибрируют/звенят. Ответа-подтверждения в разобранном коде нет.
- **Поиск телефона (часы ищут телефон)**: часы шлют `53 01`; приложение вибрирует/играет
  звук и отвечает `D3 01` (обработчик шлёт `D3 <тот же байт>`; флаг в звук не влияет).
- **Звонок**: `55 01 00 00` / `55 02 00 00` — управление входящим звонком со стороны
  приложения (answer/reject по `userHandResult`); входящий звонок также уходит в `73` с type 0.
- **Камера**: `52 01` — сделать фото (телефон→часы? команда запуска камеры);
  часы шлют `52 01` — снимок/событие камеры, `52 00` — выход.

### Будильники

- Чтение: `62 03` (1–3), `62 06` (4–6); ответ `E2 03` / `E2 06`.
- Запись: `02 03` + 3×4 байта и `02 06` + 3×4 байта; каждый будильник
  `[enable 0/1][hour][minute][repeat]`, `repeat` — битовая маска дней (bit0..bit6).
- Имя будильника: `74 <index> <UTF-8 имя>` (до 20 байт).
- У U77Plus `clockCount=3` (по `83`), т.е. только первая тройка.

### Циферблаты

- `67` → `E7`: инфо. Живой ответ: `E7 00 F0 00 F0 01 01 00 00 00` = 240×240,
  `supportNumberDial=1`, `supportPointDial=1`, `imageType=0`, `hadCustomBg=0`,
  `currentCustomType=0` (поля после 9-го байта в этом ответе отсутствуют).
  Полный формат: `[1..2] width, [3..4] height, [5] numberDial, [6] pointDial, [7] imageType,
  [8] hadCustomBg, [9] currentCustomType, [10..11] supportDialMode, [12..15] moreDialBinSizeMax,
  [16] dialShape, [17] wallpaperLocation`.
- `62 05` → `E2 05` (текущий/всего, см. выше), запись `02 05 <last> <temp> <dlh>`.
- `69 <style> <dateSwitch>` — `packDialStyle` (3 байта); `69` + 18 байт — `packCustomBackground`.
- Передача картинки (когда включён `isSupportMTUChange`; у U77Plus флаг = 0):
  - RGB/фон: старт `38 ...` (`38 FF FE 00 E8` при MTU), чанки `38 <idx_hi> <idx_lo> <data...>`
    (до 232 байт), конец `38 FF FF 00`; без MTU — `68` + чанки/конец.
  - BIN-файл: старт/чанки `39` (с MTU) или `58` (без), конец `39 FF FF FF <len4>` / `58 ...`.
  - QR: `3A`/`3B` (тип 0/1) — старт `op FF FE <contentType>`, чанки
    `op <seq_hi> <seq_lo> <16 байт>`, конец `op FF FF`.
  - `32 1B` — отдельный поток BIN (тип 1) с 4-байтовым размером.
- **Живая загрузка своего фона на U77Plus** (V Band 1.2.1_68, HCI-лог KM4 2026-12-25,
  подробнее — [vband-custom-dial.md](vband-custom-dial.md)): 240×240 RGB565 LE = 115 200
  байт, 7200 чанков по 16 байт Write Command'ом в `FC20`:
  `68 <idx_be16> <16 байт> 00` (последний `00` — padding 20-байтного буфера). ACK на чанки
  часы не шлют: приложение идёт дальше по локальному колбэку записи (~60 чанков/с, ~120 с).
  Финал: `68 FF FF 00` → `69 <style> <dateSwitch>` (в логе `69 00 00`), ответы часов
  `E8 FF FF 01` и `E9 01`; приложение `E9` не разбирает и через 5 с повторяет `69 00 00`
  Write Request'ом, получая `E9 01` ещё раз. `02 05`/`67`/`0F` после загрузки не нужны.
- В OpenWatch 2.1.0 загрузка реализована (`NpDialTransfer`, `uploadDialImage`); живая
  проверка на U77Plus — в [vband-custom-dial.md](vband-custom-dial.md).

### Контакты (из APK: `DevContactsUtils`, `DevDataBaleUtils.createContactSingle`)

У U77Plus флаг `isSupportSyncContacts` включён, но прошивка контакты не принимает.
Проверено 2026-12-25 в официальном V Band 1.x (HCI-лог KM4): приложение отправляет ровно
такие же 20-байтные пакеты `66` через ATT Write Command на handle `0x0017` (для «Адекват»
ушли `66 00 00 00 00 d0 90 ...` + `66 00 00 01 00 2b 37 39 ...`), в ответ приходят только
пустые ATT Write Response; уведомления `66` от часов нет, часы молчат так же, как в OpenWatch.

Формат пакетов (разобран из APK, подтверждён HCI-логом):

- 20-байтные пакеты: `[0x66][idx_hi][idx_lo][field][0][до 15 байт UTF-8]`.
- `field`: `0` — имя, часть 1 (байты 0..14), `2` — имя, часть 2 (15..29),
  `3` — имя, часть 3 (30..44), `1` — телефон (до 15 байт).
- Имя режется до 45 байт, телефон — до 15; кодировка UTF-8.
- После пакетов контакта при поддержке прошивкой часы шлют ответ `[0x66][idx_hi][idx_lo][status]`
  (`BleDataProcessor`: `data[3] == 1`); `status == 1` — можно следующий контакт
  (`DevContactsUtils.next()`), иначе повтор/стоп.

В OpenWatch v2 контакты для V Band помечены неподдерживаемыми: кнопка синхронизации
отключена, `syncContacts` сразу возвращает ошибку без таймаутов.

### Прочее (для полноты)

`04` — УФ/давление, `05` — погода (18 байт), `32 35` — NFC JSON, `66` — контакты,
`4D` — аудио/запись, `6E` — температура, `70` — disconnect reminder. OTA в этом протоколе
не разбиралась.

## 4. `DevFunctionInfoBean` — ответ `83` (devFunction)

Запрос: `03 00`. Ответ: `83` + 19 (или больше) байт. Разбор из
`DevDataResolveUtils.getDevFunctionList(data)`:

| Байт(ы) | Поле |
|---|---|
| `[0]` | `0x83` |
| `[1..8]` | имя устройства, ASCII до NUL (8 байт) |
| `[9]` | `firmwarePlatform` (1 = NORDIC/nRF, 2 = HTX; иное → приложение отключается) |
| `[10]` | `firmwareModel` |
| `[11]` | bit0 HR, bit1 Blood/BP, bit2 Ox/SpO2 |
| `[12]` | бит0 OTA (`==1`) |
| `[13]` | bit0 weather, bit1 WeChat Pay, bit2 image nav, bit3 stress test, bit4 4G upload, bit5 PPG upload, bit6 BLE lat/lon, bit7 MQTT |
| `[14]` | `clockCount` (число будильников) |
| `[15]` | bit0 remind, bit1 uric acid, bit2 navigation, bit3 real BP, bit4 watch album, bit5 eBook, bit6 blood fat, bit7 HuoYan pay/QR |
| `[16]` | bit0 step, bit1 sleep, bit3 motion game, bit4 BP private mode, bit5 recording, bit6 ECG, bit7 body fat |
| `[17]` | bit0 sync contacts, bit1 BLE audio, bit2 custom dial, bit3 temp, bit4 temp unit, bit5 device sport, bit6 more dial, bit7 woman |
| `[18]` | bit0 unit, bit1 temp unit switch, bit2 audio, bit3 woman with sex, bit4 image upright, bit5 MTU change, bit6 weather show, bit7 receipt code |
| `[19]` | bit0 business card, bit1 NFC, bit2 classification, bit3 Telegram, bit4 BT rename, bit5 blood sugar, bit6 trajectory motion, bit7 AI chat |
| `[20]` | bit0 emotion, bit1 family doctor, bit2 NFC (перезаписывает бит NFC) |
| `[21]` | bit0 health schedule, bit1 social health edition, bit2 watch AI chat, bit4 micro physical exam |
| `[22]` | bit0 `supportRem` (`DevFunctionRem`) |

Если ответ короче, отсутствующие байты не обновляются (остаются дефолты бина).

**Живой ответ U77Plus** (V Band и прямой BleProbe совпали):

```
83 55 37 37 54 4E 45 57 00 01 01 07 01 01 03 01 03 07 00 00
```

- имя `U77TNEW`, platform `1`, model `1`
- `[11]=07`: HR + BP + SpO2
- `[12]=01`: OTA
- `[13]=01`: weather (WeChat pay/nav/stress/4G/PPG/MQTT — нет)
- `[14]=03`: 3 будильника
- `[15]=01`: remind (остальное нет)
- `[16]=03`: step + sleep (recording/ECG/body fat/temp и т.д. — нет)
- `[17]=07`: sync contacts + BLE audio + custom dial (temp/unit/device sport/more dial/woman — нет)
- `[18]=00`: unit/temp unit switch/audio/MTU change/weather show/receipt — все нет
- `[19]=00`: business card/NFC/blood sugar/Telegram/rename/trajectory/AI — все нет
- байты `[20..22]` отсутствуют → emotion/family doctor/health schedule/social/AI/micro/supportRem = false

## 5. Прямое подключение с KM4 без V Band

**Да, часы свободны и принимают прямое подключение.** Проверено на KM4 (Android 15):
V Band `am force-stop` (соединение с часами закрыто, часы снова рекламируются), затем
минимальный APK `BleProbe` (без V Band, без бондинга, без авторизации):
`startScan` → найден U77Plus за ~0.16 с → `connectGatt(TRANSPORT_LE)` → connected за ~1.2 с →
services discovered за ~0.8 с → CCCD `01 00` → notify включён → отправлены `14`, время,
`03 00`, `62 05`, `67`; получены `94 55`, `81 00`, `83 ...`, `E2 05 09 0A`, `E7 ...`.

HCI-лог прямого подключения (KM4): `LE Enhanced Connection Complete` (random
`c8:03:38:ca:fd:70`, status 0), затем ATT:

```
WriteReq  attr=17 0100                 // CCCD FC21: включить notify
WriteCmd  attr=14 14                   -> Notify h=16 9455
WriteCmd  attr=14 016B2D909C0000384001070001 -> Notify h=16 8100
WriteCmd  attr=14 0300                 -> Notify h=16 83553737544E4557000101070101030103070000
WriteCmd  attr=14 6205                 -> Notify h=16 E205090A
WriteCmd  attr=14 67                   -> Notify h=16 E700F000F00101000000
```

Здесь `attr=14`/`16` — value handles `FC20`/`FC21`, `attr=17` — CCCD `FC21`
(handle LE-соединения 17).
Сырые логи (локально у Горна): `/tmp/opencode/u77_live_phone.btsnoop` (V Band),
`/tmp/opencode/u77_probe.btsnoop` (BleProbe), `/tmp/opencode/bleprobe.log`.
Пока официальный V Band держит соединение с часами, второй централ подключиться не сможет
(одно LE-соединение); после остановки/отвязки в V Band часы свободны. Для OpenWatch
достаточно сканировать по имени/`6E40FC00` (или `03021218`), подключиться к `FC20/FC21`
и включить notify на `FC21`.
