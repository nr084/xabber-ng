# Xabber NG 0.8.0

## Русский

### 🔐 OMEMO2-PQ · Постквантовое шифрование

PQ расшифровывается как Post-Quantum. Это сквозное шифрование личных текстовых сообщений между совместимыми устройствами. Оно помогает защитить переписку от сценария, в котором зашифрованные сообщения сохраняют сегодня и пытаются расшифровать на квантовом компьютере в будущем.

Профиль Monocles использует ML-KEM-1024 для согласования ключа. ML-DSA-87 вместе с классической цифровой подписью подтверждает подлинность ключей устройства. [NIST FIPS 203](https://csrc.nist.gov/pubs/fips/203/final) · [NIST FIPS 204](https://csrc.nist.gov/pubs/fips/204/final)

Откройте меню замка в личном чате, выберите OMEMO2-PQ и сверьте отпечатки по доверенному каналу. После подтверждения режим отмечен ярко-зелёным замком. Настройки аккаунта позволяют требовать OMEMO2-PQ во всех личных чатах. Двусторонний обмен текстом с Monocles Chat 2.3.1 проверен на подписанном APK 0.8.0.

### 🎥 HD-видеозвонки

Кнопка качества на экране звонка управляет вашим исходящим видео. **Высокое** задаёт цель HD 720p до 30 кадров/с при подходящей камере и достаточной пропускной способности. **Авто** адаптируется к сети, а **Экономия трафика** снижает разрешение и частоту кадров.

Индикатор справа вверху показывает состояние связи по статистике WebRTC. Зелёный означает хорошую связь, жёлтый — нестабильную, красный — слабую.

### 💬 Чаты, конференции и аккаунты

- Меню замка в личном чате объединяет OMEMO2-PQ, OMEMO 2, OMEMO и OTR. В настройках шифрования аккаунта можно выбрать обязательный режим для всех его личных чатов.
- В общем списке контакты слегка подкрашены цветом своего аккаунта. Долгое нажатие на аватар в нижней панели открывает переключатель аккаунтов.
- Ответить на сообщение можно свайпом влево или через меню. Нажатие на цитату возвращает к исходному сообщению, если оно доступно в истории.
- Уведомления конференции можно выключить и снова включить из её меню. В панели вложений запись голоса находится перед кнопкой сворачивания.

## English

### 🔐 OMEMO2-PQ · Post-quantum encryption

PQ stands for Post-Quantum. This mode provides end-to-end encryption for text messages in direct chats between compatible devices. It helps protect conversations from attacks that record encrypted messages today and try to decrypt them later using a quantum computer.

The Monocles profile uses ML-KEM-1024 to establish a shared key and ML-DSA-87 alongside a classical digital signature to authenticate device keys. [NIST FIPS 203](https://csrc.nist.gov/pubs/fips/203/final) · [NIST FIPS 204](https://csrc.nist.gov/pubs/fips/204/final)

Open the lock menu in a direct chat, choose OMEMO2-PQ, and compare fingerprints over a trusted channel. A bright green lock marks the active mode. Account settings let you require OMEMO2-PQ across direct chats. Two-way text messaging with Monocles Chat 2.3.1 passed on the signed 0.8.0 APK.

### 🎥 HD video calls

Use the quality button on the call screen to change your outgoing video. **High** targets HD 720p at up to 30 fps when the camera and network support it. **Auto** adapts to the connection, and **Data saver** reduces resolution and frame rate.

The top-right indicator uses WebRTC statistics to show connection quality. Green means good, yellow means unstable, and red means weak.

### 💬 Chats, conferences, and accounts

- The lock menu in direct chats brings together OMEMO2-PQ, OMEMO 2, OMEMO, and OTR. In each account's encryption settings, you can choose a required mode for its direct chats.
- In the combined contact list, a subtle tint identifies each contact's account. Press and hold the avatar in the bottom bar to switch accounts.
- Swipe a message left or use its menu to reply. Tap the quote to jump to the original message when it is available in chat history.
- Mute and unmute conference notifications from the conference menu. The voice recording shortcut sits just before the collapse button in the attachment panel.
