# xabber-ng interface changes

## Identity

The visible app name is `Xabber-NG`. The hand-drawn vector follows the proportions
of the original Xabber lightbulb. It has shaded white glass, red coastlines
centred on Africa and Europe, and a wide silver screw base with four bands.
The Android launcher uses the mark over a dark navy tile with adaptive and
round variants. Android 13+ themed icons use the same silhouette with open
continents and separated screw threads. The 24 dp notification icon keeps the
largest cutouts for readability in the status bar.
The app and website share the transparent mark. The SVG sources are in
`artwork/` and the variant sheet is in `docs/assets/icon-preview.svg`.

Visual reference: [the original Xabber Android project](https://github.com/redsolution/xabber-android).

The legacy `xabber_logo_80dp` resource name is retained for code compatibility;
an `anydpi` vector supplies the new mark to loading screens, empty states,
toolbars and the account drawer. This does not rename wire namespaces or
original authorship. Other inherited raster resources remain in the source with their
license notices.

## First launch and account entry

- A single scrollable welcome screen replaces the promotional carousel.
- The primary action opens the existing generic XMPP account form directly.
- Onboarding opens generic XMPP sign-in and does not offer Xabber Account
  login. The Learn XMPP action opens the XMPP Standards
  Foundation introduction; it handles a missing browser without crashing.
- Settings remain accessible before adding an account.
- The development-preview label sets the correct expectation.
- English and Russian are provided for all new interface strings. Existing
  translations are retained with their original attribution.
- The account form has larger inputs, explicit accessible labels, autofill
  hints, a clear server-account explanation, and mandatory TLS copy. The
  connection layer must independently enforce TLS; a disabled checkbox is not
  a security boundary.

## Surfaces and readability

The existing light and dark modes keep their per-account color identities.
Common chat, drawer, settings and contact-list surfaces use a coherent neutral
palette, softer dividers and stronger text contrast. Contact rows are 64 dp
with additional vertical padding. New screens use scalable text, scrolling
containers and at least 48 dp action targets.

The drawer uses original new vector background artwork. Legacy vendor-account
and Patreon panels are hidden. The `XabberAccountActivity` and
`PatreonAppealActivity` classes have been removed; some underlying models and
support classes remain. The fork does not claim to operate the original vendor
services.

## Attribution and scope

The redesigned About screen identifies this as an independent continuation,
shows the actual build version, links to the original Xabber source, and
preserves Redsolution and contributor attribution. The original LICENSE is
mixed: source is GPLv3; portions of artwork and translations are CC BY-NC-SA;
other assets have their individual licenses. New xabber-ng vector artwork is
GPL-3.0-only. This is not a license change for inherited files.

## Visible sending policy

Personal chats now show a persistent, clickable security row above the composer.
It says **OMEMO required** or **No end-to-end encryption**, with separate wording
for an active or required legacy OTR session. The required label describes the
policy for the next send; it does not claim that every device is already verified
or that an unsent message has been delivered. Encryption errors leave that label
in the required state. Device verification is one tap away, and the send button
has a matching lock and screen-reader description. File selection in a required
OMEMO chat explains that encrypted attachments are unavailable.

The row updates when protection changes, including protection enabled by a
trusted live incoming OMEMO message. English and Russian wording, light/dark
icon colors, wrapping labels, a 56 dp minimum touch target, and polite accessibility
announcements are provided. The protocol implementation and its remaining limits
are documented separately in the main README.

These UI changes do not constitute a full Compose rewrite, automatic system-theme
switching, complete XEP coverage, or proof of end-to-end interoperability. Device
validation must cover font scaling, TalkBack, landscape, navigation insets, keyboard
insets, and the real account/login/chat flow.
На домашнем экране Android значок подписан **Xabber NG** во всех языках интерфейса. Название продукта в приложении — **Xabber-NG**.

В разделе «О приложении» доступны страница проекта и ручная проверка GitHub Releases. Клиент сравнивает версии, включая альфы, беты и релиз-кандидаты, и предлагает APK автономного канала. Клиент скачивает APK в закрытый кеш, сверяет пакет, версию и сертификат с установленным приложением, при необходимости запрашивает разрешение на установку из этого источника и открывает системное подтверждение установки. Для перехода с публичной альфы со старым сертификатом потребуется чистая установка с потерей локальных данных.
В настройках чата доступен выбор отправки файлов через XMPP-провайдера, подтверждения перед каждой загрузкой или запрета загрузки. По умолчанию используется обнаруженный сервис провайдера. Прямая передача Jingle запланирована на 0.6.
В личном чате режим следующей отправки показан одной строкой с замком. Зелёный обозначает OMEMO 2, жёлтый — ранний OMEMO, бордовый — активный или обязательный OTR, серый — отсутствие сквозной защиты или ожидание определения режима. Название и состояние читаются без различения цветов. Подробность доступна по удержанию и в описании для экранного диктора. Минимальная область касания — 48 dp.

В личном чате короткое нажатие на кнопку звонка открывает аудиовызов. Долгое нажатие открывает меню «Звонок» и «Видеозвонок». В английской версии пункты называются Call и Video call.
