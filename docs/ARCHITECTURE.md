# Архитектура и техническое проектирование **RootEase**

> **RootEase** — бесплатное open-source Android-приложение («всё в одном окне») для диагностики Root-среды, скрытия Root от банковских приложений, безопасной установки модулей с защитой от бутлупа и проверки Play Integrity API.

---

## 1. Технологический стек

| Слой | Технология | Обоснование |
|---|---|---|
| **Платформа** | Android 10+ (`minSdk 29`, `targetSdk 35`, `compileSdk 35`) | Актуальные смартфоны, банковские приложения и современные API Play Integrity |
| **Язык и асинхронность** | Kotlin 2.1 + Coroutines + `StateFlow` | Безопасность типов, структурированная конкурентность |
| **UI** | Jetpack Compose + Material Design 3 (Dynamic Color) | Декларативный UI, плавные переходы, нативная поддержка RU/EN |
| **Root-ядро** | `com.github.topjohnwu.libsu` (`core` + `io`, `6.0.0`) | Индустриальный стандарт для Magisk, KernelSU, KernelSU-Next и APatch |
| **Сеть и сериализация** | OkHttp 4.12 + `kotlinx.serialization` | Минимальный размер APK, строгая валидация JSON |
| **Play Integrity** | `com.google.android.play:integrity` + Cloudflare Worker | Секреты Google Cloud вынесены на бесплатный воркер, не попадают в APK |
| **Облачные базы и OTA** | GitHub Raw / GitHub Pages + GitHub Releases API | Прозрачность для open-source, бесплатный хостинг, проверяемость через CI |
| **CI/CD** | GitHub Actions | Публичная воспроизводимая сборка APK для доверия сообщества |

---

## 2. Архитектура приложения (Clean Architecture + MVVM / UDF)

Приложение разделено на чёткие слои без жёсткой привязки UI к shell-командам:

```text
io.rootease/
├── RootEaseApp.kt                 # Инициализация AppContainer и libsu
├── MainActivity.kt                # Edge-to-edge Compose хост + переключение локали RU/EN
├── di/
│   └── AppContainer.kt            # Лёгкий DI-контейнер (удобно тестировать без магии)
├── core/
│   ├── root/
│   │   ├── RootModels.kt          # Типы менеджеров, статус Zygisk, следы Root, отчёт
│   │   ├── RootShellExecutor.kt   # Обёртка над libsu + безопасный Preview/Mock режим
│   │   ├── RootDetector.kt        # Автоопределение Root-менеджера, Zygisk, ADB, следов
│   │   └── RootStrategy.kt        # Strategy Pattern: Magisk / KernelSU / APatch / Unknown
│   ├── model/
│   │   ├── BankModels.kt          # Модели banks.json
│   │   ├── PluginModels.kt        # Модели plugins.json и правила конфликтов
│   │   └── ReadinessModels.kt     # Чек-лист готовности и карточка отчёта
│   ├── data/
│   │   └── CloudRepository.kt     # Загрузка banks.json / plugins.json / OTA + кэш + fallback
│   └── integrity/
│       └── PlayIntegrityClient.kt # Запрос токена GMS + обращение к Cloudflare Worker
└── ui/
    ├── theme/                     # Material 3 (Dark/Light + Semantic Status Colors)
    ├── components/                # RebootMenuSheet, StatusBadge и общие компоненты
    ├── navigation/                # Scaffold с TopBar, BottomBar и 4 вкладками
    ├── diagnostics/               # Модуль 1: Главный экран и Мастер готовности
    ├── banks/                     # Модуль 2: Мастер банков и приложений
    ├── plugins/                   # Модуль 3: Каталог плагинов и защита от бутлупа
    └── tools/                     # Модуль 4: Play Integrity Checker, отчёт, обновления
```

---

## 3. Матрица Root-команд для 4 менеджеров

Ключевая сложность Root-экосистемы — различия между **Magisk**, **KernelSU**, **KernelSU-Next** и **APatch**. В `RootEase` они изолированы за паттерном **Strategy** (`RootStrategy`) и единым детектором (`RootDetector`).

### 3.1 Определение Root-менеджера

| Менеджер | Сигнатуры в shell | Определение версии |
|---|---|---|
| **Magisk** | `command -v magisk` или `/data/adb/magisk` | `magisk -v` (версия), `magisk -V` (versionCode) |
| **KernelSU** | `command -v ksud` или `/data/adb/ksu` | `ksud -V` / `ksud -v` + проверка менеджера `me.weishu.kernelsu` |
| **KernelSU-Next** | `ksud -v` содержит `Next` / `KSU-Next` или пакет `com.rifsxd.ksunext` | `ksud -V` + приоритетная проверка `com.rifsxd.ksunext` |
| **APatch** | `command -v apd` или `/data/adb/ap` | `apd -V` (versionCode), `apd -v` (версия), пакет `me.bmax.apatch` |

