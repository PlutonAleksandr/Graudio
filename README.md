# Graudio

Офлайн-плеер аудиокниг для **Android**, **Windows** и **Linux** без серверов, аккаунтов и рекламы.

> Примечание: внутренние Kotlin-пакеты (`com.audiobook.player`) и Android `applicationId` сохранены для обратной совместимости обновлений и локальных данных на устройстве.

## Возможности
- Импорт одиночных файлов (`.m4b`, `.mp3`, `.m4a`, `.opus`, `.ogg`, `.flac`, `.wav`) и папок с рекурсией до 4 уровней.
- Естественная сортировка файлов (`Глава 2` перед `Глава 10`), группировка глав по томам.
- Парсинг встроенных глав Nero `chpl` из `.m4b` / `.m4a` (`Mp4ChapterParser`).
- Поддержка обложек (`cover.jpg`, `cover.png`, `folder.jpg`, `front.jpg` и встроенных обложек на Android).
- Плавный ползунок главы, перемотка `-15 с` / `+30 с` (настраивается), скорость `0.75x–2.50x` с сохранением тона голоса.
- Умный откат после паузы, таймер сна (обратный отсчёт и до конца главы), закладки и автосохранение прогресса.
- Светлая, тёмная и системная темы (Material 3).

## Структура модулей
- `:shared` — чистый Kotlin/JVM-модуль (доменные модели, интерфейсы репозиториев, `TimelineCalculator`, `ChapterBuilder`, `NaturalSort`, `SmartRewindPolicy`, `Mp4ChapterParser`, `ScanFileRules` и JVM-тесты).
- `:app` — Android-приложение (Jetpack Compose, Media3/ExoPlayer, Room, DataStore, SAF).
- `:desktop` — Desktop-приложение для Windows и Linux (Compose Multiplatform 1.7.3, JSON-хранилище с атомарной записью `.tmp` → move, воспроизведение через `mpv` JSON IPC, сканирование через `java.io.File` и опциональный `ffprobe`).

## Требования
- JDK 17.
- Для сборки `:app` — Android SDK (путь указывается в `local.properties`).
- Для воспроизведения звука в `:desktop` — установленный [`mpv`](https://mpv.io/installation/) (Windows: `winget install mpv.mpv`, Linux: `sudo apt install mpv`). Без `mpv` приложение запускается и показывает инструкцию по установке. Для чтения длительности/тегов при импорте опционально используется `ffprobe` (без него длительность подтягивается из `mpv` при запуске).

## Команды сборки и проверки

### Тесты и сборка (Linux / ВМ)
```bash
./gradlew :shared:test :desktop:compileKotlin :desktop:test :app:testDebugUnitTest :app:assembleDebug --no-daemon
```

### Запуск и сборка Desktop на Windows
В `gradle.properties` указан Linux-путь `org.gradle.java.home=/opt/jdk-17`, поэтому на Windows передавайте локальный путь к JDK 17:
```powershell
.\gradlew.bat :desktop:run -Dorg.gradle.java.home="C:\Program Files\Eclipse Adoptium\jdk-17"
.\gradlew.bat :desktop:packageMsi -Dorg.gradle.java.home="C:\Program Files\Eclipse Adoptium\jdk-17"
.\gradlew.bat :desktop:packageUberJarForCurrentOS -Dorg.gradle.java.home="C:\Program Files\Eclipse Adoptium\jdk-17"
```

### Сборка Desktop-пакета на Linux
```bash
./gradlew :desktop:run --no-daemon
./gradlew :desktop:packageDeb --no-daemon
```

## Локальные данные Desktop
- **Windows:** `%APPDATA%\AudiobookPlayer\library.json`
- **Linux:** `~/.local/share/audiobook-player/library.json`
