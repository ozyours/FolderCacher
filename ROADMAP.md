# FolderCacher — Roadmap

This file tracks the project plan. Committed Plan = discussed and committed (done).
Pending Plan = missing, not yet discussed.

## Committed Plan

- [x] **Project scaffolding** — Maven Java 26 skeleton (`pom.xml`, `org.foldercacher.Main` hello-world), `.gitignore`, IntelliJ metadata, and `opencode.json` permissions for `../AtlasUI` and `mvn` (`cae3e51`)

## Pending Plan

### Application shell (AtlasUI)

- [ ] **AtlasUI dependency** — `pom.xml` has no `<dependencies>` block; add `com.atlasui:AtlasUI:0.1.0-SNAPSHOT` plus the JavaFX 21 base/controls/graphics artifacts and platform natives.
- [ ] **JavaFX entry point** — replace the stdout `Main` loop with an `Application` subclass that loads the AtlasUI-themed main window; no `javafx.*` import exists today.
- [ ] **Settings UI** — no UI code exists; needs per-directory rows for `CachePercent`, `Threads`, and an `ExcludeDir` editor, writing back to the config file.
- [ ] **Run view** — surface per-directory progress (files scanned, bytes streamed, active threads) and a cancel control during a caching run.

### Configuration

- [ ] **Config model** — no classes for the array-of-objects schema (`Dir`, `CachePercent`, `Threads`, `ExcludeDir`); add model types and JSON (de)serialization.
- [ ] **Config location** — nothing resolves a user app-data path; decide per-OS location (e.g. `%LOCALAPPDATA%\FolderCacher\config.json`) and create it on first run.
- [ ] **Config validation** — undefined behavior for `CachePercent` outside `0..100`, non-existent `Dir`, relative paths, and `ExcludeDir` entries outside their parent `Dir`.
- [ ] **`Threads: 0` semantics** — the schema shows `0` in one entry but nothing defines it; document as "use `Runtime.getRuntime().availableProcessors()`" and enforce a sane upper bound.

### Caching run

- [ ] **Directory enumeration** — no file-walking code exists; list files under each `Dir`, skipping any path under `ExcludeDir` (prefix/`startsWith` matching on normalized absolute paths).
- [ ] **Worker pool** — no `ExecutorService` usage; size the pool from `Threads` and queue discovered files to it.
- [ ] **Streaming reader** — no stream code; open each file with `InputStream`/`FileChannel` and read in fixed-size buffers, never `Files.readAllBytes`.
- [ ] **Percent cap** — `CachePercent` is unimplemented; read only `totalSize * CachePercent / 100` bytes per file and document whether the cap is per file or per directory.
- [ ] **Buffer sizing and read-ahead** — pick a buffer large enough to defeat OS read-ahead heuristics (e.g. 1–4 MiB), and note that tiny reads defeat the purpose.
- [ ] **Run lifecycle** — no error handling for locked, deleted, or permission-denied files encountered mid-run; collect and report per-file failures instead of aborting.
- [ ] **Cancellation** — no way to stop a run in progress; needs a cooperative cancellation flag checked between buffers.

### Engineering hygiene

- [ ] **Tests** — `src/test/java` is empty and there is no test dependency; add JUnit 5 and unit tests for exclusion matching, percent math, and config round-tripping.
- [ ] **Maven wrapper** — `.mvn/` is empty and `mvnw`/`mvnw.cmd` are absent; commit the wrapper so builds do not depend on a local Maven install.
- [ ] **Packaging** — no `jpackage`/`javafx-maven-plugin` configuration and no `module-info.java`; define how natives and the app image are produced.
- [ ] **CI** — no workflow files; add a build job running `mvn verify`.

### Known issues

- `Main` relies on the implicit no-arg main and `IO.println` (Java 25+); any tooling expecting the classic `public static void main(String[] args)` signature will not find an entry point.
- `.idea/` tracking is inconsistent (`encodings.xml`/`misc.xml` committed, the rest ignored), so IDE metadata edits churn the working tree.
- No JSON or I/O library is declared, so config persistence and streaming must not assume any third-party helper is on the classpath.
