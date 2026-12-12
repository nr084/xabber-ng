# Xabber NG 0.8.12

## Русский

В 0.8.12 входящий запрос подписки создаёт чат с кнопками «Разрешить» и «Отклонить». Старый OMEMO пропускает устройства с подтверждённо отсутствующими ключами, сохраняя их в списке. Спойлеры учитывают длину текста. Если аккаунт один, в списке контактов видно последнее сообщение.

В меню шифрования «Выкл» стоит после запуска OTR, а устройства доступны в подменю «Настройки OMEMO». При удалении контакта отклоняется ожидающий запрос подписки.

Проверен обмен старым OMEMO с независимым Slixmpp при отсутствии bundle у части устройств. Сквозная доставка между разными режимами OMEMO, внешний Android Share и восстановление после реального сетевого обрыва остаются отдельными проверками.

## English

In 0.8.12, an incoming subscription request creates a chat with Allow and Decline actions. Legacy OMEMO skips devices confirmed to have no keys while keeping them listed. Spoiler masks follow text length. With one account, the contact list shows the latest message.

The Encryption submenu puts Off after the OTR action. Devices are under OMEMO settings. Deleting a contact declines its pending subscription request.

Legacy OMEMO was verified with the independent Slixmpp client while some devices lacked bundles. Mixed OMEMO modes, Android Share from a third-party app and recovery after a real network interruption remain separate checks.
