# AGENT_PLAN.md — Пофазный план реализации на виртуальной машине

Документ рассчитан на пофазное выполнение ИИ-агентом. Рекомендуется запускать **новую чистую сессию агента на каждую фазу**, передавая ему `SPEC.md`, `ARCHITECTURE.md` и номер текущей фазы из этого файла.

## Фаза 0. Аудит ВМ и каркас Gradle

**Цель:** проверить установленные на виртуальной машине модули Android SDK, избежать лишних скачиваний и собрать пустой компилируемый проект.

**Задачи:**
1. Проверить окружение командами:
   - `java -version` (нужен JDK 17+)
   - `echo $ANDROID_HOME` (или `$ANDROID_SDK_ROOT`)
   - `ls $ANDROID_HOME/platforms` и `ls $ANDROID_HOME/build-tools`
2. Выбрать `compileSdk` и `targetSdk` в `app/build.gradle.kts` строго под уже установленную на ВМ платформу (например, `34` или `35`, если `android-34`/`android-35` уже есть в `$ANDROID_HOME/platforms`).
3. Создать каркас проекта с `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `AudiobookApp.kt`, `MainActivity.kt` и заглушкой `AppContainer.kt`.
4. Настроить `gradlew` (Gradle Wrapper) и убедиться, что зависимости резолвятся.

**Критерий готовности (DoD):**
- `./gradlew assembleDebug` и `./gradlew testDebugUnitTest` завершаются с кодом `0`.

## Фаза 1. Слой `domain` (чистый Kotlin + 100% юнит-тесты)

**Цель:** реализовать всю бизнес-логику без единого импорта Android SDK.

**Задачи:**
1. Создать модели в `domain/model/`: `Book`, `Track`, `Chapter`, `PlaybackProgress`, `Bookmark`, `BookStatus`, `PlayerState`, `UserSettings`, `BookWithProgress`.
2. Реализовать `NaturalSort.kt`:
   - Корректная сортировка кириллицы и латиницы с числами (`Глава 2` < `Глава 10`, `01_intro.mp3` < `2_chapter.mp3`, `Том 1/Глава 10` < `Том 2/Глава 1`).
3. Реализовать `TimelineCalculator.kt`:
   - Подсчёт общего прошедшего времени книги, процента прослушивания (`0.0..1.0`), оставшегося времени с учётом `playbackSpeed`.
   - Поиск текущей главы по `(trackId, positionMs)`.
   - Расчёт целевого `(trackId, positionMs)` при переходе на следующую/предыдущую главу и при относительной перемотке `-15s / +30s` с переходом через границы треков.
4. Реализовать `SmartRewindPolicy.kt`:
   - Если `pauseDurationMs >= thresholdMs`, откатывать позицию на `rewindMs`, не уходя раньше начала текущей главы.
5. Реализовать `ChapterBuilder.kt`:
   - Объединение списка отсортированных треков и опциональных встроенных глав (из `.m4b`) в плоский упорядоченный список `Chapter`.
6. Определить интерфейсы `BookRepository` и `SettingsRepository`.
7. Написать подробные юнит-тесты в `app/src/test/java/com/audiobook/player/domain/` на все алгоритмы и граничные случаи.

**Критерий готовности (DoD):**
- В `domain/` нет импортов `android.*` и `androidx.*`.
- `./gradlew testDebugUnitTest` проходит на 100% (все тесты `NaturalSort`, `TimelineCalculator`, `SmartRewindPolicy`, `ChapterBuilder` зелёные).

## Фаза 2. Слой `data` (Room, DataStore, SAF-сканер, метаданные)

**Цель:** реализовать хранение книг и прогресса в SQLite (Room), а также импорт одиночных файлов и папок с томами/главами.

**Задачи:**
1. Создать сущности Room (`Entities.kt`), `BookDao.kt`, `ProgressDao.kt`, `AppDatabase.kt`, `Mappers.kt` по схеме из `ARCHITECTURE.md`.
2. Реализовать `BookRepositoryImpl.kt` (транзакционная вставка книги + треков + глав + начального прогресса, обновление прогресса, CRUD закладок, пересканирование, удаление).
3. Реализовать `SettingsRepositoryImpl.kt` на Jetpack DataStore Preferences.
4. Реализовать `CoverCacheManager.kt` (сохранение `ByteArray` или файла обложки в `context.filesDir/covers/` с ресайзом до 600x600 для экономии памяти).
5. Реализовать `AudioMetadataReader.kt` (длительность, `TITLE`, `ALBUM`, `ARTIST`, встроенная обложка через `MediaMetadataRetriever` с безопасным `release()`).
6. Реализовать `Mp4ChapterParser.kt` (базовый чистый Kotlin парсер атомов `chpl` из `.m4b`/`.m4a` файлов; при отсутствии атома — безопасный возврат пустого списка).
7. Реализовать `SafLibraryScanner.kt`:
   - `importSingleFile(uri)`: проверка расширения, чтение метаданных и глав, сохранение обложки.
   - `importFolder(treeUri)`: рекурсивный обход `DocumentFile` (до 4 уровней), фильтрация аудио, естественная сортировка `NaturalSort`, извлечение `volumeName` из имени подпапки, поиск `cover.jpg`/`folder.jpg`, пропуск битых файлов с отчётом.
8. Написать JVM-тесты на `Mp4ChapterParser` (с синтетическим бинарным `chpl` буфером) и маппинг данных.

**Критерий готовности (DoD):**
- KSP успешно генерирует код Room без ошибок и предупреждений о схемах.
- `./gradlew testDebugUnitTest` и `./gradlew compileDebugKotlin` завершаются успешно.

## Фаза 3. Слой `player` (Media3 Service, контроллер, автосохранение, таймер сна)

**Цель:** обеспечить надёжное фоновое воспроизведение, системное управление и автосохранение прогресса.

**Задачи:**
1. Реализовать `AudiobookPlaybackService : MediaSessionService()`:
   - Настройка `ExoPlayer` с `AudioAttributes(USAGE_MEDIA, CONTENT_TYPE_SPEECH)`, `handleAudioFocus = true`, `setHandleAudioBecomingNoisy(true)`.
   - Настройка `MediaSession` и кастомных кнопок уведомления (`-15с`, `Play/Pause`, `+30с`).
   - Корректное освобождение ресурсов в `onDestroy()` и `onTaskRemoved()`.
2. Реализовать `ProgressAutoSaver.kt`:
   - Цикл сохранения каждые 5 секунд во время воспроизведения.
   - Метод `saveNow()` при паузе, перемотке, смене трека и завершении книги.
   - Логика автоматической отметки `isCompleted = true` в конце последнего трека.
3. Реализовать `SleepTimerManager.kt`:
   - Режимы: выкл, N минут, «до конца текущей главы».
   - Плавное снижение громкости за последние 10 секунд и постановка на паузу с восстановлением громкости.
   - Покрыть логику таймера юнит-тестами с `TestScope` / виртуальным временем.
4. Реализовать `PlaybackController.kt`:
   - Подключение к `AudiobookPlaybackService` через `MediaController`.
   - Загрузка книги по `bookId`, восстановление трека и позиции с применением `SmartRewindPolicy`, установка `PlaybackParameters(speed, 1.0f)`.
   - Публикация `StateFlow<PlayerState>`.

**Критерий готовности (DoD):**
- `./gradlew testDebugUnitTest` и `./gradlew compileDebugKotlin` проходят без ошибок.
- Все права и `AudiobookPlaybackService` корректно зарегистрированы в `AndroidManifest.xml`.

## Фаза 4. Слой `ui` (Jetpack Compose) и финальная сборка APK

**Цель:** собрать чистый, отзывчивый Material 3 интерфейс и получить готовый `app-debug.apk`.

**Задачи:**
1. Настроить Material 3 тему (светлая/тёмная/системная) и навигацию (`Library` ↔ `Player` ↔ `Settings`).
2. Реализовать `LibraryViewModel` и `LibraryScreen`:
   - Список книг с обложками, прогресс-барами, фильтрами статуса и поиском.
   - FAB `+` с выбором «Добавить файл» (`OpenDocument`) и «Добавить папку» (`OpenDocumentTree`) с вызовом `takePersistableUriPermission`.
   - Индикатор сканирования папки и диалог подтверждения удаления / пересканирования.
   - `MiniPlayerBar` внизу экрана при наличии активной книги.
3. Реализовать `PlayerViewModel` и `PlayerScreen`:
   - Обложка, название книги, текущая глава/том, ползунок по главе (без дёрганья при перетаскивании), общий прогресс и оставшееся время.
   - Кнопки управления и нижняя панель (скорость, таймер сна, оглавление, закладки).
4. Реализовать модальные листы: `ChaptersSheet` (с группировкой по томам), `BookmarksSheet`, `SpeedSheet`, `SleepTimerSheet`.
5. Реализовать `SettingsViewModel` и `SettingsScreen` + запрос `POST_NOTIFICATIONS` на Android 13+.
6. Связать все слои в `AppContainer.kt` и `MainActivity.kt`.
7. Выполнить полную проверку и сборку:
   - `./gradlew testDebugUnitTest`
   - `./gradlew lintDebug` (устранить критические ошибки)
   - `./gradlew assembleDebug`

**Критерий готовности (DoD):**
- Готовый APK собран по пути `app/build/outputs/apk/debug/app-debug.apk`.
- Все юнит-тесты проходят, ни один файл не превышает 400 строк, в слое `domain` нет Android-зависимостей.

## Шаблон промпта для запуска агента на каждую фазу

```text
Прочитай SPEC.md, ARCHITECTURE.md и AGENT_PLAN.md.
Выполни строго ФАЗУ <N> из AGENT_PLAN.md.
Соблюдай все ограничения из ARCHITECTURE.md (размер файлов <= 400 строк, ручной DI через AppContainer, чистый domain без Android-импортов, нулевой блокирующий I/O на Main-потоке).
По завершении фазы запусти указанные в DoD команды Gradle, исправь все ошибки сборки и тестов и выдай краткий отчёт о созданных файлах и результатах проверок.
```
