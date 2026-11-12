# AGENTS.md

## Project overview

- `FolderCacher` — a desktop utility that streams (reads) files under configured directories so the **OS** populates its file cache. The app performs no caching itself; it only issues reads and lets the OS decide.
- State today: bare scaffold. One class, `src/main/java/org/foldercacher/Main.java`, prints hello-world lines to stdout. No UI, no config, no file reading.
- Planned shape (not implemented): AtlasUI (JavaFX) front end, multi-directory config stored in the user app-data dir, thread pool of file streamers.

## Main components

- `org.foldercacher.Main` — entry point only. Uses an implicit (package-private, no-arg) `static void main()` and `IO.println`.
- `pom.xml` — Maven build, `groupId org.foldercacher`, `artifactId FolderCacher`, `version 1.0-SNAPSHOT`, Java 26 source/target, UTF-8. **No `<dependencies>` block at all.**
- `opencode.json` — OpenCode permissions only: read/edit/`external_directory` allowed for `../AtlasUI/*`, shell allowed for `mvn *`. Not application config.
- `src/main/resources/` and `src/test/java/` exist but are empty.

## Conventions

- Language: Java 26 (`maven.compiler.source`/`target` = `26`). Requires a JDK 26 toolchain; older JDKs fail to build.
- Style: Allman braces, tab indentation, one public type per file, package under `org.foldercacher`.
- Prefer Java 25+ conveniences already in use: `IO.println` instead of `System.out.println`, implicit main classes where no `public` entry point is needed.
- Build/test (system Maven 3.9.9; no wrapper committed): `mvn -q compile`, `mvn test`, `mvn package`.
- Output goes to `target/` (gitignored).
- Branch: `master`. Small, focused commits.

## Gotchas

- `Main` has no `public` modifier and no `String[] args`; it and `IO` rely on Java 25+ features. Do not "fix" it to `public static void main(String[] args)` unless a tool requires the classic signature.
- `pom.xml` declares **no dependencies**: no JavaFX, no AtlasUI, no JSON library. Any UI/config work must add them first.
- AtlasUI lives in a sibling repository `../AtlasUI` (`com.atlasui:AtlasUI:0.1.0-SNAPSHOT`, JavaFX 21, Java 26). It is not on the classpath yet and is not a Maven dependency of this project.
- No `module-info.java`; the build is classpath-based.
- No Maven wrapper: `.mvn/` is an empty untracked directory, `mvnw`/`mvnw.cmd` do not exist. Use the system `mvn`.
- `.idea/` is only partially ignored: `.idea/.gitignore`, `encodings.xml`, `misc.xml` are tracked; `workspace.xml`, `modules.xml`, `compiler.xml`, `jarRepositories.xml`, `libraries/`, and (since this commit) `vcs.xml` are ignored.
- `target/` must never be committed; `.gitignore` also whitelists nested `src/**/target/` paths, so do not assume every `target` path is ignored.
- There are no tests and no CI configuration; `mvn test` succeeds vacuously.

See `ROADMAP.md` for planned work.
