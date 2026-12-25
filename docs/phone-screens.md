# Экраны HryFine и V Band → OpenWatch (Material You)

Дата: 2026-12-25. Источник: манифесты установленных APK (HryFine 3.8.26,
`com.lianhezhuli.hyfit`, 102 Activity; V Band 1.2.1_68,
`com.xincore.tech.app`, 147 Activity), `docs/COMPLETE_FEATURE_AUDIT.md`,
`docs/V2_FEATURES.md` и текущие экраны OpenWatch.

Цель — перенести в OpenWatch всё полезное с обоих часов и не тащить
аккаунт, облако, магазин, рекламу, OTA, карты и соцфункции.

## Как это уложено в OpenWatch

Одно приложение, Material 3 / Material You (динамические цвета Android 12+,
светлая и тёмная тема), нижняя навигация из пяти вкладок:

| Вкладка | Что на ней |
|---|---|
| **Главная** | статус подключения, заряд/имя/прошивка, будильники, быстрые действия, тест уведомления |
| **Часы** | поиск и подключение, найти часы, камера, контакты и SOS, циферблат и свой фон, настройки устройства |
| **Уведомления** | доступ к уведомлениям, пересылка, «не дублировать», список приложений |
| **Здоровье** | активность за сегодня, история 7/30 дней, пульс, SpO2, давление, температура, сон, история |
| **Настройки** | соединение и автоподключение, язык, 24 ч, единицы, цель шагов, вода, сидячий режим, DND, подъём, сон, авто-пульс, вибрация, рука, энергосбережение, профиль; для V Band — фильтры уведомлений, будильники, напоминания, циферблат, устройство |

Общие паттерны Material You: `SectionCard` с закруглёнными карточками,
`Switch` для булевых настроек, `OutlinedButton`/`Button` для действий,
`AlertDialog` для добавления будильника/контакта, `ModalBottomSheet` для
сканирования, сетка циферблатов + системный выбор фото, графики/строки
истории без сторонних библиотек.

## HryFine (Watch 10 Pro Max)

| Экран(ы) в приложении | Что показывает и умеет | В OpenWatch |
|---|---|---|
| `MainActivity` | Главная: активность, сон, пульс, SpO2, давление, тренировки, сводка дня | **Главная** + **Здоровье** (сводка и кнопки измерений) |
| `HistoryOfStepActivity`, `HistoryOfSleepActivity`, `HistoryOfHrActivity`, `HistoryOfBpActivity`, `HistoryOfTempActivity`, `HistoryOfGluActivity` | История по дням с графиками | **Здоровье**: шаги 7/30 дней, пульс, давление, SpO2, сон, температура |
| `HrMeasureActivity`, `BpMeasureActivity`, `BoMeasureActivity`, `TempMeasureActivity`, `GluRecordActivity`, `GluInputActivity` | Ручной запуск измерения и ввод показателей | **Здоровье**: кнопки «Измерить» для пульса, SpO2, давления, температуры |
| `DeviceSettingActivity`, `DeviceSettingActivity`-подэкраны: `MessageRemindSetingActivity`, `SedentaryRemindSettingActivity`, `DrinkWaterSettingActivity`, `HeartRateTestActivity`, `AlarmClockRemindActivity`, `AlarmclocktimeSetingActivity`, `BasicRepetitionPeriodActivity`, `CallReminderActivity`, `SetUnitActivity`, `SportSettingActivity` | Настройки часов: уведомления, сидячий, вода, пульс, будильники, дни повтора, звонки, единицы, спорт | **Настройки** и **Главная → Будильники**; уведомления — вкладка **Уведомления** |
| `ContactActivity`, `SelectContactActivity` | Список контактов для часов, выбор из телефонной книги, быстрый вызов/SOS | **Часы → Контакты** (добавить/удалить/SOS/синхронизация) |
| `WatchFaceActivity`, `MyDialActivity`, `NewDialActivity`, `MoreDialActivity`, `OnlineDialActivity`, `DialDetailActivity`, `OwnerDialDetailActivity`, `WatchFaceEditActivity`, `WatchFaceTimeEditActivity`, `MyDialPreviewActivity`, `OnlinePaperActivity`, `MyDialHorizontalActivity`, `HorizontalDialDetailActivity` | Магазин и редактор циферблатов, свои циферблаты, предпросмотр | **Часы → Циферблат**: список/выбор и свой фон; магазин и редактор не переносим |
| `BleScanActivity`, `DeviceQrCodeActivity`, `ScanCodeActivity` | Поиск/привязка часов по QR | **Часы → Поиск часов** (`ScanSheet`), QR не нужен |
| `DeviceOtaActivity` | Обновление прошивки | **Не переносим** (риск, вне области) |
| `SportRecordActivity`, `ModeRecordActivity`, `SportStatisticsActivity`, `SportDetailsActivity`, `DeviceSportRecordActivity`, `SportActivity`, `SportSummaryActivity` | Тренировки и статистика | **Здоровье**: только дневная активность; полноценные тренировки не в v2 |
| `OldTakePhotoActivity`, `BaseCameraTakePhotoActivity`, `BaseCameraGalleryActivity`, `PhotoPreviewActivity` | Удалённая камера с часов | **Часы → Камера** (`CameraActivity`) |
| `SettingsActivity`, `UserInfoActivity`, `AccountActivity`, `AccountInfoActivity`, `AccountBindActivity`, `ThirdPartyBindActivity`, `MyPointsActivity`, `PointsDetailActivity`, `PointsMissionActivity`, `StrategyActivity`, `FeedbackActivity`, `FeedBack*`, `AboutActivity` | Профиль, аккаунт, привязки, баллы, обратная связь, о приложении | **Настройки → Профиль** и «О приложении»; аккаунт, баллы и облако не переносим |
| `PrivacyPolicyActivity`, `PrivacyManagerActivity`, `PrivacyExportDataActivity`, `PrivacyDeleteDataActivity`, `PermissionActivity`, `PermissionDetailActivity`, `CancelAccountActivity` | Приватность и разрешения | Локальная обработка в OpenWatch; системные разрешения запрашиваются по кнопке |
| `WelcomeActivity`, `SplashAdActivity`, `LoginActivity`, `NewLoginActivity`, `RegisterActivity`, `RegisterCodeActivity`, `ForgetPwdActivity`, `ChangePwdActivity`, `LoginSafeActivity`, `GameActivity` | Вход/регистрация, реклама, игры | **Не переносим** (OpenWatch без аккаунта и рекламы) |

