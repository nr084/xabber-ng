# Происхождение и права

Основной upstream: https://github.com/redsolution/xabber-android
Базовый commit: `e6a435084f1afa7eb2080f8bc0ce378bbf5e5660` (2019-11-01).
Upstream release naming: 2.6.6; исходный compile/target SDK29.

`LICENSE` сохранён в исходном виде. Его пути `app/…` исторические; в этом дереве соответствующий модуль называется `xabber/`. GPLv3 относится к коду проекта. Перечисленные в LICENSE старые графические ресурсы и переводы имеют CC BY-NC-SA; отдельные Google/XMPP/Jabber изображения и оригинальные товарные знаки имеют собственные условия. Это не репозиторий с единой лицензией на каждый файл.

Новая иконка/векторные элементы xabber-ng созданы заново и маркированы GPL-3.0-only. Проект не заявляет принадлежность Redsolution или право публиковать приложение под старым signing key.

Старый submodule MemorizingTrustManager и его экран ручного доверия сертификатам удалены. XMPP и HTTPS используют обязательную системную проверку TLS. Сертификат с ошибкой цепочки/имени не принимается через пользовательское исключение.

Для `third_party/textdrawable`, `third_party/maskededittext`, `third_party/otr4j` сохранены отдельные `LICENSE` и `UPSTREAM.md` с точным commit. Они включены исходниками, чтобы сборка не зависела от исчезнувшего JCenter или изменяемого snapshot JitPack.

## Основные первичные источники для миграции

- https://developer.android.com/about/versions/17/qpr2/get
- https://developer.android.com/build/releases/agp-9-4-0-release-notes
- https://developer.android.com/build/releases/agp-9-0-0-release-notes
- https://developer.android.com/guide/practices/page-sizes
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://igniterealtime.org/projects/smack/
- https://xmpp.org/extensions/

Проверка источников: 2026-12-03. Фактические версии и поведение подтверждаются сборкой и отчётом QA; веб-страница библиотеки сама по себе не доказывает interoperable реализацию расширения.
