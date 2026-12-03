# Отчёт проверки xabber-ng 0.1.0-alpha01

Дата: **3 декабря 2026 года**. Проверялся вариант **openProdDebug**.
Это отчёт об исполненных проверках, а не утверждение о полной XMPP-совместимости
или независимый аудит криптографии.

## Подтверждённые результаты

| Проверка | Результат |
|---|---|
| Gradle wrapper 9.6.0 | Distribution скачан штатным wrapper, SHA-256 проверен wrapper |
| Основной APK | `assembleOpenProdDebug` — PASS |
| Unit tests | **67 tests / 15 suites; 0 failures, 0 errors, 0 skipped** |
| Instrumentation APK | `assembleOpenProdDebugAndroidTest` — PASS |
| Установка на Android API 37.2 | Основной и тестовый APK: `adb install` — Success; x86_64, `PAGE_SIZE=16384` |
| Instrumented tests на эмуляторе | **Не пройдены:** процессы завершены до начала тестовых методов, см. ниже |
| Первый запуск UI | Отрисован `LoadActivity`; полный сценарий первого входа пока не подтверждён |
| Android Lint | **0 errors/fatal, 1833 warnings, 1 hint** |
| Подпись APK | `apksigner verify` — PASS, APK Signature Scheme v2 |
| ZIP alignment | `zipalign -c -P 16 -v 4` — PASS |
| ELF alignment | Все PT_LOAD сегменты Realm JNI имеют alignment ≥16384 и совместимые offsets |
| Native ABI | arm64-v8a, armeabi-v7a, x86, x86_64; `.so` лежат без сжатия |
| Установочный ID / label | `org.xabber.ng` / `xabber-ng` |
| Manifest SDK | min SDK 26, target SDK 37; compile SDK 37.2 |
| Прямое выполнение wrapper | `./scripts/verify.sh --stacktrace` — BUILD SUCCESSFUL |

Точная конфигурация: Microsoft OpenJDK 21.0.13.1, Java 17 source/target,
Gradle 9.6.0, AGP 9.4.0, Android SDK Platform 37.2, Build Tools 37.0.0.
Финальный build завершился успешно за 1 мин 45 с. Это время инкрементального прогона,
не benchmark холодной сборки.

## Unit tests

| Набор | Пройдено | Ошибок |
|---|---:|---:|
| `CustomDomainVerifierTest` | 3 | 0 |
| `OmemoEnvelopeTest` | 5 | 0 |
| `RefFileTest` | 2 | 0 |
| `RefMediaTest` | 1 | 0 |
| `ReferencesManagerTest` | 9 | 0 |
| `ReferencesProviderTest` | 10 | 0 |
| `SessionsProviderTest` | 2 | 0 |
| `XTokenProviderTest` | 1 | 0 |
| `SerialExecutorTest` | 2 | 0 |
| `SealedDataTest` | 9 | 0 |
| `AttachmentStorageTest` | 4 | 0 |
| `PlaintextUploadGuardTest` | 4 | 0 |
| `TransferPolicyTest` | 5 | 0 |
| `LocalNetworkAccessTest` | 4 | 0 |
| `MessageTrustTest` | 6 | 0 |

Тесты проверяют в том числе AEAD tampering/AAD, отказ небезопасных TLS names,
контекст аккаунта и адресата в receipts/carbons/MAM, XML unknown-child handling,
очистку OMEMO envelope, последовательность очереди, safe filenames, HTTPS slot
headers и запрет plaintext upload после изменения обязательной политики.
Robolectric применяется к тестам Android HTML/Pair, а parser tests используют
реальный JVM StAX. Dummy returnValues для Android methods не включались.

## Lint и технический долг

Исправлены все ошибки текущего настроенного lint-прогона без создания baseline,
скрывающего новые ошибки. В конфигурации явно отключены `MissingTranslation` и
`InvalidPackage`; остальные найденные ошибки не подавлялись глобально.
Оставшиеся предупреждения включают legacy RTL layout, unused resources,
accessibility descriptions, typography и deprecated APIs. Их число не выдается
за ноль. Trust-all warnings в Smack/BC относятся к классам зависимостей;
приложение использует обязательную системную проверку цепочки и имени сервера.

