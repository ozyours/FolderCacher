# FolderCacher — Roadmap

This file tracks the project plan. Committed Plan = discussed and committed (done).
Pending Plan = missing, not yet discussed.

## Committed Plan

- [x] **Project scaffolding** — Maven Java 26 skeleton (`pom.xml`, `org.foldercacher.Main` hello-world), `.gitignore`, IntelliJ metadata, and `opencode.json` permissions for `../AtlasUI` and `mvn` (`cae3e51`)
- [x] **Project docs** — `AGENTS.md`, `ROADMAP.md`, and an ignore rule for `.idea/vcs.xml` (`8131702`)
- [x] **Config model and persistence** — `FolderConfig`/`CacheConfig` read and write the `Dir`/`CachePercent`/`Threads`/`ExcludeDir` array schema with strict types and absolute-path validation; `ConfigStore` loads and atomically saves `config.json` under the per-user application-data directory from `AppPaths` (`cac85b8`)
- [x] **Directory enumeration and streaming** — `FileEnumerator` prunes excluded sub-trees and records visit failures; `FileStreamer` reads a capped prefix through `InputStream` with a thread-local 1 MiB buffer; `CalculateBytesToRead` rounds the percentage up so non-empty files are touched (`cac85b8`)
- [x] **Caching engine** — `CacheEngine`/`CacheRun` process directories sequentially with a bounded pool of `GetEffectiveThreads()` workers, cooperative cancellation with a 5 second drain grace period, and `ICacheProgressListener` snapshots plus `FolderResult`/`CacheSummary` outcomes (`cac85b8`)
- [x] **AtlasUI desktop front end** — `AppLauncher`/`FolderCacherApp` open a themed window; `MainView` lists directories with start/cancel controls, palette-driven progress bar and first-failure reporting; `FolderEditor` edits settings in place and `ConfigStore` refuses to overwrite an unreadable file; engine callbacks are marshalled with `Platform.runLater`, time-throttled and tagged with a run generation (`cac85b8`)
- [x] **Dependencies and tests** — `com.atlasui:AtlasUI:0.1.0-SNAPSHOT`, `org.openjfx:javafx-controls:21`, `org.json` and JUnit 5 with exec/jar/dependency plugin wiring, plus 49 JUnit 5 tests covering config round-trips, validation, exclusion pruning, percentage math, streaming caps, engine runs and UI formatting (`cac85b8`)
- [x] **Source reformat** — repo-wide Javadoc expansion and statement joining applied by the IDE formatter, no behavior changes (`bccbc26`)
- [x] **Run scope** — **Start caching** caches only the highlighted directory: `MainView` requires a selection, snapshots a one-entry `CacheConfig` and keeps Start disabled without one; `FinishRun` restates a failed settings save (`a20118f`)

## Pending Plan

### Caching run

- [ ] **Progress throttling in the engine** — `CacheRun` emits one snapshot per completed file; the UI drops most of them, but coalescing inside the engine would also spare non-UI listeners.
- [ ] **Bulk runs** — the UI caches only the highlighted entry; add an explicit "Cache all" or multi-select action so several directories can run together again (the engine already accepts a multi-entry `CacheConfig`).
- [ ] **Per-folder scheduling** — a multi-entry `CacheConfig` is processed strictly sequentially; decide whether independent `Dir` entries should run concurrently with a shared thread budget (only reachable programmatically until bulk runs return).
- [ ] **Skip rules** — only directory excludes exist; consider file-level include/exclude patterns if caching partial trees becomes necessary.

### Configuration

- [ ] **Schema versioning** — `config.json` is a bare array with no version marker, so future format changes will need heuristics; add a versioned envelope when the schema first changes.
- [ ] **Config migration on validation failure** — `ConfigException` currently aborts loading; the settings UI needs a recovery path that preserves the unreadable file instead of overwriting it.

### Engineering hygiene

- [ ] **Maven wrapper** — `.mvn/` is empty and `mvnw`/`mvnw.cmd` are absent; commit the wrapper so builds do not depend on a local Maven install.
- [ ] **AtlasUI artifact source** — the UI depends on `com.atlasui:AtlasUI:0.1.0-SNAPSHOT` installed locally from `../AtlasUI`; publish a release or add a repository so a clean checkout builds.
- [ ] **Packaging** — `mvn package` now produces an executable `FolderCacher-1.0-SNAPSHOT.jar` with `target/lib` on its manifest class path, but there is no `jpackage`/`javafx-maven-plugin` app image and no `module-info.java`; define how a platform installer and module path are produced (the classpath launch still prints the JavaFX "unnamed module" warning).
- [ ] **UI test harness** — `Formats` is unit-tested, but `MainView`/`FolderEditor` state (commit, save refusal, cancel/finish) has no automated coverage; a JavaFX toolkit test bootstrap would close that gap.
- [ ] **Theme persistence** — the light/dark `AComboBox` switch is per session; store the choice next to the folder configuration.
- [ ] **CI** — no workflow files; add a build job running `mvn verify` (blocked on the AtlasUI artifact source).
- [ ] **Cancellation-during-streaming test** — current coverage cancels before the run starts; add a deterministic test for cancelling mid-stream and for the grace-period exit path.

### Known issues

- AtlasUI is resolved from the local Maven repository only; a fresh clone needs `mvn install` in `../AtlasUI` first.
- `mvn exec:java` launches JavaFX from the classpath, so the runtime prints "Unsupported JavaFX configuration: classes were loaded from unnamed module"; packaging should use the module path.
- A blocked device read cannot be interrupted; cancellation returns after a 5 second grace period with a partial result and workers may still be draining.
- The progress bar is per-directory: exact while a run covers one directory, but it would restart at 0% per entry if multi-entry runs return.
- `.idea/` tracking is inconsistent (`encodings.xml`/`misc.xml` committed, the rest ignored), so IDE metadata edits churn the working tree.
- Concurrent `ConfigStore.Save` calls target unique temp files, but there is no locking, so the last writer wins without warning.