## V Band (U77Plus / Nopointer)

| Экран(ы) в приложении | Что показывает и умеет | В OpenWatch |
|---|---|---|
| `MainActivity` | Главная: шаги, сон, здоровье, тренировки, сводка | **Главная** + **Здоровье** |
| `StepHistoryActivity`, `SleepHistoryActivity`, `HRHistoryActivity`, `BPHistoryActivity`, `BOHistoryActivity`, `HRVHistoryActivity`, `TempHistoryActivity`, `SugarHistoryActivity`, `BloodDatabaseActivity`, `UricAcidActivity`, `BloodFatActivity`, `BloodGlucoseFatActivity`, `PPGHistoryActivity`, `EcgTabulationActivity`, `ECGTestingActivity`, `EcgDetailsActivity`, `PressureTestingHistoryActivity`, `EnergyHistoryActivity`, `MoodHistoryActivity`, `EmotionHistoryActivity`, `PressureEmotionHistoryActivity`, `HRHistoryActivity` и др. | История здоровья и расширенные метрики | **Здоровье**: только то, что реально отдают часы (шаги, сон, пульс, давление, SpO2, температура); остальное скрывать по `features` |
| `HeartRateDetectionActivity`, `BloodPressureDetectionActivity`, `OxDetectionActivity`, `HrvDetectionActivity`, `TempMeasureActivity`, `BloodSugarDetectionActivity`, `StressDetectionActivity`, `PpgDetectionActivity`, `BodyFatRealTimeActivity` | Ручные измерения | **Здоровье → Измерить** (пульс, SpO2, давление, температура; по feature-флагам) |
| `WristbandSettingActivity`, `WristbandMessageSettingActivity`, `WristbandSedentarySettingActivity`, `WristbandNotRemindModeSettingActivity`, `WristbandDrinkSettingActivity`, `WristbandHrSettingActivity`, `WristbandTempSettingActivity`, `HrSettingsActivity`, `BloodPressurePushSettingsActivity`, `BloodPressureSettingsActivity`, `UnitSettingActivity`, `BackRunSettingActivity`, `DeviceSportHistoryActivity`, `DevAlarmClockListActivity`, `AlarmClockSettingActivity`, `WeekActivity` | Настройки браслета: уведомления, сидячий, DND, вода, пульс, температура, давление, единицы, спорт, будильники | **Настройки → V Band**: фильтры уведомлений, будильники, напоминания, устройство; тест уведомлений — в **Уведомления** |
| `DeviceDialSelectActivity`, `DeviceMoreDialActivity`, `CropImageActivity`, `ImageLocalActivity` | Выбор циферблата и обрезка своего фона | **Часы → Циферблат**: выбор №1–10, дата, свой фон (кроп 240×240, прогресс) |
| `ContactsListActivity` | Контакты для браслета | **Часы → Контакты**; для V Band синхронизация отключена (прошивка U77Plus игнорирует пакеты) |
| `AddBandWristbandActivity`, `AddRingScanActivity`, `SelectDeviceActivity`, `WelcomeActivity` | Привязка и выбор устройства | **Часы → Поиск часов** |
| `WristbandOtaActivity`, `RingFirmwareMenuActivity`, `RingFirmwareInfoActivity`, `RingFirmwareUpgradeActivity` | OTA браслета/кольца | **Не переносим** (риск, вне области) |
| `TrainActivity`, `TrainTimeCountDownActivity`, `TrainProgressActivity`, `SelectExerciseActivity`, `ExercisePrepareActivity`, `ExerciseGoalSettingActivity`, `ExerciseRunningActivity`, `ExerciseRecordListActivity`, `SportsTargetActivity`, `TrainMapActivity`, `TrackMapDetailActivity`, `TrackMapNewDetailActivity`, `TrainGoogleMapActivity`, `AMapNaviActivity`, `NaviSearchActivity`, `LocationPermisisonActivity` | Тренировки, GPS-карты, навигация | **Здоровье**: только дневная активность/история шагов; тренировки с GPS не в v2 |
| `LocalMusicActivity`, `SongActivity`, `BookListActivity`, `EbookActivity`, `TxtListActivity`, `ImageLocalActivity` | Музыка, книги, картинки на часах | **Не переносим**; управление музыкой с часов уже есть (BLE-кнопки) |
| `FollowMeListActivity`, `FollowMeActivity`/`FollowMethod*`, `FenceListActivity`, `FenceActivity`, `FenceTriggerRecordActivity`, `CaringModeActivity`, `CaringModeNewActivity`, `ShareMangerActivity`, `SharePhoneMangerActivity`, `ShareTipActivity`, `SleepFollowActivity`, `SleepFollowDateActivity`, `*RelativesHistoryActivity` | Геолокация, геозоны, забота о близких, доступ родственников | **Не переносим** (аккаунт, облако, приватность) |
| `QrCodeActivity`, `QrCodeUserActivity`, `ReceiptCodeTypeActivity`, `BusinessCardTypeActivity`, `NFCActivity`, `NFCEditActivity`, `ChatLingXiActivity`, `SDKWebActivity`, `WebActivity`, `AboutActivity`, `FaqListActivity`, `FaqDetailActivity`, `FeedbackActivity`, `UserInfoActivity`, `UserInfoDoctorActivity`, `FilingNumberActivity`, `FollowMethodNewActivity` | QR-визитки, NFC, чат, веб, справка, профиль/доктор | **Настройки → О приложении**; остальное не переносим |
| `OneKeyLoginActivity`, `SmsLoginActivity`, `PermissionManagementActivity`, `CollectedPersonalInfoActivity`, `ShareMangerNewActivity` | Вход по SMS, разрешения, персональные данные | **Не переносим** (OpenWatch без аккаунта) |
| `WomanActivity`, `EmotionalRecognitionActivity`, `AboutEmotionActivity`, `MusicRelaxListEmotionActivity`, `BodyFatHistoryActivity`, `UricAcidCalibrationActivity`, `BloodGlucoseCalibrationActivity`, `Debug*`, `DumpEditor`, `KeyMapCreator`, `ReadTag` | Женский календарь, эмоции, калибровки, отладка | **Не переносим** (нет в поддержанных функциях v2) |

## Что важно не потерять при переносе

1. **Один экран — одна задача:** здоровье и активность в «Здоровье», настройки
   часов в «Настройках», служебные действия (найти часы, камера, контакты,
   циферблат) в «Часах».
2. **Feature-флаги:** экраны и кнопки, которых нет у конкретной модели
   (температура, HRV, стресс, ЭКГ, женский календарь и т.п.), не показывать.
3. **Без аккаунта и сети:** всё, что в родных приложениях требует входа,
   облака, магазина, рекламы или OTA, в OpenWatch не нужно.
4. **Честные ограничения:** контакты V Band отключены (прошивка игнорирует
   пакеты), выбор циферблата HryFine прошивка игнорирует, OTA не делаем.

## Что ещё проверить на живом телефоне

Список выше собран по манифестам APK и существующим отчётам. Живой проход по
экранам обоих приложений на телефоне (сверить подписи, порядок вкладок,
скрытые/динамические экраны) остаётся сделать владельцу или при следующем
доступе к экрану Android: из proot UI чужих приложений не видно.
