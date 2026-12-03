<p align="center">
  <img src="artwork/xabber-ng-icon.svg" width="128" height="128" alt="Лампочка-глобус Xabber-NG">
</p>

<h1 align="center">Xabber-NG</h1>

<p align="center">Открытый XMPP-клиент для Android. Независимое продолжение Xabber.</p>

<p align="center">
  <strong>Русский</strong> · <a href="README.en.md">English</a><br>
  <a href="https://nr084.github.io/xabber-ng/">Сайт Xabber-NG</a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.1.0-alpha01/xabber-ng-0.1.0-alpha01-apk.apk"><strong>Скачать APK</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases">Релизы</a> ·
  <a href="docs/ROADMAP.md">Дорожная карта</a>
</p>

## Возможности

- Несколько XMPP-аккаунтов, контакты, личные чаты, комнаты MUC, архив сообщений и передача файлов.
- Обязательный STARTTLS с проверкой сертификата и имени сервера.
- Legacy OMEMO в личных текстовых чатах с доверием к отдельным устройствам. Если для чата требуется шифрование, клиент блокирует отправку открытого текста.
- Зашифрованные локальные базы Realm с ключами под защитой Android Keystore.

## Первая альфа

| | |
| --- | --- |
| Версия | `0.1.0-alpha01` |
| Установка | Android 8.0 и выше · `org.xabber.ng` |
| Android SDK | `minSdk 26` · `targetSdk 37` · `compileSdk 37.2` |
| Проверки | 67 unit-тестов · 3 инструментальных теста · запуск подписанного APK на Android 8.0 и 17 |

В этой версии используется legacy OMEMO. OMEMO2 запланирован к `0.5.0-beta`. Клиент поддерживает STARTTLS и держит фоновое соединение через foreground service с уведомлением. [Отчёт о проверках и SHA-256](docs/RELEASE_0.1.0-alpha01.md) · [Протоколы и ограничения](docs/PROTOCOL.md)

## Первый запуск

1. Установите APK и добавьте существующий XMPP-аккаунт. У сервера должен быть действительный сертификат для домена аккаунта. Xabber-NG устанавливается отдельно от оригинального Xabber.
2. Разрешите уведомления для фонового соединения. Android 17 также может запросить доступ к локальной сети при подключении к локальному серверу.
3. Для защищённого чата откройте «Устройства OMEMO», сравните отпечатки по независимому каналу и включите «Требовать OMEMO». При включённом требовании текущая версия блокирует отправку вложений.

## Сборка

Установите JDK 27, Android SDK Platform 37.2 и Build Tools 37.0.0. Задайте `ANDROID_HOME` или укажите `sdk.dir` в локальном `local.properties`.

```sh
./gradlew --no-daemon :xabber:assembleOpenProdDebug
./gradlew --no-daemon :xabber:testOpenProdDebugUnitTest :xabber:lintOpenProdDebug
./gradlew --no-daemon :xabber:connectedOpenProdDebugAndroidTest
```

В Windows используйте `gradlew.bat`. Для инструментальных тестов нужен эмулятор или тестовое устройство с чистой установкой. Wrapper сам задаёт `REALM_DISABLE_ANALYTICS=true`; при запуске Gradle из IDE задайте эту переменную в окружении. [Сборка, подпись и проверка релизов](docs/RELEASING.md)

## Документация

| Тема | Документ |
| --- | --- |
| Модули и миграции | [Архитектура](docs/ARCHITECTURE.md) |
| XMPP и шифрование | [Протоколы](docs/PROTOCOL.md) · [Хранение данных](docs/SECURE_STORAGE.md) |
| Интерфейс и значок | [Изменения интерфейса](docs/UX_CHANGES.md) · [Варианты значка](docs/assets/icon-preview.svg) |
| Выпуски | [Отчёт первой альфы](docs/RELEASE_0.1.0-alpha01.md) · [Дорожная карта](docs/ROADMAP.md) |
| История и авторство | [Исходный Xabber и лицензии](docs/UPSTREAM.md) |

## Участие и лицензия

Баги и предложения можно оставить в [Issues](https://github.com/nr084/xabber-ng/issues). Для ошибки укажите версию APK, Android и шаги воспроизведения. Перед отправкой удалите из логов пароли, токены и личные данные.

Проект основан на [redsolution/xabber-android](https://github.com/redsolution/xabber-android). Код распространяется по GPLv3. У части унаследованной графики, переводов и товарных знаков действуют отдельные условия. [Лицензия](LICENSE) · [Происхождение файлов](docs/UPSTREAM.md)
