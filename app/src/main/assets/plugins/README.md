# Встроенные модули RootEase (`app/src/main/assets/plugins/`)

В этой папке уже созданы **безопасные заглушки** для 6 основных модулей — они сразу отображаются во вкладке «Плагины» с корректными правилами совместимости из `cloud-data/plugins.json`, а при случайной попытке установки прерывают прошивку через `abort`, не повреждая систему.

Замените файлы заглушек реальными релизными `.zip` архивами с **теми же точными именами** (или добавьте любые свои `.zip` — они тоже подхватятся автоматически по `module.prop`):

| Имя файла в `assets/plugins/` | `id` в `module.prop` | Назначение |
|---|---|---|
| `ReZygisk.zip` | `rezygisk` | ReZygisk (PerformanC) |
| `PlayIntegrityFix.zip` | `playintegrityfix` | Play Integrity Fix / Fork |
| `Zygisk-Assistant.zip` | `zygisk-assistant` | Zygisk Assistant (snake-4) |

Zygisk Next, TrickyStore и Shamiko сюда не добавлять: в приложении только ссылки на них (см. docs/THIRD_PARTY.md).
