# Xabber NG 0.8.8

## Русский

- **Подключение после сна.** Короткий вход больше не сбрасывает паузу между попытками. После ошибки XMPP открывается новый поток. Можно быстро выключить и включить аккаунт в главном меню. Новое подключение дождётся завершения старого, а строка «В сети» отразит авторизованный сеанс.
- **Форматирование в редакторе и списке контактов.** Удерживайте слово, выделите нужный текст и откройте «Форматирование». Меню компактнее, а стиль сразу виден в черновике и в превью последнего сообщения. Повторный выбор того же стиля снимает его.
- **Переключатель форматирования.** Откройте «Настройки → Чат → Форматирование текста». По умолчанию стили включены. После отключения сообщения показываются обычным текстом, а пункт «Форматирование» исчезает из меню выделения.
- **Стикеры при переключении приложений.** Строка стикера сохраняет высоту при повторной загрузке. Подпись больше не появляется на месте картинки.

## English

- **Reconnect after wake.** A brief login no longer resets the retry delay. Stream errors trigger a fresh XMPP stream. When you switch an account off and back on in the main menu, the new connection waits for the previous one to close. Online reflects an authenticated session.
- **Formatting in the composer and contact list.** Hold a word, select the text, and choose Formatting. The compact menu applies styles immediately in the draft. The latest-message preview also shows styles. Select the same style again to remove it.
- **Formatting switch.** Go to Settings → Chat → Text formatting. Styles are enabled by default. Turning them off shows messages as plain text and removes Formatting from the selection menu.
- **Stickers when switching apps.** Sticker rows keep their height while reloading. The caption no longer flashes in place of the image.

[Отчёт о проверках / Test report](https://github.com/nr084/xabber-ng/blob/v0.8.8/docs/QA_REPORT.md)
