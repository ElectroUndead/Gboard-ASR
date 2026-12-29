<div align="center">

<img src="patches/src/main/resources/gboard/appicon/ic_gboardsamsung_dark.png" width="96" height="96" alt="Gboard ASR" />

# Gboard ASR

**Офлайн и облачный голосовой ввод (GigaAM, TinyASR, ElevenLabs, Deepgram, Groq) + словарь Яндекса (YDIC) + все патчи GboardSamsung**

[English](README.md) · **Русский**

<p>
  <a href="https://github.com/ElectroUndead/Gboard-ASR/releases/latest"><img src="https://img.shields.io/github/v/release/ElectroUndead/Gboard-ASR?style=flat-square&label=release&color=00ACC1" alt="Последний релиз" /></a>
  <a href="https://yadi.sk/d/F2cf7L8TA9C_Pg"><img src="https://img.shields.io/badge/Готовые%20APK-Яндекс.Диск-ffcc00?style=flat-square" alt="Готовые APK на Яндекс.Диске" /></a>
  <a href="https://boosty.to/electroundead"><img src="https://img.shields.io/badge/Поддержать-Boosty-F15F2C?style=flat-square" alt="Boosty" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/ElectroUndead/Gboard-ASR?style=flat-square&color=green" alt="GPL-3.0" /></a>
</p>

</div>

---

**Gboard ASR** это модифицированный Gboard (база `Gboard 18.8.3`, `arm64-v8a`), который объединяет быстрое офлайн и облачное распознавание речи, внешний офлайн словарь Яндекса (YDIC) и полный набор доработок `GboardSamsung` в стиле Samsung One UI и Keys Cafe. Работает без root прав.

## Готовые APK

Проверенные сборки и словарь `yandex_max_ru.ydic` лежат в постоянной папке на Яндекс.Диске (готовые APK на GitHub не загружаются):

- **Яндекс.Диск (актуальные версии):** https://yadi.sk/d/F2cf7L8TA9C_Pg

| Вариант | Имя пакета | Как устанавливается |
| :--- | :--- | :--- |
| **Клон (рекомендуется)** | `gboardasr.com.google.android.inputmethod.latin` | Ставится рядом с обычным Gboard как отдельная клавиатура **Gboard ASR**. Ничего не затирает и не конфликтует с Google Play. |
| **Standalone** | `com.google.android.inputmethod.latin` | Ставится вместо обычного Gboard. Нужно предварительно удалить стоковый Gboard и отключить его автообновление в Google Play. |

## Установка патчей через Morphe Manager

Если вы собираете APK самостоятельно, добавьте этот источник в **Morphe Manager**:

```text
https://raw.githubusercontent.com/ElectroUndead/Gboard-ASR/main/patches-bundle.json
```