> **Важно:** на некоторых прошивках установлены одновременно ядро KernelSU и остатки Magisk (или пользователь тестирует переход). `RootDetector` собирает кандидатов в порядке приоритета и помечает активный Root-менеджер + возможные конфликтующие следы.

### 3.2 Определение статуса Zygisk

| Реализация | Как определяем |
|---|---|
| **Magisk Built-in Zygisk** | Только при активном Magisk: проверка `magisk -c` / `magisk --sqlite "SELECT * FROM settings WHERE key='zygisk'"` |
| **Zygisk Next** | Активный модуль `/data/adb/modules/zygisksu` (отсутствует файл `disable` / `remove`) и/или процесс `zygiskd` / `zn-daemon` |
| **ReZygisk** | Активный модуль `/data/adb/modules/rezygisk` (отсутствует файл `disable` / `remove`) и/или процесс `rezygiskd` |
| **Отключён / Отсутствует** | Ни один из вариантов выше не активен — показываем предупреждение, что Shamiko/модули скрытия не будут работать |

### 3.3 Адаптивное скрытие Root от банков

1. **Magisk:**
   - Проверяем статус `magisk --denylist status`.
   - Включаем при необходимости: `magisk --denylist enable`.
   - Добавляем пакет банка: `magisk --denylist add <pkg>` (и смежные пакеты, например `com.google.android.gms` для Google Wallet).
   - **Критическая проверка конфликта с Shamiko:** если установлен и активен `Shamiko` (`/data/adb/modules/zygisk_shamiko` или `shamiko`), то `Enforce DenyList` в Magisk **должен быть ВЫКЛЮЧЕН** (иначе Shamiko не работает, а Magisk сам раскрывает список!). `RootEase` проверяет это автоматически и предупреждает пользователя.
2. **KernelSU / KernelSU-Next:**
   - В KernelSU/Next root выдаётся только приложениям с включённым SuperUser-профилем, а для остальных приложений модули размонтируются (`umount modules`).
   - Проверяем через `ksud` / конфигурацию профилей (`App Profile`), что для выбранного банка:
     - Root-доступ **выключен** (`allow = 0`);
     - Включено **размонтирование модулей** (`umount = 1`, «Unmount Modules» / «Default umount»).
   - Если в системе используется `Zygisk Next` + `Shamiko` / `NoHello` / `Zygisk Assistant` — дополнительно проверяем их статус, так как банки на РФ всё чаще детектят следы Zygisk в памяти процесса.
3. **APatch:**
   - Проверяем через `apd` / профиль приложения, что для банка **не выдан root** и включена опция **Exclude Modifications** (`umount` / исключение модификаций).
   - Проверяем статус установленного Zygisk-провайдера (`Zygisk Next` / `ReZygisk`).

### 3.4 Проверка «следов» Root и блокировок банков

- **Нескрытые пакеты Root-менеджеров и инструментов:**
  - Magisk: `com.topjohnwu.magisk`, `io.github.huskydg.magisk`, `io.github.vvb2060.magisk`, `com.topjohnwu.magisk.alpha`, `com.topjohnwu.magisk.delta`
  - KernelSU / Next: `me.weishu.kernelsu`, `com.rifsxd.ksunext`
  - APatch: `me.bmax.apatch`
  - Xposed / LSPosed: `org.lsposed.manager`, `org.lsposed.lspd`, `io.github.lsposed.manager`
  - Сам **RootEase** (`io.rootease` — предупреждаем пользователя скрыть сам RootEase через HMA-OSS или сменить имя пакета при сборке!)
- **Отладка по USB:** `settings get global adb_enabled` (многие банки РФ — Сбер, Т-Банк, Альфа, ВТБ, Озон — блокируют вход при `adb_enabled=1`).
- **Опции разработчика:** `settings get global development_settings_enabled` (предупреждение среднего уровня).
- **Статус загрузчика (prop):** `ro.boot.verifiedbootstate`, `ro.boot.flash.locked`, `ro.boot.veritymode`.

> **Замечание по Android 11+ (Package Visibility):** для надёжного обнаружения установленных банков и нескрытых Root-пакетов на Android 11+ используем комбинацию `<uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />` (оправдано функционалом сканера банков) и root-fallback `pm list packages` (чтобы видеть приложения даже в рабочих профилях / Shelter / Island).

---

## 4. Конвейер защиты от бутлупа (Bootloop Protection)

Перед установкой любого `.zip` модуля `RootEase` проводит **6-ступенчатый pre-flight пайплайн**:

