# Xabber NG 0.7.5

## Русский

- Фото распознаются по типу изображения, включая ранее полученные защищённые вложения. В списке чатов они помечаются как «Фото». Защищённое фото открывается после загрузки и проверки целостности.
- У карточек вложений меньше пустого места. Аватары выровнены по нижней границе сообщения и включены при чистой установке. При обновлении сохраняется выбранное значение.
- Экран устройств разделён на вкладки «OMEMO 2» и «OMEMO». Выбранная вкладка сохраняется при пересоздании экрана.
- Пункт «Группа» в меню контакта открывает назначение, создание или удаление группы. При удалении группы контакты сохраняются. Удаление самого контакта находится в конце меню.

- В панели шифрования чата отдельно видно, включено ли требование OMEMO. Чтобы начать OTR, отключите требование OMEMO. Чтобы включить требование OMEMO, завершите активный сеанс OTR. Если OTR обязателен для учётной записи, сначала измените её политику шифрования.

Сквозную загрузку защищённого фото через movim.eu ещё предстоит проверить. В тесте на Prosody клиенты обменялись сообщениями согласования OTR, но защищённый сеанс не установился. Завершение активного сеанса в этой сборке не подтверждено.

[Домашняя страница](https://nr084.github.io/xabber-ng/#ru) · [Результаты проверок](https://github.com/nr084/xabber-ng/blob/main/docs/QA_REPORT.md)

## English

- Photos are recognized by image type, including previously received protected attachments. The chat list labels them as photos. Protected photos open after download and integrity verification.
- Attachment cards use less space. Avatars align with the message’s bottom edge and are enabled for new installs. Upgrades keep your choice.
- OMEMO 2 and OMEMO devices have separate tabs. The selected tab is kept when the screen is recreated.
- Use Group in a contact’s menu to assign, create or delete a group. Deleting a group keeps its contacts. Contact deletion is the last action.

- The chat encryption panel shows whether OMEMO is required. Turn off the OMEMO requirement to start OTR. End an active OTR session before requiring OMEMO. If the account requires OTR, change its encryption policy first.

End-to-end download of protected photos through movim.eu is pending verification. The test clients exchanged OTR handshake messages on Prosody but did not establish an encrypted session. Ending an active session remains unverified in this build.

[Home page](https://nr084.github.io/xabber-ng/#en) · [Test results](https://github.com/nr084/xabber-ng/blob/main/docs/QA_REPORT.md)
