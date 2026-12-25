# ARCHITECTURE.md — Архитектура и инженерные правила (AudiobookPlayer)

## 1. Технологический стек (зафиксированные ориентиры)

Проект собирается на виртуальной машине с Android SDK и JDK 17. Выбор нативного Kotlin + Media3 избавляет от установки Flutter/Dart SDK и нативных плагинов и даёт фоновый аудиодвижок из коробки.

| Компонент | Технология | Назначение |
| :--- | :--- | :--- |
| Язык и сборка | Kotlin 2.0.x, Gradle Kotlin DSL, KSP | Основной код, генерация кода Room |
| SDK | `minSdk = 30`, `compileSdk = 35`*, `targetSdk = 35`* | Android 11+ (*подстроить под установленный SDK на ВМ в Фазе 0) |
| UI | Jetpack Compose + Material 3 + Navigation Compose | Однонаправленный декларативный UI |
| Аудио | AndroidX Media3 (`media3-exoplayer`, `media3-session`, `media3-common`) | Декодирование, фоновый `MediaSessionService`, скорость без искажения тона, Audio Focus |
| Хранилище | Room (SQLite) + DataStore Preferences | Книги, треки, главы, прогресс, закладки, настройки |
| Асинхронность | Kotlin Coroutines + `StateFlow` / `SharedFlow` | Фоновый I/O, реактивное состояние UI |
| Обложки | Coil Compose | Асинхронная загрузка и кэширование обложек |
| Тестирование | JUnit 4/5, Kotlin Coroutines Test, Turbine | Быстрые JVM-тесты на ВМ без эмулятора |

## 2. Четырёхслойная архитектура и зависимости

Направление зависимостей строго одностороннее: **`ui` → `player` / `data` → `domain`**. Ни один файл в `domain` не имеет права импортировать `android.*`, `androidx.*` или `room.*`.

```text
app/src/main/java/com/audiobook/player/
├── domain/                       # СЛОЙ 1: Чистый Kotlin (0 зависимостей от Android)
│   ├── model/
│   │   ├── Book.kt               # Доменные модели: Book, Track, Chapter, PlaybackProgress, Bookmark
│   │   ├── BookStatus.kt         # NEW, IN_PROGRESS, COMPLETED
│   │   ├── PlayerState.kt        # Неизменяемый снимок состояния плеера
│   │   └── UserSettings.kt       # Настройки скорости, шагов перемотки, умного отката
│   ├── logic/
│   │   ├── NaturalSort.kt        # Естественная сортировка строк и путей (Глава 2 < Глава 10)
│   │   ├── TimelineCalculator.kt # Пересчёт глобальной позиции книги <-> (trackId, offsetMs, chapter)
│   │   ├── SmartRewindPolicy.kt  # Расчёт отката после длительной паузы
│   │   └── ChapterBuilder.kt     # Построение списка глав из треков и/или встроенных меток
│   └── repository/
│       ├── BookRepository.kt     # Интерфейс хранилища книг и прогресса
│       └── SettingsRepository.kt # Интерфейс настроек
│
├── data/                         # СЛОЙ 2: База данных Room, DataStore и сканер SAF
│   ├── db/
│   │   ├── AppDatabase.kt        # RoomDatabase
│   │   ├── Entities.kt           # BookEntity, TrackEntity, ChapterEntity, ProgressEntity, BookmarkEntity
│   │   ├── BookDao.kt            # Запросы книг, треков, глав
│   │   ├── ProgressDao.kt        # Атомарное обновление прогресса и закладок
│   │   └── Mappers.kt            # Маппинг Entity <-> Domain
│   ├── scanner/
│   │   ├── SafLibraryScanner.kt  # Обход DocumentFile (файл или дерево папок) с Cancel/Coroutine
│   │   ├── AudioMetadataReader.kt# Извлечение длительности, тегов, обложек (MediaMetadataRetriever)
│   │   └── Mp4ChapterParser.kt   # Чтение встроенных глав M4B (атомы chpl / chap)
│   ├── repository/
│   │   ├── BookRepositoryImpl.kt
│   │   └── SettingsRepositoryImpl.kt
│   └── cover/
│       └── CoverCacheManager.kt  # Сохранение обложек в filesDir/covers/<bookId>.jpg
│
├── player/                       # СЛОЙ 3: Аудиодвижок Media3 и фоновый сервис
│   ├── AudiobookPlaybackService.kt # MediaSessionService + ExoPlayer + AudioAttributes + Noisy
│   ├── PlaybackController.kt     # Мост UI <-> MediaController, публикует StateFlow<PlayerState>
│   ├── ProgressAutoSaver.kt      # Периодическое (5с) и событийное сохранение прогресса в Room
│   └── SleepTimerManager.kt      # Таймер сна (минуты / до конца главы) + плавное затухание
│
├── ui/                           # СЛОЙ 4: Jetpack Compose (только отображение и интенты)
│   ├── theme/                    # Color.kt, Type.kt, Theme.kt
│   ├── navigation/               # AppNavGraph.kt
│   ├── library/                  # LibraryViewModel.kt, LibraryScreen.kt, BookCard.kt
│   ├── player/                   # PlayerViewModel.kt, PlayerScreen.kt, MiniPlayerBar.kt
│   ├── sheets/                   # ChaptersSheet.kt, BookmarksSheet.kt, SpeedSheet.kt, SleepTimerSheet.kt
│   └── settings/                 # SettingsViewModel.kt, SettingsScreen.kt
│
├── di/
│   └── AppContainer.kt           # Ручной DI (без Hilt/Dagger, простая сборка на ВМ)
├── AudiobookApp.kt               # Application, инициализирует AppContainer
└── MainActivity.kt               # Точка входа Compose + SAF ActivityResultContracts
```