Устаревший Realm Gradle plugin ещё требует `android.newDsl=false`; Gradle сообщает
о deprecated APIs перед Gradle 10. RxJava 1 и часть старых Android Views остаются.
Release/R8 и публикация в магазине в этой поставке не проверялись.

## Запуск и интеграция

Основной и тестовый APK установлены на **Android 17 QPR2 / API 37.2,
x86_64, 16 КБ**: обе команды установки вернули `Success`, Package Manager
показал оба пакета, `getconf PAGE_SIZE` вернул `16384`.

Доступный стенд работает через программную эмуляцию TCG, без KVM. Два запуска
`am instrument` завершились сообщением `Process crashed` **до результатов
первого тестового метода**. История завершения Android показывает:

- При 2 ГБ RAM: `LOW_MEMORY`, status 9.
- При 3 ГБ RAM: `ANR / BIND APPLICATION ANR`, `failed to complete startup`.

Это **неуспешные прогоны**, а не два пройденных теста. Исключение/assertion
самого теста не получены. Журнал показывает очень медленную верификацию классов
ART, в том числе в AndroidX Test; результаты этого стенда не дают оценки
производительности на телефоне и не позволяют объявить приложение полностью
проверенным во время работы.

При обычном запуске завершился `Application.onCreate`, отрисован собственный
экран `LoadActivity`, запущен foreground service и продолжилась фоновая загрузка
Smack providers. Переход через весь первый запуск, ввод аккаунта и чат пока
не подтверждены. `am start -W` сообщил timeout; это не записано как успешный
полный UI smoke test. Последнее наблюдение показало системный диалог
`System UI isn't responding`; дальнейший прогон на этом стенде остановлен.
Сырые результаты, причины завершения и снимки экрана сохранены в
`docs/validation/`.

Не выполнена живая проверка XMPP-обмена между двумя устройствами/клиентами,
OMEMO identity rotation на реальном сервере, MAM после переустановки, переходов
между сетями и длительной работы в Doze. Нет результатов физического устройства.
Описание реализации и ограничений находится в `PROTOCOL.md` и `SECURE_STORAGE.md`.

## Подпись и целостность

APK **debuggable**, подписан тестовым Android Debug key, а не production key
владельца проекта. Это устанавливаемая alpha для проверки. Для публичного релиза
нужны постоянная закрытая подпись, отдельный release build и интеграционные проверки.
Приватные ключи подписи в source ZIP не входят.

APK SHA-256:

```text
81f28b26c21076a875f9faa24a51eb7066e308ac0b45d72abe03f9a0ab1d976b
```

Размер APK: **61633010 bytes**. Машинные данные и вывод подписи лежат в
`docs/validation/`. Итоговые SHA-256 файлов поставки публикуются отдельно в
`SHA256SUMS.txt`.

## Повторение проверок

```sh
./scripts/verify.sh
./gradlew --no-daemon :xabber:connectedOpenProdDebugAndroidTest
```

Вторая команда требует готовое подключённое Android-устройство/эмулятор.
`REALM_DISABLE_ANALYTICS=true` задаётся wrapper до Gradle. Для IDE/system Gradle
нужно задать эту переменную самостоятельно; settings.gradle прервёт build, если
analytics opt-out/CI/offline mode отсутствуют.

### Подготовка 0.5 — системный установщик, Android 8 (API 26)

На выделенном AVD с debug-сборкой org.xabber.ng 10001 включено разрешение «Allow from this source» для Xabber-NG. Тестовый APK 10002 с той же debug-подписью помещён через ADB в закрытый кеш приложения. Из UID приложения отправлен ACTION_INSTALL_PACKAGE с URI FileProvider и разрешением на чтение. Системный диалог распознал обновление существующего приложения. После подтверждения PackageManager показал versionCode 10002. Это проверяет передачу APK системному установщику. Сетевую загрузку и возврат из настроек в AboutActivity нужно проверить через интерфейс клиента отдельно.

### Подготовка 0.5 — загрузка Go-библиотеки из Java