1. **Проверка SHA-256:** вычисление хеша скачанного архива и сверка с `sha256` из `plugins.json` (или показ хеша при ручной установке локального `.zip`).
2. **Валидация структуры ZIP и `module.prop`:** проверка наличия `module.prop` в корне архива, парсинг обязательных полей (`id`, `name`, `version`, `versionCode`, `author`) и защита от Zip Slip (проверка путей внутри архива на `../`).
3. **Проверка архитектуры и Android SDK:** сверка `Build.SUPPORTED_ABIS` (обычно `arm64-v8a`) и `Build.VERSION.SDK_INT` с ограничениями модуля.
4. **Проверка Root-менеджера:** сверка `supportedRoots` (`MAGISK`, `KERNELSU`, `KERNELSU_NEXT`, `APATCH`). Например, блокировка попытки поставить модуль, требующий Magisk internal Zygisk, поверх KernelSU.
5. **Матрица конфликтов:** чтение всех установленных модулей из `/data/adb/modules/*/module.prop` и сверка с полем `incompatibleWith` (например, одновременная установка **Zygisk Next** + **ReZygisk**, или **Shamiko** без активного Zygisk).
6. **Безопасная установка и аварийное восстановление:**
   - Установка через нативный CLI менеджера (`magisk --install-module`, `ksud module install`, `apd module install`) с выводом лога в реальном времени.
   - **Аварийная кнопка «Отключить все модули»** (доступна в модуле плагинов): создаёт флаг `disable` во всех модулях (`/data/adb/modules/*/disable`) или помечает на удаление при следующей загрузке.
   - **Перезагрузка в Safe Mode** (через меню перезагрузки в шапке) + краткая инструкция по аппаратному входу в Safe Mode (удержание `Vol Down` при появлении логотипа — работает в Magisk, KernelSU и APatch).

---

## 5. Облачная инфраструктура (GitHub + Cloudflare Worker)

```text
[Android App: RootEase]
   ├──► GitHub Raw / Pages ──► banks.json & plugins.json (кэш + SHA-256 + fallback из assets/)
   ├──► GitHub Releases API ──► Проверка обновлений APK (versionCode, changelog, downloadUrl)
   └──► Cloudflare Worker (/v1/play-integrity/decode)
           └──► Google Play Integrity API (decodeIntegrityToken с Service Account)
                   └──► Возвращает JSON: BASIC / DEVICE / STRONG + App Recognition + Licensing
```

### Безопасность Play Integrity
- В APK хранится только публичный URL воркера (и при желании — публичный Cloud Project Number).
- Ключ Service Account (`CLIENT_EMAIL` + `PRIVATE_KEY`) хранится исключительно в зашифрованных секретах Cloudflare Worker (`wrangler secret put`).
- Воркер валидирует формат запроса, применяет rate limiting (защита квоты Google Cloud) и никогда не логирует сырые токены пользователей.

---

## 6. Пошаговый план реализации

| Шаг | Содержание | Статус |
|---|---|---|
| **Шаг 1** | Архитектура (`ARCHITECTURE.md`), JSON-схемы и стартовые базы (`banks.json`, `plugins.json`), Cloudflare Worker, CI/CD workflows и полный скелет Android-проекта (Gradle KTS, Compose M3, RU/EN, Root-ядро, навигация, меню перезагрузки) | ✅ Выполняем сейчас |
| **Шаг 2** | Полная реализация **Модуля 1 (Умная диагностика и Мастер готовности)** + генератор карточки «Поделиться отчётом» (рендеринг в PNG через Compose Graphics / Canvas) | ⏳ Далее |
| **Шаг 3** | Полная реализация **Модуля 2 (Мастер банков и приложений)**: сканер установленных банков, адаптивное скрытие Magisk/KSU/APatch, ручной выбор любого приложения, `pm clear`, шпаргалка «Почему банк всё ещё видит Root?» | ⏳ Далее |
| **Шаг 4** | Полная реализация **Модуля 3 (Безопасный каталог плагинов и защита от бутлупа)**: парсер `module.prop`, SHA-256 верификатор, матрица конфликтов, экран прошивки с живым логом, аварийное отключение модулей | ⏳ Далее |
| **Шаг 5** | Полная реализация **Модуля 4 (Play Integrity API Checker + Системные утилиты)**: интеграция GMS Standard/Express Integrity с Cloudflare Worker, OTA-обновлятор APK и баз, полировка UI/анимаций | ⏳ Далее |
| **Шаг 6** | Юнит-тесты (парсер `module.prop`, детектор конфликтов, стратегии Root), проверка ProGuard/R8, релизная подпись и публикация в GitHub | ⏳ Далее |