## 3. Схема базы данных (Room / SQLite)

Все таблицы связаны через `book_id` с `ForeignKey.CASCADE`, чтобы удаление книги атомарно очищало треки, главы, прогресс и закладки.

### Таблица `books`
| Поле | Тип SQLite | Описание |
| :--- | :--- | :--- |
| `id` | `TEXT PRIMARY KEY` | UUID книги |
| `title` | `TEXT NOT NULL` | Название книги |
| `author` | `TEXT NOT NULL` | Автор |
| `root_uri` | `TEXT NOT NULL UNIQUE` | Persistable SAF URI файла или папки |
| `source_type` | `TEXT NOT NULL` | `SINGLE_FILE` или `DIRECTORY` |
| `cover_path` | `TEXT` | Локальный путь к кэшированной обложке |
| `total_duration_ms` | `INTEGER NOT NULL` | Суммарная длительность всех треков |
| `playback_speed` | `REAL NOT NULL` | Индивидуальная скорость книги (по умолчанию `1.0`) |
| `added_at` | `INTEGER NOT NULL` | Epoch ms добавления |
| `last_played_at` | `INTEGER` | Epoch ms последнего воспроизведения |

### Таблица `tracks`
| Поле | Тип SQLite | Описание |
| :--- | :--- | :--- |
| `id` | `TEXT PRIMARY KEY` | UUID трека |
| `book_id` | `TEXT NOT NULL` | FK → `books.id` (`CASCADE`), индекс |
| `file_uri` | `TEXT NOT NULL` | SAF URI аудиофайла |
| `relative_path` | `TEXT NOT NULL` | Относительный путь (`Том 1/01.mp3`) |
| `volume_name` | `TEXT` | Название подпапки-тома (если есть) |
| `title` | `TEXT NOT NULL` | Название трека из тегов или имени файла |
| `duration_ms` | `INTEGER NOT NULL` | Длительность трека в мс |
| `sort_order` | `INTEGER NOT NULL` | Индекс после естественной сортировки |

### Таблица `chapters`
| Поле | Тип SQLite | Описание |
| :--- | :--- | :--- |
| `id` | `TEXT PRIMARY KEY` | UUID главы |
| `book_id` | `TEXT NOT NULL` | FK → `books.id` (`CASCADE`), индекс |
| `track_id` | `TEXT NOT NULL` | FK → `tracks.id` (`CASCADE`) |
| `volume_name` | `TEXT` | Название тома для группировки в UI |
| `title` | `TEXT NOT NULL` | Название главы |
| `start_ms` | `INTEGER NOT NULL` | Начало главы внутри `track_id` |
| `end_ms` | `INTEGER NOT NULL` | Конец главы внутри `track_id` |
| `order_index` | `INTEGER NOT NULL` | Глобальный порядковый номер главы в книге |