На AVD Android 17 (API 37, x86_64) прошёл Omemo2BindingTest. Установленный APK загрузил JNI-библиотеку, Java передала XML списка устройств в Go и получила оба идентификатора, включая 2147483647. Запущен только новый тест, результат OK (1 test). Это проверяет интеграцию привязки и упаковку APK. Шифрование и восстановление сеанса в этом сценарии не выполнялись.

### Подготовка 0.5 — состояние OMEMO2 на Android

На API 37 прошёл Omemo2StateTest. После штатной инициализации ключа Realm две отдельные связи с SQLite увидели одну версию снимка аккаунта. Устаревшая запись была отклонена, другой bare JID получил пустое хранилище. Снимки шифруются KeystoreCipher с привязкой к аккаунту и ревизии в AAD. Проверка выполнялась на тестовых байтах. Сохранение и восстановление реального Double Ratchet-сеанса ещё требуется проверить.

API 37: deviceIdentitySurvivesReopening прошёл с реальным движком omemo-go. После закрытия SQLite-соединения и повторной загрузки зашифрованного состояния совпал публичный ключ устройства OMEMO2. Проверка не включала обмен сообщениями.

Тест TestLocalBundle проверил формирование XML для PEP из реальных публичных ключей omemo-go. После повторной загрузки снимка идентификатор устройства и XML совпали. В этом тесте не участвовал XMPP-сервер.
TestPeerBundle на Windows проверил разбор публичного пакета OMEMO2 и отказ при подмене байта подписи, повторе ключа, подмене пространства имён и добавлении второго корневого элемента. Обмен по сети в этот тест не входит.
TestExchangeWire проверяет двоичный формат OMEMOKeyExchange первого сообщения, сохранение исходных байтов вложенного сообщения и отказ при усечении, повторе или пропуске обязательного поля. Проверка прошла на Windows.
TestEncryptedStanzaAddressesEachAccount проверил адресацию ключей в исходящем encrypted XML: одинаковый номер устройства у разных JID допустим, повтор у одного JID отклоняется. Проверены sid отправителя и сериализация шифротекста.
TestIncomingDeviceSelection проверяет выбор ключа для локальных JID и номера устройства по входящему OMEMO2 XML. Чужой JID с совпадающим номером устройства, повтор локального ключа, несколько payload и лишний корневой элемент проверены отдельно.
TestExchangeAcrossReopenedSnapshots объединил реальные ключи двух устройств, XML-пакеты, первый обмен X3DH и продолжение Double Ratchet. Три сообщения в двух направлениях расшифрованы после повторного открытия снимков при каждом ходе. Использовался локальный тестовый каталог устройств без сети и без Android UI.
На Android API 37 проверены четыре обозначения режима отправки. Цвета открытого режима и OMEMO2 проверены по снимкам экрана, для раннего OMEMO и обязательного OTR инструментальный тест сверил видимую подпись и цвет текста в ChatActivity. Проверен ответ Converse из серверного архива MAM через обработчик приложения, включая кириллицу и составные эмодзи. Проверена загрузка файла из системного проводника и побайтовое совпадение скачанного вложения у второго аккаунта.
Android API 37, Openfire 5.1.2: две отдельные TLS-сессии тестовых аккаунтов согласовали OTR v3 и перешли в ENCRYPTED. В обоих направлениях проверены формат передаваемого шифротекста и точное совпадение расшифрованного текста с кириллицей и эмодзи. После завершения сеанса второе устройство протокола перешло в FINISHED. Обе стороны работали внутри одного эмулятора, сетевой обмен шёл через сервер. OK (1 test), 1.14 s.
Ранний OMEMO, API 37 ↔ Slixmpp-OMEMO 2.2.0 / Oldmemo 2.1.0, Openfire 5.1.2: у исходящего элемента Smack проверен namespace eu.siacs.conversations.axolotl. Независимый клиент расшифровал точную строку с кириллицей и эмодзи и отправил ответ с legacy-элементом. Android подтвердил тело через слушатель раннего OMEMO. OK (1 test), соединение Slixmpp использовало TLS 1.3. В отдельном прогоне Converse 14.0.1 не отобразил legacy-сообщение за отведённое время.
