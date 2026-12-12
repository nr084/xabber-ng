# Сборка, тесты и релизы

| Параметр | Текущее значение |
| --- | --- |
| Минимальная версия | Android 8.0, `minSdk 26` |
| Целевая версия | Android 17, `targetSdk 37` |
| SDK компиляции | Android 17 QPR2, `compileSdk 37.2` |
| JDK и уровень исходников | Temurin 27.0.1.1+4, Java 17 |
| Gradle и AGP | 9.9.4 и 9.5.3 |
| Android Build Tools | 37.0.0 |

Google Play требует целевой API 36 или выше для новых приложений и обновлений Android-телефонов на 3 декабря 2026 года. Минимальную версию устройства задаёт отдельный параметр `minSdk`. [Требования Google Play](https://support.google.com/googleplay/android-developer/answer/11926878)

Перед выпуском сверяйте стабильные версии JDK, AGP и Gradle, проверяйте их совместимость и обновляйте закреплённые версии и контрольную сумму Gradle Wrapper. [Temurin](https://adoptium.net/support/) · [AGP](https://developer.android.com/build/releases/gradle-plugin) · [Gradle](https://docs.gradle.org/current/userguide/compatibility.html)

Сборка использует системную реализацию XML Pull Parser на Android, чтобы R8 не получал дубликат платформенного класса. Тестовый ASM обновлён для чтения байткода JDK 27 в Robolectric. Windows-путь с кириллицей поддерживается параметром `android.overridePathCheck` в настройках проекта.

## Проверки выпуска

- Объединяй связанные проверки в крупные пакеты и запускай все затронутые сценарии одним прогоном на одной сборке. В отчёте фиксируй результат каждого сценария. После исправления повторяй упавшие и затронутые проверки, а для уже пройденных сценариев без изменений используй предыдущий результат.

Перед запуском сверьте изменения с последним успешным прогоном каждого сценария. Повторяйте только затронутые тесты, включая случаи, когда изменились их зависимости, ресурсы, конфигурация или сам тест. Для остальных укажите в отчёте прежний результат и версию, на которой он получен. Новые сценарии и сценарии без успешного результата требуют проверки.

```sh
./gradlew --no-daemon :xabber:testOpenProdDebugUnitTest :xabber:lintOpenProdDebug
./gradlew --no-daemon :xabber:connectedOpenProdDebugAndroidTest
./gradlew --no-daemon :xabber:assembleOpenProdRelease
```

Инструментальные тесты проверяют запуск и переход к форме XMPP-аккаунта с обязательным TLS, операции Android Keystore и миграцию зашифрованного Realm. Тест первого запуска рассчитан на чистую установку. Для проверки границ совместимости используйте отдельные AVD для `targetSdk` и `minSdk`. Установите подписанный APK и дождитесь появления стартового экрана на каждом стенде.

## Имена и подпись файлов

Для GitHub Releases файл автономной сборки называется `xabber-ng-<versionName>-apk.apk`. Например, `xabber-ng-0.1.0-alpha01-apk.apk`. Суффикс описывает канал поставки. Отдельные каналы могут использовать `-play`, `-huawei` и соответствующие расширения файлов.

Начиная с 0.6.0 в единственный актуальный GitHub Release прикладывайте универсальный APK и отдельные APK для каждой поддерживаемой архитектуры. Все файлы относятся к каналу `apk`. Универсальный APK остаётся основной ссылкой для скачивания.

| Содержимое | Имя файла |
| --- | --- |
| Все поддерживаемые ABI | `xabber-ng-<versionName>-apk.apk` |
| ARM 64 бита (`arm64-v8a`) | `xabber-ng-<versionName>-apk-arm8a.apk` |
| ARM 32 бита (`armeabi-v7a`) | `xabber-ng-<versionName>-apk-arm7a.apk` |
| Intel 64 бита (`x86_64`) | `xabber-ng-<versionName>-apk-x86_64.apk` |
| Intel 32 бита (`x86`) | `xabber-ng-<versionName>-apk-x86.apk` |

Каждый файл должен устанавливаться самостоятельно. Используйте один applicationId и ключ подписи. Проверяйте состав нативных библиотек и SHA-256 каждого файла. При обновлении универсальной установки скачивайте универсальный APK, для архитектурной установки — APK той же архитектуры.

Начиная с 0.6.1 комплект из пяти APK собирается одним запуском Gradle с параметром `xabberApkAbi=all`. Gradle переиспользует результаты компиляции и формирует отдельные APK на этапе упаковки. Клиент определяет вариант по нативным библиотекам в установленном APK. Этот же вариант отображается в разделе «О программе» и используется при выборе обновления.

Функциональную приёмку на эмуляторе проводите на одном универсальном APK. Для отдельных APK достаточно статически сверить версию, подпись, состав ABI и SHA-256 каждого файла. Выбор файла обновления по подтипу и случай отсутствующего файла проверяйте автоматическими тестами. Если нужного подтипа в релизе нет, приложение показывает понятное сообщение.

При сборке и перед загрузкой, включая возобновление загрузки, релизный сценарий сверяет подпись Xabber NG, выравнивание APK, идентификатор приложения, версию и набор ABI каждого файла. Перед загрузкой он также сверяет SHA-256 с манифестом сборки и проверяет, что код версии одинаков во всём комплекте. DEX-файлы сравниваются по именам и SHA-256. Расхождение останавливает выпуск.

Gradle собирает неподписанный release APK. Подпишите его локальным `apksigner`, после чего выполните `apksigner verify` и `zipalign -c -P 16 4`. Сохраните проверенный APK и SHA-256, затем удалите промежуточные файлы и заменённые сборки того же канала.

## Файлы подписи и Git

Материалы подписи и инструменты хранятся рядом с каталогом исходников. Git отслеживает исходники и открытую документацию. Keystore, параметры подписи, пароли, токены и агентские инструкции остаются локальными. Пароли передаются процессу `apksigner` через временные переменные окружения.

Команда `git config core.hooksPath scripts` включает локальную проверку индекса. Хук отклоняет игнорируемые файлы, добавленные в индекс, и ищет распространённые форматы ключей и токенов. Перед публикацией повторите проверку индекса. В GitHub Releases загрузите подписанный APK и укажите контрольную сумму.

Для текущей ветки 0.5 Gradle собирает встроенную AAR из third_party/omemo2/ задачей bindOmemo2. Требуются Go 1.27.5, Android NDK r30 30.0.16248370, gomobile и gobind из golang.org/x/mobile версии, закреплённой в third_party/omemo2/go.mod. Добавьте go, gomobile, gobind и javac в PATH, укажите ANDROID_HOME и ANDROID_NDK_HOME. Локальный build-local.ps1 задаёт эти пути из .tools. Gradle помещает сгенерированный архив в каталог сборки.
Перед каждым выпуском сравните закреплённые версии зависимостей Gradle и Go и ревизии компонентов third_party с опубликованными upstream-релизами. Для компонентов без версионных релизов проверьте изменения после закреплённой ревизии. Запишите дату проверки, доступное обновление, решение об обновлении или причину отсрочки и результаты затронутых тестов.

Начиная с 0.8.0 задача `buildMonoclesJni` также собирает Rust-адаптер OMEMO2-PQ. Нужны Cargo, стабильная версия Rust из файла `third_party/pq-omemo-2/rust-toolchain`, `protoc` и установленные Rust targets для выбранных ABI. На Windows используйте Rust с MSVC и запускайте сборку из среды Visual Studio Build Tools. Версия NDK указана в `xabber/build.gradle`. Ревизия, лицензия и изменения vendored-библиотеки описаны в [XABBER-UPSTREAM.md](../third_party/pq-omemo-2/XABBER-UPSTREAM.md).

Для кандидата 0.8.0 от 7 декабря сверены стабильные Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3 и Rust 1.100.1. [Temurin](https://adoptium.net/support/) · [Gradle](https://docs.gradle.org/9.9.3/release-notes.html) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://doc.rust-lang.org/releases.html)

Координаты Gradle и Go сохранены со сверки от 7 декабря ниже. Для нового модуля `third_party/pq-omemo-2` выбран upstream-коммит `a06359b299fa9b94281fa1beebd3465664cc93d1`, с которым проверен двусторонний обмен с Monocles Chat 2.3.1. Смена ревизии Rust-библиотеки требует повторной проверки обмена и восстановления сеансов.

### Проверка перед 0.8.22 · 12 декабря 2026

Подтверждены Temurin 27.0.1.1+4, Gradle 9.9.4, AGP 9.5.3, Rust 1.100.1 и Go 1.27.5. Ревизия OMEMO 2-PQ совпадает с upstream HEAD `a06359b299fa9b94281fa1beebd3465664cc93d1`. Версии зависимостей сохранены, чтобы ограничить выпуск исправлениями чатов и списка контактов. Среди доступных обновлений Go — omemo-go 0.4.0, xochimilco 0.1.0, golang/protobuf 1.5.4, goldmark 1.8.7, x/image 0.49.0, x/mod 0.44.0, x/net 0.65.0, x/sys 0.51.0, x/tools 0.54.0 и новые ревизии x/mobile, x/exp/shiny и x/telemetry. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [Google Maven](https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml) · [Rust](https://doc.rust-lang.org/releases.html) · [Go](https://go.dev/dl/)

Сверка Maven показала Smack 4.5.0, OkHttp 5.5.1, UnifiedPush 3.3.6, Glide 5.0.10, Material 1.14.0, Robolectric 4.18.1, WebRTC 150.7871.10, AppCompat 1.8.0, Core 1.19.1, Activity 1.13.0 и Browser 1.10.0. Эти обновления оставлены для отдельной проверки.

### Проверка перед 0.8.4 · 8 декабря 2026

Официальные источники подтверждают Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1 и Go 1.27.4. Сетевой граф и встроенные протокольные библиотеки в 0.8.4 закреплены на тех же версиях, что в 0.8.3. Переход на Smack 4.5.0 и другие обновления из таблицы ниже отложен до отдельной приёмки соединения, вложений, уведомлений и прежних сеансов шифрования. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://doc.rust-lang.org/releases.html) · [Go](https://go.dev/dl/)

### Проверка перед 0.8.3 · 8 декабря 2026

Подтверждены стабильные Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3 и Rust 1.100.1. Использован Go 1.27.4. Сверка графа XMPP и криптографии от этой же даты приведена ниже. Закреплённые версии сохранены для исправлений интерфейса и управления уже опубликованными устройствами раннего OMEMO. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://doc.rust-lang.org/releases.html)

Повторная сверка Maven подтвердила доступные стабильные обновления Smack 4.4.8 → 4.5.0, OkHttp 4.12.0 → 5.5.1, UnifiedPush 3.0.10 → 3.3.6, Glide 4.16.0 → 5.0.10, Material 1.13.0 → 1.14.0 и Robolectric 4.16.1 → 4.18.1. Закреплённая ревизия OMEMO 2-PQ совпадает с upstream HEAD. Список обновлений Go совпадает с результатом 0.8.2. [Google Maven](https://maven.google.com/) · [Maven Central](https://central.sonatype.com/) · [pq-omemo-2](https://codeberg.org/monocles/pq-omemo-2)

### Проверка перед 0.8.2 · 8 декабря 2026

Сборка использует стабильные Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1 и Go 1.27.4. Закреплённая ревизия pq-omemo-2 совпадает с upstream HEAD. В графе Go доступны omemo-go 0.2.0, xochimilco 0.1.0, golang/protobuf 1.5.4 и goldmark 1.8.7, а также новые ревизии x/exp/shiny и x/telemetry. Выпуск сохраняет проверенный граф, чтобы ограничить изменения раннего OMEMO чтением опубликованных ключей. [Temurin](https://github.com/adoptium/temurin27-binaries/releases) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://doc.rust-lang.org/releases.html) · [Go](https://go.dev/dl/)

### Проверка перед 0.8.1 · 7 декабря 2026

Подтверждены Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3 и Rust 1.100.1. HEAD библиотеки pq-omemo-2 совпал с закреплённой ревизией `a06359b299fa9b94281fa1beebd3465664cc93d1`. Повторная сверка Go показала те же доступные обновления, что перечислены ниже. Координаты Gradle и встроенных компонентов сверены в тот же день и сохранены для исправлений интерфейса и статуса подключения. [Temurin](https://github.com/adoptium/temurin27-binaries/releases) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://doc.rust-lang.org/releases.html)

### Проверка перед 0.7.8 · 7 декабря 2026

Подготовительная сборка сохраняет актуальные стабильные версии Temurin 27.0.1.1+4, Gradle 9.9.3 и AGP 9.5.3. [Temurin](https://adoptium.net/support/) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes)

`go list -mod=readonly -u -m all` показал обновления omemo-go 0.1.3 → 0.2.0, xochimilco e10aed621610 → 0.1.0, golang/protobuf 1.5.0 → 1.5.4 и goldmark 1.4.13 → 1.8.7, а также новые ревизии x/exp/shiny и x/telemetry. В кандидате граф Go сохранён. Обновление библиотеки OMEMO требует проверки существующих сеансов и хранения ключей, поэтому его следует проводить отдельно от изменения экрана шифрования.

| Компонент | Закреплено → доступно |
| --- | --- |
| AndroidX | Activity 1.11.0 → 1.13.0, AppCompat 1.7.1 → 1.8.0, Browser 1.9.0 → 1.10.0, Core 1.17.0 → 1.19.1 |
| Интерфейс и изображения | Material 1.13.0 → 1.14.0, Glide 4.16.0 → 5.0.10 |
| Сеть | Smack 4.4.8 → 4.5.0, OkHttp 4.12.0 → 5.5.1, UnifiedPush 3.0.10 → 3.3.6 |
| Остальное | Commons IO 2.21.0 → 2.22.0, Commons Lang 3.20.0 → 3.22.0, Mockito 5.21.0 → 5.25.0, Robolectric 4.16.1 → 4.18.1 |
| Встроенные компоненты | TextDrawable и maskededittext совпадают с upstream. У Emojicon нет тегов, точная ревизия исходной копии неизвестна. У otr4j закреплён 309d39c, upstream HEAD 3d157e7. |

Версии Gradle-зависимостей сохранены в кандидате. Переход на новые Smack, OkHttp, Glide и UnifiedPush требует отдельных проверок соединения, вложений, эскизов и фоновых уведомлений. Встроенный otr4j сохранён до сквозной проверки обновлённого OTR. [Google Maven](https://maven.google.com/) · [Maven Central](https://central.sonatype.com/) · [otr4j](https://github.com/redsolution/otr4j)

### Проверка перед 0.5.0 · 3 декабря 2026

Сравнение прямых координат Gradle выполнено по метаданным Google Maven и Maven Central. Для Go проверен граф командой `go list -mod=readonly -u -m all`. Для встроенных библиотек проверены ревизии и теги upstream. Версии в этой сборке закреплены. Переход на новые версии требует проверки совместимости и затронутых сценариев.

| Компонент | Результат |
| --- | --- |
| OMEMO2 | Адаптер Xabber NG расположен в `third_party/omemo2`. Закреплён omemo-go v0.1.3, доступна v0.2.0. Перед переходом проверить чтение существующего состояния, доверие к устройствам и обмен с независимым клиентом. |
| otr4j | Ветка upstream разошлась с закреплённой ревизией: 50 коммитов с одной стороны, 4 с другой. Нужен отдельный перенос с проверкой OTR v3. |
| Emojicon | Встроенная копия происходит из исходников Xabber, точная ревизия библиотеки не установлена. Upstream HEAD `70bdd373`, опубликованных тегов не обнаружено. |
| TextDrawable и maskededittext | Закреплённые ревизии совпали с HEAD upstream. |

Сверенные прямые зависимости сборки (закреплённая и доступная числовая версия):

~~~text
androidx.activity:activity 1.11.0 -> 1.13.0
androidx.appcompat:appcompat 1.7.1 -> 1.8.0
androidx.browser:browser 1.9.0 -> 1.10.0
androidx.core:core 1.17.0 -> 1.19.1
androidx.legacy:legacy-support-v13 1.0.0 -> 1.0.0
androidx.test:runner 1.7.0 -> 1.7.0
androidx.test.ext:junit 1.3.0 -> 1.3.0
com.android.tools:desugar_jdk_libs 2.1.5 -> 2.1.5
com.android.tools.build:gradle 9.5.3 -> 9.5.3
com.github.bumptech.glide:glide:4.16.0 -> 5.0.10
com.google.android.material:material 1.13.0 -> 1.14.0
com.google.zxing:android-integration:3.3.0 -> 3.3.0
com.melnykov:floatingactionbutton:1.3.0 -> 1.3.0
com.soundcloud.android:android-crop:1.0.1 -> 1.0.1
com.squareup.okhttp3:logging-interceptor:4.12.0 -> 5.5.1
com.squareup.okhttp3:okhttp:4.12.0 -> 5.5.1
com.squareup.retrofit2:adapter-rxjava:3.0.0 -> 3.0.0
com.squareup.retrofit2:converter-gson:3.0.0 -> 3.0.0
com.squareup.retrofit2:retrofit:3.0.0 -> 3.0.0
commons-io:commons-io:2.21.0 -> 2.22.0
de.hdodenhof:circleimageview:3.1.0 -> 3.1.0
eu.davidea:flexible-adapter:5.1.0 -> 5.1.0
io.reactivex:rxandroid:1.2.1 -> 1.2.1
io.reactivex:rxjava:1.3.8 -> 1.3.8
io.realm:realm-gradle-plugin:10.19.0 -> 10.19.0
junit:junit:4.13.2 -> 4.13.2
me.relex:circleindicator:2.1.6 -> 2.1.6
org.apache.commons:commons-lang3:3.20.0 -> 3.22.0
org.bouncycastle:bcpkix-jdk18on:1.87 -> 1.87
org.bouncycastle:bcprov-jdk18on:1.87 -> 1.87
org.greenrobot:eventbus:3.3.1 -> 3.3.1
org.igniterealtime.smack:smack-android-extensions:4.4.8 -> 4.5.0
org.igniterealtime.smack:smack-experimental:4.4.8 -> 4.5.0
org.igniterealtime.smack:smack-omemo-signal:4.4.8 -> 4.5.0
org.igniterealtime.smack:smack-resolver-minidns:4.4.8 -> 4.5.0
org.igniterealtime.smack:smack-tcp:4.4.8 -> 4.5.0
org.igniterealtime.smack:smack-xmlparser-stax:4.4.8 -> 4.5.0
org.igniterealtime.smack:smack-xmlparser-xpp3:4.4.8 -> 4.5.0
org.mockito:mockito-core:5.21.0 -> 5.25.0
org.ow2.asm:asm-bom:9.11.1 -> 9.11.1
org.robolectric:robolectric:4.16.1 -> 4.18.1
~~~

### Домашняя страница выпуска 0.6

В 0.6.0 публикуйте весь реализованный объём дорожной карты после основных функциональных и релизных проверок. В описании укажите проверенные конфигурации. Групповые звонки реализовать в 0.6.1. Проверку продолжения существующих сеансов OMEMO и OMEMO 2 после обновления, основной сценарий группового звонка с подключением и выходом участников и расширенную матрицу совместимости провести в 0.6.1. В 0.6.1 также проверить входящий медиасеанс личного звонка на принимающем устройстве. Результаты включить в отчёт 0.6.1.

Переработать структуру и оформление GitHub Pages на русском и английском языках. С первого экрана доступны скачивание актуального APK, переход в репозиторий и смена языка. Проверенные возможности 0.6 показать на реальных скриншотах этого выпуска. Запланированные возможности 0.7 разместить отдельно. Перед публикацией проверить навигацию, читаемость скриншотов и ссылки в обеих языковых версиях на узком и широком экране.

### Проверка зависимостей перед 0.7.0 · 6 декабря 2026

Для комплекта из коммита `aae7cd3` сверены прямые координаты Gradle в Google Maven и Maven Central, граф Go через `go list -mod=readonly -u -m all` и ревизии встраиваемых библиотек в upstream. Подписанный комплект сохраняет версии, с которыми прошёл приёмку.

| Компонент | Закреплено → доступно | Решение |
| --- | --- | --- |
| WebRTC Android | 150.7871.09 → 150.7871.09 | Сохранена версия, на которой проверены JNI после R8 и личные звонки. |
| UnifiedPush Connector | 3.0.10 → 3.3.6 | Сохранена версия подписанного прогона. Для обновления нужен новый прогон регистрации, отзыва и пробуждения. |
| Smack | 4.4.8 → 4.5.0 | Переход на неизменяемые объекты пакетов требует проверки обработчиков XMPP и существующих сеансов OMEMO. |
| OMEMO 2 / Go | omemo-go 0.1.3 → 0.2.0, xochimilco e10aed621610 → 0.1.0, x/mobile 1141fba19917 → та же ревизия | Для смены криптобиблиотек требуется проверка сохранённых ключей и сеансов. Граф Go в этом выпуске сохранён. |
| AndroidX и Material | activity 1.11.0 → 1.13.0, appcompat 1.7.1 → 1.8.0, browser 1.9.0 → 1.10.0, core 1.17.0 → 1.19.1, Material 1.13.0 → 1.14.0 | Сохранены версии приёмки Android 8 и 17. |
| Сеть и вложения | OkHttp 4.12.0 → 5.5.1, Glide 4.16.0 → 5.0.10, Commons IO 2.21.0 → 2.22.0 | Обновление отложено до повторной проверки загрузок, установки APK и изображений. |
| OTR | Bundle 309d39ce → upstream 3d157e76, последний опубликованный тег v0.24 | Сохранена закреплённая копия с локальными изменениями. |
| TextDrawable и maskededittext | 558677ea и 0228a1c3 совпадают с upstream HEAD | Обновление не требуется. |
| Emojicon | Upstream v1.4.2, HEAD c96c4a4f | Модуль отсутствует в графе релизного APK. Используются системные эмодзи. |
| Robolectric | 4.16.1 → 4.18.1 | Закреплённая версия сохранена для тестов этого кандидата. |

[Google Maven](https://maven.google.com/) · [Maven Central](https://central.sonatype.com/) · [Модуль omemo-go](https://pkg.go.dev/github.com/jim-ww/omemo-go) · [Upstream OTR](https://github.com/redsolution/otr4j)

### Скриншоты выпуска 0.7.0

На подписанном универсальном APK проверьте установление личного аудио- и видеосеанса после ответа собеседника. Дождитесь соединения и удалённого видео. Этот прогон проверяет загрузку WebRTC через JNI после обработки R8. Проверки интерфейса и звонков на отладочной сборке сохраняйте в отчёте отдельно.

На подписанном универсальном APK 0.7.0 снять полноэкранный аудио- и видеозвонок с синтетическими аккаунтами. Для каждой локали показать активный вызов, кнопку завершения, выбор аудиоустройства и управление камерой в видеозвонке. Проверить, что в кадре нет реальных адресов и личных данных. Добавить снимки в галерею GitHub Pages с подписями и альтернативным текстом на языке раздела. Обновить ссылку скачивания и заголовок выпуска в обеих версиях страницы после проверки опубликованного APK.

### Проверка перед 0.7.2 · 6 декабря 2026

Официальные страницы подтвердили Temurin 27.0.1.1+4, Gradle 9.9.3 и AGP 9.5.3. Сравнение с опубликованным тегом выявило добавление AndroidX Emoji Picker 1.7.0. Остальные координаты Gradle и исходники third_party используют закреплённые версии из сверки 0.7.0 от той же даты. Граф Go повторно сверили через `go list -mod=readonly -u -m all`. Для omemo-go доступна 0.2.0, для xochimilco — 0.1.0, x/mobile остаётся на 1141fba19917. Версии OMEMO зафиксированы для совместимости с ранее сохранёнными сеансами. Обновления вспомогательных модулей Go перенесены в отдельный прогон зависимостей.

[Temurin](https://adoptium.net/support/) · [Gradle 9.9.3](https://docs.gradle.org/9.9.3/release-notes.html) · [AGP](https://developer.android.com/reference/tools/gradle-api) · [AndroidX Emoji2](https://developer.android.com/jetpack/androidx/releases/emoji2)

### Проверка перед 0.7.3 · 6 декабря 2026

Для сборки подтверждены Temurin 27.0.1.1+4, Gradle 9.9.3 и AGP 9.5.3. Координаты Gradle и закреплённые версии в third_party совпадают с проверкой 0.7.2 от той же даты. Повторный аудит Go показал omemo-go 0.1.3 → 0.2.0, xochimilco e10aed621610 → 0.1.0 и неизменившуюся ревизию x/mobile 1141fba19917. Для этого выпуска сохранены закреплённые версии. Обновление криптографических библиотек требует отдельной проверки существующих сеансов.

[Temurin](https://adoptium.net/support/) · [Gradle 9.9.3](https://docs.gradle.org/9.9.3/release-notes.html) · [AGP](https://developer.android.com/reference/tools/gradle-api)

### Проверка перед 0.7.4 · 7 декабря 2026

Для выпуска подтверждены Temurin 27.0.1.1+4, Gradle 9.9.3 и AGP 9.5.3. Координаты Gradle и закреплённые версии third_party сохранены после сверки 0.7.3. AndroidX Emoji2 1.7.0 остаётся стабильной версией. Для Go доступны omemo-go 0.2.0 вместо 0.1.3, xochimilco 0.1.0 вместо e10aed621610 и protobuf 1.5.4 вместо 1.5.0. Обновления вспомогательных модулей и криптографии требуют отдельного прогона. Этот выпуск сохраняет проверенный граф зависимостей.

[Temurin](https://adoptium.net/temurin/releases/?version=27) · [Gradle](https://docs.gradle.org/current/release-notes.html) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [AndroidX Emoji2](https://developer.android.com/jetpack/androidx/releases/emoji2)

### 0.7.6 · проверка зависимостей

- Сборка использует Temurin 27.0.1.1+4, Gradle 9.9.3 и AGP 9.5.3. Стабильные версии сверены по сайтам поставщиков. [Temurin](https://adoptium.net/support/) · [Gradle](https://docs.gradle.org/current/release-notes.html) · [AGP](https://developer.android.com/reference/tools/gradle-api)
- Закреплённые версии сторонних Android-компонентов и модулей third_party совпадают с 0.7.5. Правила R8 дополнены регистрацией DH из Bouncy Castle 1.87. Go сообщил о доступном omemo-go 0.2.0, xochimilco 0.1.0, goldmark 1.8.7 и новых снимках shiny и telemetry. Обновления вынесены за пределы исправительного выпуска.

### Проверка перед 0.8.5 · 8 декабря 2026

Сборка сохраняет Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1 и Go 1.27.4. Координаты Gradle, Go и third_party не менялись с сегодняшней сверки 0.8.4. Smack 4.5.0 и прочие доступные обновления остаются в таблице аудита для отдельного прогона совместимости. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://docs.gradle.org/current/release-notes.html) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://blog.rust-lang.org/releases/) · [Go](https://go.dev/dl/)

### Проверка перед 0.8.6 · 8 декабря 2026

Стабильные версии подтверждены по источникам поставщиков. Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1 и Go 1.27.4. Граф Gradle, Go и third_party совпадает со сверкой 0.8.5 от той же даты. Доступные обновления, включая Smack 4.5.0, остаются в таблице аудита для отдельной проверки совместимости. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://blog.rust-lang.org/releases/) · [Go](https://go.dev/dl/)

### Проверка перед 0.8.7 · 8 декабря 2026

Стабильный набор инструментов выпуска — Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1 и Go 1.27.4. Граф Gradle, Go и third_party не менялся по сравнению со сверкой 0.8.6 от той же даты. Доступные обновления из таблицы аудита сохранены для отдельной проверки. Переход на Smack 4.5.0 требует отдельной приёмки XMPP после изменения восстановления комнат. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://blog.rust-lang.org/releases/) · [Go](https://go.dev/dl/)

### Проверка перед 0.8.8 · 8 декабря 2026

Стабильный набор инструментов выпуска — Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1 и Go 1.27.4. Координаты Gradle и закреплённые версии Go и third_party сохранены. Доступные обновления из таблицы предыдущей сверки оставлены для отдельной проверки. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Rust](https://blog.rust-lang.org/releases/) · [Go](https://go.dev/dl/)

### Проверка перед 0.8.8.1 · 8 декабря 2026

Используется стабильный набор 0.8.8: Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1, Go 1.27.4. Граф Gradle и Go и ревизии third_party сохранены. Список доступных обновлений и причины сохранения версий указаны в проверке 0.8.8 от того же дня.

0.8.9 использует тот же проверенный граф зависимостей и стабильный инструментарий, что и 0.8.8.1. Трёхчастный номер нужен для встроенного обновления с 0.8.8.

0.8.10 · 8 декабря 2026. Стабильный набор инструментов и зависимости соответствуют сверке от 8 декабря. Изменений графа Gradle, Go и ревизий third_party относительно 0.8.9 нет.

0.8.11 · 12 декабря 2026. Сохранены Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1, Go 1.27.4 и граф зависимостей 0.8.10.

0.8.12 · 12 декабря 2026. Сохранены Temurin 27.0.1.1+4, Gradle 9.9.3, AGP 9.5.3, Rust 1.100.1, Go 1.27.4 и граф зависимостей 0.8.11.

### Проверка перед 0.8.13 · 12 декабря 2026

Для кандидата закреплены Temurin 27.0.1.1+4, Gradle 9.9.4, AGP 9.5.3, Rust 1.100.1 (Windows MSVC), Go 1.27.5 и Android NDK 30.0.16248370. Gradle и Go обновлены на стабильные патчи. [Temurin](https://github.com/adoptium/temurin27-binaries/releases/latest) · [Gradle](https://services.gradle.org/versions/current) · [AGP](https://developer.android.com/reference/tools/gradle-api) · [Rust](https://doc.rust-lang.org/releases.html) · [Go](https://go.dev/dl/)

Проверка репозитория pq-omemo-2 показала HEAD a06359b299fa9b94281fa1beebd3465664cc93d1. Проверка Go выявила omemo-go 0.1.3 → 0.3.0, xochimilco → 0.1.0 и новые ревизии x/mobile, x/tools и их транзитивных зависимостей. Граф сохранён до отдельной приёмки устройств и сохранённых сеансов. Тесты существующего адаптера прошли на Go 1.27.5.

Maven подтвердил обновления Smack 4.4.8 → 4.5.0, OkHttp 4.12.0 → 5.5.1, WebRTC 150.7871.09 → 150.7871.10, UnifiedPush 3.0.10 → 3.3.6, Glide 4.16.0 → 5.0.10, Material 1.13.0 → 1.14.0, Robolectric 4.16.1 → 4.18.1, Commons IO 2.21.0 → 2.22.0 и AndroidX Activity, AppCompat, Browser и Core. Закреплённые версии сохранены для исправления авторизации и совместимости хранилища. [Google Maven](https://maven.google.com/) · [Maven Central](https://repo.maven.apache.org/maven2/)
