## Русский

- Журнал диагностики OMEMO различает ошибку публикации, списка устройств и пакета ключей. В эти записи не попадают адреса, ключи или сообщения.
- В настройках своей учётной записи откройте «Устройства OMEMO» и нажмите «Обновить список устройств» на вкладке OMEMO или OMEMO 2. Приложение повторно опубликует открытые ключи этой редакции с прежним ID устройства.
- Проверка ключей собеседника в раннем OMEMO отделена от публикации собственных. OMEMO 2 может повторить публикацию при конфликте лимита пакетов на сервере.

## English

- The OMEMO diagnostic log distinguishes publication, device list, and key bundle failures. These entries exclude addresses, keys, and messages.
- Open OMEMO devices in your account settings and use Refresh device list on the OMEMO or OMEMO 2 tab to republish that version’s public keys with the existing device ID.
- Legacy OMEMO checks peer keys separately from publishing local keys. OMEMO 2 can retry publication after a server bundle capacity conflict.
