# RootEase

**RootEase** — бесплатное open-source Android-приложение («всё в одном окне») для пользователей, получивших Root-права (**Magisk**, **KernelSU**, **KernelSU-Next**, **APatch**).

**RootEase** is a free, open-source all-in-one Android setup, diagnostics, root-hiding, safe module manager, and Play Integrity toolkit.

---

## Ключевые модули / Core Modules

1. **Умная диагностика и «Мастер готовности»** — автоопределение Root-менеджера (Magisk / KernelSU / KernelSU-Next / APatch), проверка Zygisk (встроенный, Zygisk Next, ReZygisk), выявление несскрытых пакетов Root/LSPosed и включённой USB-отладки (`adb_enabled`).
2. **Мастер банков и приложений** — облачная база `banks.json` (Сбер, Т-Банк, Альфа, ВТБ, Газпромбанк, Райффайзен, Озон, Яндекс Пэй, Google Wallet и др.), адаптивное скрытие (Magisk DenyList, KSU/APatch App Profile + umount), `pm clear` в 1 клик и шпаргалка по обходу детекта.
3. **Безопасный каталог плагинов и защита от бутлупа** — проверенный манифест `plugins.json`, проверка `module.prop`, архитектуры, Root-менеджера, конфликтов между модулями, `SHA-256` и аварийная кнопка «Отключить все модули».
4. **Play Integrity API Checker и системные утилиты** — проверка `BASIC` / `DEVICE` / `STRONG` через Google Play Integrity + Cloudflare Worker, меню расширенной перезагрузки (Recovery, Bootloader, Fastbootd, Download Mode, Safe Mode), OTA-обновления и карточка отчёта готовности.

---

## Структура репозитория / Repository Layout

```text
├── app/                     # Android-приложение (Kotlin, Compose M3, minSdk 29)
├── cloud-data/              # Курируемые облачные базы (banks.json, plugins.json) + JSON Schema
├── worker/                  # Cloudflare Worker для расшифровки Play Integrity токенов
├── docs/ARCHITECTURE.md     # Подробная архитектура, матрица Root-команд и план по шагам
└── .github/workflows/       # CI-валидация баз и воспроизводимая сборка APK
```

---

## Сборка / Build

APK собирается в GitHub Actions: **Android CI & Public Release Build → Run workflow**.
Без секретов получается debug-сборка. Для подписанного релиза нужны все четыре секрета:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
Тег `v*` создаёт GitHub Release. Список изменений: [`CHANGELOG.md`](CHANGELOG.md).

## Документация

Подробная архитектура, матрица Root-команд и пошаговый план разработки находятся в [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Лицензия

GPL-3.0 (рекомендуется для open-source Android Root-приложений).
