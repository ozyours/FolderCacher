# AGENTS.md

## Project overview

- `FolderCacher` — desktop utility that streams (reads) files under configured directories so the **OS** populates its file cache. The app performs no caching itself; it only issues reads.
- State today: backend plus an AtlasUI/JavaFX desktop GUI; `Main` launches the window, and `mvn exec:java` runs the app.
- Data flow: `FolderCacherApp.start()` → `MainView` (editor forms over `CacheConfig`) → `ConfigStore.Save()`; **Start caching** (the highlighted directory only) → `CacheEngine.Start()` → `FileEnumerator` (per `Dir`, prunes `ExcludeDir`) → `ThreadPoolExecutor` sized by `GetEffectiveThreads()` → `FileStreamer` reads `CachePercent` of each file through an `InputStream` → UI marshals callbacks with `Platform.runLater`.

## Main components

- `org.foldercacher.config`
  - `FolderConfig` — one directory entry: `Dir`, `CachePercent`, `Threads`, `ExcludeDir`; validates and normalizes paths, JSON round-trip.
  - `CacheConfig` — root document: ordered list of `FolderConfig`, serialized as a JSON array.
  - `ConfigStore` — load/save `config.json`, temp-file + atomic move, `ConfigException` on bad data.
  - `AppPaths` — per-platform application-data directory and config path.
- `org.foldercacher.fs`
  - `FileEnumerator` — `walkFileTree`, prunes excluded sub-trees, records `FileFailure`s instead of aborting.
  - `FileEntry` (path + size), `EnumerationResult`, `FileFailure`.
- `org.foldercacher.stream`
  - `FileStreamer` — reads a capped prefix via `InputStream` + thread-local 1 MiB buffer; `CalculateBytesToRead` is the percentage math.
  - `StreamOutcome` — bytes read + cancelled flag.
- `org.foldercacher.engine`
  - `CacheEngine` — public entry point (`Start` async, `Run` blocking).
  - `CacheRun` — sequential per-directory orchestration, bounded worker pool, cooperative cancellation, progress snapshots.
  - `ICacheProgressListener`, `CacheProgress`, `FolderResult`, `CacheSummary` — reporting types.
- `org.foldercacher.ui`
  - `AppLauncher` — plain `main` that calls `Application.launch`, avoiding the classpath-launch warning for `Application` subclasses.
  - `FolderCacherApp` — `Application` shell: loads config, builds `MainView`, registers the scene with `ThemeManager`, asks `CanClose()` before exit.
  - `MainView` — window layout (header/theme switch, directory list, editor, footer with progress and run buttons); owns the `ConfigStore`, saves on start, caches only the highlighted directory, bridges engine callbacks to the FX thread and tags them with a run generation.
  - `FolderEditor` — in-place form for one `FolderConfig`; commits text on Enter/focus loss, validates atomically, adds/removes `ExcludeDir` entries inside the base directory.
  - `FolderListCell` — two-line list row (name, path/settings), `ProgressBarView` — palette-driven determinate bar, `Formats` — byte/duration/count formatting.
- `org.foldercacher.Main` — delegates to `AppLauncher` so the app can start from `java -cp ... org.foldercacher.Main`.

## Conventions

- Java 26 via `<maven.compiler.release>26</maven.compiler.release>`; JDK 26 toolchain required.
- Style: tabs, Allman braces, PascalCase methods and fields (`GetCachePercent()`, `Folders`, `CachePercent`), `I`-prefixed interfaces (`ICacheProgressListener`), records for value types.
- JSON: `org.json:json:20250517` — the same library AtlasUI exposes through `ISerializable`. No Jackson/Gson.
- UI: `com.atlasui:AtlasUI:0.1.0-SNAPSHOT` (from `../AtlasUI`, installed with `mvn install` there) plus `org.openjfx:javafx-controls:21`, which pulls base/graphics and the platform natives. Use AtlasUI components (`AButton`, `AText`, `ATextField`, `AListView`, `ASplitPane`, `AComboBox`) and `ThemeManager` rather than raw Modena controls.
- Run the app with `mvn exec:java`; both Maven and the JAR manifest use the `exec.mainClass` property (`org.foldercacher.Main`). `mvn package` also writes `target/FolderCacher-1.0-SNAPSHOT.jar` and copies runtime dependencies to `target/lib`, so `java -jar target/FolderCacher-1.0-SNAPSHOT.jar` runs the same entry point. The "Unsupported JavaFX configuration: classes were loaded from unnamed module" warning is expected on the classpath.
- Config file schema (top-level JSON array):
  ```json
  [{ "Dir": "C:\\Data", "CachePercent": 50, "Threads": 8, "ExcludeDir": ["C:\\Data\\Temp"] }]
  ```
