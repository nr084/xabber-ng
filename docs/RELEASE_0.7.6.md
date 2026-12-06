# Xabber NG 0.7.6

## Русский

- Исправлен запуск OTR в подписанной сборке. Завершившийся сеанс больше не блокирует прямую передачу файлов в чатах, допускающих отправку без сквозного шифрования.
- В настройках чата появился режим «Всегда напрямую через XMPP». При выборе способа через диалог провайдер идёт первым, прямая передача — второй. Ошибки чтения, размера и ответа собеседника показываются отдельно.
- Фото и файлы занимают меньше места. Переведены уведомления о вложениях и ошибки загрузки и скачивания.
- Цитата показывает имя автора на отдельном фоне. Если исходный адрес автора отсутствует, приложение использует доступное имя из чата или подпись «Неизвестный автор».
- Аватар аккаунта фильтрует контакты и чаты. В главном меню и постоянном уведомлении Android есть действие «Отключить все».
- Нажатие на строку профиля открывает редактор, на аватар — действия с фото. Системные панели кадрирования и диалоги входящей передачи учитывают тему приложения.

[Домашняя страница](https://nr084.github.io/xabber-ng/#ru) · [Результаты проверок](https://github.com/nr084/xabber-ng/blob/main/docs/QA_REPORT.md)

## English

- Fixed OTR session setup in the signed build. An ended OTR session no longer blocks direct file transfers in chats that allow unencrypted delivery.
- Chat settings include “Always send directly via XMPP”. When choosing a route, the provider is listed first and direct transfer second. File access, file size and recipient response errors are reported separately.
- Photos and files take up less space. Attachment notifications and upload and download errors are localized.
- Replies show the quoted author against a separate background. Missing sender addresses fall back to the chat identity or an unknown-sender label.
- Tap an account avatar to filter contacts and chats. Disconnect all is available in the main menu and the persistent Android notification.
- Tap the profile row to edit it or the avatar to change the photo. The crop editor system bars and incoming transfer dialogs follow the app theme.

[Home page](https://nr084.github.io/xabber-ng/#en) · [Test results](https://github.com/nr084/xabber-ng/blob/main/docs/QA_REPORT.md)
