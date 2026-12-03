# Сборка, тесты и релизы

| Параметр | Значение для 0.1.0-alpha01 |
| --- | --- |
| Минимальная версия | Android 8.0, `minSdk 26` |
| Целевая версия | Android 17, `targetSdk 37` |
| SDK компиляции | Android 17 QPR2, `compileSdk 37.2` |
| JDK и уровень исходников | Temurin 27.0.1.1+4, Java 17 |
| Gradle и AGP | 9.9.3 и 9.5.3 |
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

Gradle собирает неподписанный release APK. Подпишите его локальным `apksigner`, после чего выполните `apksigner verify` и `zipalign -c -P 16 4`. Сохраните проверенный APK и SHA-256, затем удалите промежуточные файлы и заменённые сборки того же канала.

## Файлы подписи и Git

Материалы подписи и инструменты хранятся рядом с каталогом исходников. Git отслеживает исходники и открытую документацию. Keystore, параметры подписи, пароли, токены и агентские инструкции остаются локальными. Пароли передаются процессу `apksigner` через временные переменные окружения.

Команда `git config core.hooksPath scripts` включает локальную проверку индекса. Хук отклоняет игнорируемые файлы, добавленные в индекс, и ищет распространённые форматы ключей и токенов. Перед публикацией повторите проверку индекса. В GitHub Releases загрузите подписанный APK и укажите контрольную сумму.

Для текущей ветки 0.5 Gradle собирает встроенную AAR из third_party/omemo2/ задачей bindOmemo2. Требуются Go 1.27.4, Android NDK r30 30.0.16248370, gomobile и gobind из golang.org/x/mobile версии, закреплённой в third_party/omemo2/go.mod. Добавьте go, gomobile, gobind и javac в PATH, укажите ANDROID_HOME и ANDROID_NDK_HOME. Локальный build-local.ps1 задаёт эти пути из .tools. Gradle помещает сгенерированный архив в каталог сборки.
Перед каждым выпуском сравните закреплённые версии зависимостей Gradle и Go и ревизии компонентов third_party с опубликованными upstream-релизами. Для компонентов без версионных релизов проверьте изменения после закреплённой ревизии. Запишите дату проверки, доступное обновление, решение об обновлении или причину отсрочки и результаты затронутых тестов.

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

Переработать структуру и оформление GitHub Pages на русском и английском языках. С первого экрана доступны скачивание актуального APK, переход в репозиторий и смена языка. Проверенные возможности 0.6 показать на реальных скриншотах этого выпуска. Запланированные возможности 0.7 разместить отдельно. Перед публикацией проверить навигацию, читаемость скриншотов и ссылки в обеих языковых версиях на узком и широком экране.
