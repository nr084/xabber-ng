# Xabber NG 0.8.4

## Что нового

- **Стикеры.** Удерживайте кнопку эмодзи, чтобы открыть шесть наборов: «Настроение», «Космос», «Животные», «Праздники», «Еда» и «Приветствия». Полоса наборов прокручивается по горизонтали. Панель учитывает тему приложения. Одиночные стикеры используют XEP-0449 и HTTP Upload. Двусторонний обмен изображениями с независимым клиентом ещё не подтверждён.
- **Параметры отправки.** Удерживайте «Отправить», чтобы выбрать исчезающее сообщение с таймером от 30 секунд до суток. XEP-0466 экспериментален. Сервер или приложение собеседника могут сохранить копию. Стикеры и исчезающие сообщения отправляются в личных чатах без сквозного шифрования.
- **Голосовые.** Запись запускается удержанием скрепки. Смахивание влево и отпускание раньше трёх секунд отменяют запись.
- **Фото и стикеры в чате.** Фото и заглушки вписываются в границы пузыря с тонкой рамкой. Сетка вложений подстраивается под ширину чата. Загруженный стикер показывается на прозрачном фоне.
- **Звонки.** Обновлены элементы выбора камеры, качества, динамика и аудиоустройств. Добавлено выключение микрофона. Если в чате обязателен OMEMO, приложение объясняет отказ исходящего вызова и отклоняет входящее предложение. На Android 12+ список доступных аудиоустройств обновляется во время звонка.
- **Аккаунты и интерфейс.** Установка онлайн-статуса подключает отключённый аккаунт. Обновлены значок конференции, оформление стандартных диалогов и кнопка возврата к клавиатуре из панели эмодзи. Из истории MAM восстанавливаются сведения о стикерах и исчезающих сообщениях.

Доступны универсальный APK и четыре варианта по архитектурам. Результаты проверок и оставшиеся сценарии описаны в [отчёте](QA_REPORT.md).

## What's new

- **Stickers.** Hold the emoji button to open six packs: Mood, Space, Animals, Celebrations, Food and Greetings. Scroll the pack bar horizontally. The picker follows the app theme. Individual stickers use XEP-0449 and HTTP Upload. Two-way image exchange with an independent client is pending.
- **Send options.** Hold Send to choose a disappearing message with a timer from 30 seconds to one day. XEP-0466 is experimental. The server or the recipient’s client may retain a copy. Stickers and disappearing messages can be sent in direct chats without end-to-end encryption.
- **Voice messages.** Hold the attachment button to record. Swipe left or release before three seconds to cancel.
- **Photos and stickers in chat.** Photos and placeholders fit inside the message bubble with a thin border. Image grids adapt to chat width. Loaded stickers appear on a transparent background.
- **Calls.** Refined camera, quality, speaker and audio device controls and added microphone mute. When a chat requires OMEMO, the app explains why an outgoing call is blocked and rejects incoming proposals. On Android 12 and later, available audio devices refresh during a call.
- **Accounts and interface.** Setting an online status reconnects a disabled account. Updated the conference icon, standard dialogs and keyboard shortcut in the emoji panel. MAM history preserves sticker and disappearing-message metadata.

The universal APK and four architecture-specific APKs are available. See the [test report](QA_REPORT.md) for verified and pending scenarios.