### Таблица `playback_progress`
| Поле | Тип SQLite | Описание |
| :--- | :--- | :--- |
| `book_id` | `TEXT PRIMARY KEY` | FK → `books.id` (`CASCADE`) |
| `current_track_id` | `TEXT NOT NULL` | ID активного трека |
| `position_ms` | `INTEGER NOT NULL` | Позиция внутри активного трека |
| `updated_at` | `INTEGER NOT NULL` | Epoch ms последнего сохранения |
| `is_completed` | `INTEGER NOT NULL` | `0` или `1` |

### Таблица `bookmarks`
| Поле | Тип SQLite | Описание |
| :--- | :--- | :--- |
| `id` | `TEXT PRIMARY KEY` | UUID закладки |
| `book_id` | `TEXT NOT NULL` | FK → `books.id` (`CASCADE`), индекс |
| `track_id` | `TEXT NOT NULL` | ID трека |
| `position_ms` | `INTEGER NOT NULL` | Таймкод закладки в треке |
| `chapter_title` | `TEXT NOT NULL` | Снимок названия главы |
| `note` | `TEXT NOT NULL` | Пользовательская заметка (может быть пустой) |
| `created_at` | `INTEGER NOT NULL` | Epoch ms создания |

## 4. Архитектура аудиослоя (Media3)

1. **`AudiobookPlaybackService : MediaSessionService()`:**
   - Создаёт `ExoPlayer` с `AudioAttributes`: `USAGE_MEDIA` и `CONTENT_TYPE_SPEECH`, включёнными `handleAudioFocus = true` и `setHandleAudioBecomingNoisy(true)`.
   - Поддерживает плейлист книги как список `MediaItem` (каждый `Track` книги загружается в `ExoPlayer` с метаданными `title`, `artist`, `artworkUri`, `mediaId = track.id`).
   - Выставляет `PlaybackParameters(speed, pitch = 1.0f)` для сохранения естественного голоса.
   - При переключении между треками и при паузе/остановке вызывает `ProgressAutoSaver.saveNow()`.
2. **`PlaybackController`:**
   - Подключается к `AudiobookPlaybackService` через `MediaController.Builder`.
   - Единственная точка управления плеером для всех ViewModel: `loadBook(bookId)`, `togglePlayPause()`, `seekTo(trackId, positionMs)`, `seekRelative(deltaMs)`, `setSpeed(speed)`, `nextChapter()`, `previousChapter()`.
   - Экспортирует единый `StateFlow<PlayerState>`, объединяющий данные текущей книги/глав и живую позицию плеера (обновляется каждые 500 мс пока идёт воспроизведение).
3. **`AndroidManifest.xml` (обязательные права и сервис):**
   - `<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />`
   - `<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />`
   - `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` (для Android 13+)
   - `<uses-permission android:name="android.permission.WAKE_LOCK" />`
   - Объявление `AudiobookPlaybackService` с `android:foregroundServiceType="mediaPlayback"` и `intent-filter` на `androidx.media3.session.MediaSessionService`.

## 5. Жёсткие правила для ИИ-агентов (Guardrails)

1. **Размер файлов:** каждый `.kt` файл строго **до 350–400 строк**. Запрещено создавать монолитные экраны или ViewModel на 1000+ строк — выносить компоненты и логику в отдельные файлы.
2. **Ручной DI без глобальных синглтонов:** запрещены `object GlobalState` и статические ссылки на `Context` или `Database`. Все зависимости создаются в `AppContainer(context)` и передаются через конструкторы.
3. **Однонаправленный поток данных (UDF):** Composable-функции принимают только неизменяемый `UiState` и коллбэки `onAction`. Никакой бизнес-логики, работы с Room или расчётов длительности внутри `@Composable`.
4. **Нулевой блокирующий I/O на Main-потоке:** все обращения к `ContentResolver`, `DocumentFile`, `MediaMetadataRetriever` и `Room` выполняются строго на `Dispatchers.IO`.
5. **Безопасность SAF и ресурсов:** любой `MediaMetadataRetriever` и `InputStream` открываются строго через `.use {}` / `try-finally { release() }`. При `SecurityException` или `FileNotFoundException` книга переводится в состояние ошибки доступа без падения приложения.
6. **Тестируемость на ВМ без эмулятора:** вся логика сортировки, расчёта глав, прогресса, умного отката и таймера сна покрывается быстрыми JVM-тестами (`./gradlew testDebugUnitTest`).