- Config location: `%LOCALAPPDATA%\FolderCacher\config.json`; macOS `~/Library/Application Support/FolderCacher/config.json`; elsewhere `$XDG_CONFIG_HOME/foldercacher/` or `~/.config/foldercacher/`.
- `CachePercent` is per file, 0..100, rounded up; `Threads` 0 means `Runtime.availableProcessors()` (capped at 512); `ExcludeDir` entries are absolute and must sit inside their `Dir` to have any effect.
- Read buffer: 1 MiB, one per worker thread; streams only, never `Files.readAllBytes`/`readString` for cached files (config files are exempt).
- Tests: JUnit 5 (`junit-jupiter:5.11.4`) with `maven-surefire-plugin:3.5.4`; run `mvn test`. Build: `mvn compile`, `mvn package`.
- Branch `master`; output in `target/` (gitignored).

## Gotchas

- `Main` only forwards to `AppLauncher`; do not add logic there.
- `AtlasUI` is a `0.1.0-SNAPSHOT` artifact installed locally from `../AtlasUI` (`mvn install` there after changing it); a clean machine or CI cannot resolve it from Maven Central.
- The config file root must be a JSON array; a lone object fails to load with `ConfigException`.
- `FolderConfig` is mutable, so the engine snapshots `CachePercent` and effective threads at folder start; mutating an entry mid-run does not affect the running pool. The UI snapshots the selected entry before `Start`.
- **Start caching** runs only the highlighted directory, not every configured entry; there is no bulk run control. Start is disabled while the list has no selection.
- Excludes are matched syntactically (`equals`/`startsWith` on normalized paths); junction/symlink roots are not resolved, and excludes outside `Dir` are silently ineffective. The editor refuses to add one outside the base but does not prune existing out-of-tree entries.
- `CachePercent` rounds up (50% of a 1-byte file reads 1 byte); 0% scans without reading anything.
- Cancellation is cooperative plus a 5 second grace period: `Await()` can return before workers exit if a device read is stuck, and unattempted files are counted neither completed nor failed.
- Listener callbacks run on the run thread and worker threads; runtime exceptions from them are swallowed, and JavaFX callers must marshal to the application thread. `MainView` posts through `Platform.runLater` and drops callbacks from stale run generations.
- `CacheRun.GetCompletion()` returns a copy, so callers cannot complete the internal future; `MainView` uses it only to surface an exceptional exit.
- `ConfigStore.Load()` treats a non-existent file as empty but surfaces unreadable or malformed files instead of overwriting them; `Save` writes `config.json<random>.tmp` then moves it into place. The UI keeps the app usable when loading fails but refuses to save until the file is repaired.
- `FolderEditor` commits on Enter and focus loss, not per keystroke; pending text is also flushed by `CanClose()`, before saving, before **Start caching**, and before switching rows.
- No Maven wrapper: `.mvn/` is empty and untracked, `mvnw`/`mvnw.cmd` do not exist.
- `.idea/` is partially ignored (`.gitignore`, `encodings.xml`, `misc.xml` tracked; `workspace.xml`, `modules.xml`, `compiler.xml`, `jarRepositories.xml`, `libraries/`, `vcs.xml` ignored).
- No CI configuration exists.

See `ROADMAP.md` for planned work.