Готовые файлы патчей `.mpp` также приложены к каждому [релизу на GitHub](https://github.com/ElectroUndead/Gboard-ASR/releases).

---

## Голосовой ввод, словарь и дополнения

Настраивается в разделе **Настройки Gboard ASR -> GigaAM и дополнения**:

### Офлайн распознавание речи (работает без интернета)
Модели скачиваются прямо из настроек клавиатуры, чтобы сам APK оставался лёгким:
- **GigaAM Multilingual v2 (GGUF, 21 язык + автоопределение, сама ставит знаки препинания и заглавные буквы):**
  - `Q4_K_M` (~445 МБ): лучший выбор для большинства телефонов, быстро работает и экономит оперативную память.
  - `Q8_0` (~795 МБ): максимальная точность, подходит для телефонов с 12+ ГБ ОЗУ.
  - Языки: автоопределение, русский, английский, казахский, кыргызский, узбекский, белорусский, таджикский, туркменский, азербайджанский, армянский, грузинский, башкирский, татарский, немецкий, французский, испанский, итальянский, нидерландский, польский, португальский, румынский.
- **GigaAM-Dev и GigaAM-Dev 10K (GGUF):** офлайн модели под русский язык на базе `transcribe.cpp`.
- **TinyASR (~32 МБ):** очень лёгкий и быстрый офлайн движок с выводом текста прямо во время речи. Есть 14 языковых пакетов (RU/EN/UK, UZ латиница и кириллица, KK/KY, TR/AZ и другие).
- **Общая папка `/sdcard/GigaAM`:** скачанные модели сохраняются на телефоне и не пропадают при переустановке или обновлении клавиатуры.

### Облачные провайдеры (по своим API ключам)
- **ElevenLabs Scribe v2**, **Deepgram Nova-3** и **Groq Whisper v3 Turbo**.
- Встроенная проверка соединения (пинг) для всех добавленных ключей.
- В любой момент можно переключиться обратно на штатный голос Google.

### Управление диктовкой и удобства
- **Два режима диктовки:** обычное окно (удобно поправить, скопировать или сменить движок) и **стриминг** (текст печатается сразу, пока вы говорите).
- **Диктовка по правому краю пробела:** зажмите правую часть пробела и говорите, отпустите, и текст сразу вставится.
- **Плитка GigaAM в панели инструментов:** короткое нажатие открывает полные настройки, удержание открывает быстрое меню смены режима и движка.
- Можно скрыть стандартный значок микрофона в шапке, включить автокопирование каждой фразы в буфер обмена, смотреть историю диктовок и сохранять все настройки и ключи в JSON файл.
- Вырезаны назойливые промо баннеры внутри Gboard.

### Внешний офлайн словарь Яндекса (YDIC)
- Подсказки слов и автозамена опечаток по пробелу из большого русского словаря `yandex_max_ru.ydic` (~52 МБ). Чтобы отменить замену, достаточно нажать Backspace.
- Можно скрыть стандартные подсказки Gboard, пока активен словарь YDIC.
- **Как подключить:** скачайте `yandex_max_ru.ydic` в папку `/sdcard/Download/` (клавиатура найдёт его сама) или выберите вручную через **GigaAM и дополнения -> Дополнения и словарь -> Выбрать .ydic**.

---

## Возможности GboardSamsung (One UI и Keys Cafe)

Настраивается в разделе **Настройки Gboard ASR -> Патчи**:

- **Эффекты и звуки в стиле Keys Cafe:** 8 эффектов подсветки фона и 6 эффектов подсветки клавиш со своими цветами, встроенные звуки в стиле iOS, импорт любых `.zip` паков со звуками и 6 плавных анимаций подсказок.
- **Жесты пробела Samsung и 2D курсор:** свайп по пробелу для переключения языков (3 режима), удержание пробела для 2D курсора во все стороны с затемняющей вуалью (во встроенном переводчике работает без затемнения) и отключаемые шевроны `< Русский >`.
- **Темы и внешний вид:** чистая чёрная AMOLED тема (`#000000` до самого низа экрана) с сохранением акцентов Material You, матовое стекло (Frosted Glass) с живым размытием фона, импорт ZIP тем (в том числе из Rboard), форма клавиш, скругление панели, размер эмодзи, разделённая клавиатура, от 3 до 8 иконок на верхней панели с круглыми подложками и скрытие клавиатуры свайпом вниз.
- **Буфер обмена как в Samsung:** сохраняет скопированный текст цельным блоком (не режет сообщение на отдельные карточки со ссылками и телефонами), кнопка очистки незакреплённых записей в один тап, плавающий Backspace прямо в буфере и увеличенный лимит хранения.
- **Полезные инструменты:** текстовые ярлыки с учётом регистра, клавиша Enter вместо отправки в чатах WhatsApp, кнопка автозаполнения паролей (Bitwarden, Google, Samsung Pass), калькулятор прямо в строке подсказок, быстрые действия по долгому нажатию, режим инкогнито, инструменты письма ИИ, проверка грамматики, Bluetooth микрофон и полный бэкап настроек.

---

## Сборка из исходников

```powershell
# Собрать единый бандл патчей Morphe (.mpp)
.\gradlew.bat :patches:buildAndroid

# Прогнать тесты голосового модуля
.\gradlew.bat :extensions:voice:test

# Пропатчить и подписать APK локально
powershell -ExecutionPolicy Bypass -File .\scripts\build-apk.ps1
```

---

## Автор и поддержка

Автор мода GigaAM / Gboard ASR: **ElectroUndead**

- **Репозиторий GitHub:** https://github.com/ElectroUndead/Gboard-ASR
- **Профиль GitHub:** https://github.com/ElectroUndead
- **Boosty (карта / СБП):** https://boosty.to/electroundead
- **Профиль на 4PDA:** https://4pda.to/forum/index.php?showuser=1951052

| Сеть | Адрес |
| :--- | :--- |
| **USDT (TON)** | `UQDvOdTPAoCqlkgJ_7uvL2NOTT27IyiGstilNO92L3RYH7fd` |
| **USDT (Tron TRC20)** | `THdVnJNCgf41F8cgRy8LcVrJN7LiuRBZaC` |
| **USDT (ERC20 / BEP20)** | `0x953254AF89D7E3bbD9B3a713f44A1148B61fb5f0` |
| **USDT (Solana)** | `AQXhSWY4brvFqY4Hv2xwLdGdkWAJBD8f1J6XiPLfyafH` |

## Благодарности и лицензия

- Основано на проектах [vortexnode/GboardSamsung](https://github.com/vortexnode/GboardSamsung) и [jasonwu1994/Gboard-patches](https://github.com/jasonwu1994/Gboard-patches).
- Офлайн модели речи работают на базе [GigaAM](https://huggingface.co/ai-babai/gigaam-multilingual-v2-gguf), `transcribe.cpp` и [TelegramMessenger/TinyASR](https://huggingface.co/TelegramMessenger/TinyASR).
- Распространяется по лицензии [GPL-3.0](LICENSE).
