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
