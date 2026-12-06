# Xabber NG 0.7.4

## Русский

- В списке чатов вложения подписаны по типу. Карточки файлов и голосовых компактнее, а при записи через панель вложений видны таймер и мигающая красная точка.
- Статусы отправки показываются в меню исходящих сообщений. Значки панели выделения используют цвет текущей темы. Для открытых сообщений минипанель реакций доступна и до загрузки сведений о клиенте собеседника.
- Повторная серверная копия исходящего вложения с тем же идентификатором скрывается. Отдельная повторная отправка файла остаётся отдельным сообщением.
- В карточке аккаунта появилось «Шифрование сообщений» с переходом к своим устройствам OMEMO и отдельному режиму OTR для аккаунта. При обновлении используется прежнее значение, пока его не изменят для аккаунта. Чтение списков OMEMO 2 проверено на Prosody. Совместимость с movim.eu пока не подтверждена.
- На фото без подписи можно ответить свайпом. Панель ответа и пересылки сохраняется при пересоздании экрана и закрывается без сбоя.
- Автозапуск включён при чистой установке. При обновлении сохраняется выбранное значение.

[Домашняя страница](https://nr084.github.io/xabber-ng/#ru) · [Результаты проверок](https://github.com/nr084/xabber-ng/blob/main/docs/QA_REPORT.md)

## English

- Chat previews label attachments by type. File and voice cards are more compact. Voice recording from the attachment panel shows a timer and a blinking red dot.
- Send status appears in outgoing message menus. Selection icons follow the current theme. Reactions are available for eligible plaintext messages before peer capability discovery completes.
- A repeated server copy of an outgoing attachment with the same message ID is skipped. Sending the file again keeps a separate message.
- The account card now opens Message encryption, with access to your OMEMO devices and a separate OTR mode for each account. Upgrades keep the old setting until you change it for an account. OMEMO 2 device retrieval was checked on Prosody. Compatibility with movim.eu is pending.
- Swipe to reply to a photo without a caption. The reply and forwarding panel survives screen recreation and can be closed safely.
- Start at boot defaults to on for new installs. Upgrades keep your choice.

[Home page](https://nr084.github.io/xabber-ng/#en) · [Test results](https://github.com/nr084/xabber-ng/blob/main/docs/QA_REPORT.md)
