# V Band / U77Plus — протокол Nopointer (по APK, в работе)

Факты ниже — из APK V Band 1.2.1_68 (байткод, androguard), без живого захвата.
Обновлять по мере разбора и живых тестов. Дата: 25.12.2026.

## 1. Транспорт

- Живой скан U77Plus (рутованный KM4, 25.12): сервисы `6E40FC00-B5A3-F393-E0A9-E50E24DCCA9E`,
  `00002600`, `180A`, `1812`.
- В строковых константах приложения: `6E40FC00-...`, `6E40FC20-...`, `6E40FC21-...`,
  `6E40FC31-...`, `6E40FF02-...`, `6E40FF03-...`.
- Приложение пишет команды в характеристику записи **как есть, без конверта**:
  `NpBleManager.writeData([B)` → `writeCharacteristicWithOutResponse(U_SER, U_write, bytes)`
  (для больших пакетов — `writeCharacteristicWithMostPack` / write with response).
- Уведомления/ответы приходят в notify-характеристику; разбор —
  `BleDataProcessor.onDataReceive`.
- MTU в коде: `DevDataBaleUtils.MTU = 235`, `Mtu = 225`.

## 2. Команды (запрос = байты, первым идёт код)

Из `DevDataBaleUtils` (статический конструктор байтов; проверено дизассемблером):

| Код | Метод | Формат запроса |
|---|---|---|
| 0x01 | `currentTime()` | 13 байт: `01` + epoch секунды u32 BE + смещение зоны u32 BE (сек) + байт9 (24ч: 1, иначе 2) + байт10 (код языка) + байт11 (chainess) + байт12 (`01`) |
| 0x03 0x00 | `devFunction()` | `03 00` — запросить список функций устройства |
| 0x14 | `createGetBattery()` | `14` — заряд |
| 0x16 | `createHistoryHealthData(offsetDays)` | `16` + `yy` + `mm` + `dd` (2-значный год; дата = сегодня + offset) |
| 0x32 0x2F | `readConnectedStatus()` | `32 2F` |
| 0x51 | `createFindBrand(bool)` | `51` + вкл/выкл — поиск часов/вибрация |
| 0x52 | `createCamera(bool)` / `createTakePhoto(bool)` | `52` + вкл/выкл — камера/снимок с часов |
| 0x6A | `measureTemp(bool)` | `6A` + вкл/выкл — измерение температуры |
| 0x62 0x04 | `createReadDevLongSitNotRemindDrink()` | `62 04` — чтение настроек: сидячий/не беспокоить/вода |
| — | `createUser()` | 12 байт: пример `02 01 01 F4 14 AA 46 01 00 01 00 00` (демо-профиль) |
| — | `packUserAndTarget()` | 12 байт: профиль (вес×10, возраст, рост, пол) + цель шагов и т.п. |

Ещё конструкторы в `DevDataBaleUtils` (форматы ещё не разобраны): уведомления
`createPushMsg/createPushMsgContent`, будильники `createClockNameContent`,
`createReadDevClockList`, контакты `createContacts/createContactSingle`,
погода `packageWeather/packageWeather2/packageWeather3/packageWeather`,
настройки `arrBytePackData` (сидячий/вода/DND), `unitSet`, `packUserAndTarget`,
`devFunction`, `devDialInfo`, `readConnectedStatus`, история сна/спорта/шагов/температуры,
спорт `syncDeviceSportHistory`, NFC, камера, поиск, PPG, женский календарь,
`createAutoReportStep`, `createReadDevMessageLightScreenHr`, `createReadSugarSw`,
`changeWatchNFCName`, `packCustomBackground`, навигация и др.

## 3. Ответы и многопакетность

- Первый байт ответа — код (как у запроса). `BleDataProcessor.handWithWriteDataFlag`
  разбирает коды: 17, 29, 19, 49, 20, 96, 50 (`27?`), 2, 211, 33, 104, 88, 56, 57,
  60, 58, 59, 102, 90, 91, 82, 83, 130, 131, 234, 235...
