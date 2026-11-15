# FolderCacher — Roadmap

This file tracks the project plan. Committed Plan = discussed and committed (done).
Pending Plan = missing, not yet discussed.

## Committed Plan

- [x] **Project scaffolding** — Maven Java 26 skeleton (`pom.xml`, `org.foldercacher.Main` hello-world), `.gitignore`, IntelliJ metadata, and `opencode.json` permissions for `../AtlasUI` and `mvn` (`cae3e51`)
- [x] **Project docs** — `AGENTS.md`, `ROADMAP.md`, and an ignore rule for `.idea/vcs.xml` (`8131702`)

### Implemented, awaiting commit

- [ ] **Config model** — `FolderConfig`/`CacheConfig` parse and write the `Dir`/`CachePercent`/`Threads`/`ExcludeDir` array schema with strict types and absolute-path validation.
- [ ] **Config persistence** — `ConfigStore` loads and atomically saves `config.json` under the per-user application-data directory resolved by `AppPaths`.
- [ ] **Directory enumeration** — `FileEnumerator` walks each `Dir` with `walkFileTree`, prunes excluded sub-trees and records visit failures.
- [ ] **Streaming reader** — `FileStreamer` reads a capped prefix through `InputStream` with a thread-local 1 MiB buffer, never a whole-file read.
- [ ] **Percent cap** — `CalculateBytesToRead` maps `CachePercent` to a per-file byte budget, rounded up so non-empty files are touched.
- [ ] **Worker pool and cancellation** — `CacheEngine`/`CacheRun` process directories sequentially with a bounded pool of `GetEffectiveThreads()` workers, cooperative cancellation and a 5 second drain grace period.
- [ ] **Progress reporting** — `ICacheProgressListener` publishes consistent `CacheProgress` snapshots plus per-file failures and `FolderResult`/`CacheSummary` outcomes.
- [ ] **Backend tests** — 49 JUnit 5 tests covering config round-trips, validation, exclusion pruning, percentage math, streaming caps, engine runs and UI formatting.
- [ ] **AtlasUI and JavaFX dependency** — `com.atlasui:AtlasUI:0.1.0-SNAPSHOT` plus `org.openjfx:javafx-controls:21` (which pulls base/graphics/natives) and an `exec-maven-plugin` entry for `mvn exec:java`.
- [ ] **JavaFX entry point** — `AppLauncher`/`FolderCacherApp` open a themed window; `Main` delegates to the launcher.
- [ ] **Settings UI** — `MainView` lists directories; `FolderEditor` edits `Dir`, `CachePercent`, `Threads` and `ExcludeDir` in place and saves through `ConfigStore`, refusing to overwrite an unreadable file.
- [ ] **Run view** — start/cancel buttons, palette-driven progress bar, status line and first-failure reporting.
- [ ] **Listener marshalling and throttling** — engine callbacks are posted with `Platform.runLater`, progress/failure posts are time-throttled, and a run generation drops late callbacks from cancelled runs.

## Pending Plan

### Caching run

- [ ] **Progress throttling in the engine** — `CacheRun` emits one snapshot per completed file; the UI drops most of them, but coalescing inside the engine would also spare non-UI listeners.
- [ ] **Per-folder scheduling** — directories are processed strictly sequentially; decide whether independent `Dir` entries should run concurrently with a shared thread budget.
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
- The progress bar is per-directory: it fills to 100% when a directory completes and restarts at 0% for the next one.
- `.idea/` tracking is inconsistent (`encodings.xml`/`misc.xml` committed, the rest ignored), so IDE metadata edits churn the working tree.
- Concurrent `ConfigStore.Save` calls target unique temp files, but there is no locking, so the last writer wins without warning.