- Признак «многопакетного» ответа — байт `0xFF` в позиции 3 (по ветке `遇到多包指令了`:
  `if (data[3] == 0xFF)`, плюс признак `isSyncHistoryData()`); по завершении вызывается
  `syncDataWithFunction()` — последовательная догрузка истории (шаги/сон/пульс/...).
- Разбор ответов: `DevDataResolveUtils` (`getDevFunctionList`, `getDeviceInfo`,
  `getDevClockList`, `getDialInfo`, `getLongSit`, `getDevMessage`, `getDeviceSport`,
  `getDevPressureHighLow`).
- 0x14 (батарея) обрабатывается в `NpBleManager`/`BleDataProcessor` вместе с
  `BleCommandRespStateHelper` (флаги RequestBattery/RequestStep/RequestMeasure).

## 4. Флаги возможностей (DevFunctionInfoBean)

Ответ `03 00` парсит `DevDataResolveUtils.getDevFunctionList` в `DevFunctionInfoBean`:
`clockCount`, `deviceName`, `firmwareModel`, `firmwarePlatform`, флаги:
`isSupportStep`, `isSupportHr`, `isSupportOx`, `isSupportBlood`, `isSupportBloodPressurePriMode`,
`isSupportRealBloodPressure`, `isSupportTemp`, `isSupportTempUnit`, `isSupportSleep`,
`isSupportBloodSugar`, `isSupportBodyFat`, `isSupportElectrocardiogram`, `isSupportPPGUpload`,
`isSupportDeviceSport`, `isSupportRemind`, `isSupportTakeMedicine`, `isSupportCustomDial`,
`isSupportMoreDial`, `isSupportDial`, `isSupportSyncContacts`, `isSupportTelegramtPush`,
`isSupportNFC`, `isSupportNavigation`, `isSupportMQTT`, `isSupportOTA`, `isSupportAIChat`,
`isSupportStressTesting`, `isSupportEmotion`, `isSupportBloodPressure...`, `isSupportAudio`,
`isSupportBleAudio`, `isSupportBluetoothRenamed`, `isSupportBusinessCard`,
`isSupportReceiptCode`, `isSupportFamilyDoctor`, `isSupportHealthSchedule`,
`isSupportClassification`, `isSupportCaiZhiWu`, `isSupportErKANG`, `isSupportErKANGAI`,
`isSupportMotionSensingGame`, `isSupport4GUpload`, `isSupportBleSynchronizeLatLon`,
`isSupportBluetoothGatewayConnection`, `isSupportBindingProtocol`,
`isSupportImageUprightTransport`, `isSupportMTUChange`, `isSetSupportImageNavi`,
`isSupportSocialHealthEdition`, `isSupportMicroPhysicalExamination`, ...
(это поля модели; какие биты в каком байте ответа — надо сверить с `getDevFunctionList`).

## 5. Что ещё не разобрано

- Точные UUID: что из `6E40FC20/FC21/FC31/6E40FF02/FF03` — write, notify, второй канал.
- Форматы ответов: заряд (`14`), функции (`03`), история (`16` и «многопакетный»),
  настройки `62/60`, будильники, уведомления (`createPushMsg`), погода, контакты, циферблаты.
- Как определяется модель/платформа (`firmwarePlatform`: NORDIC=1, HTX=2 и т.д.) —
  и что это значит для OTA (не трогаем).
- Живой захват HCI: подтвердить кадры и последовательность при подключении.

## 6. План

1. ✅ GATT U77Plus: сервис `6E40FC00`.
2. ⬜ HCI-лог подключения (KM4 + U77Plus) и команды официального V Band.
3. ⬜ Декомпиляция jadx (Горн): `NpBleManager`, `BleDataProcessor`, `DevDataResolveUtils`,
   `DevDataBaleUtils` — выписать протокол в этот файл.
4. ⬜ Минимальный протокольный слой в OpenWatch v2 (Kotlin, JVM-тесты): подключение,
   заряд, время, функции устройства, шаги/пульс/сон, уведомления, настройки.
