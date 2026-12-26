# Changelog

Changes made in Yeesun since it split off from [antq](https://github.com/clj-commons/antq). For what came before, see [antq's changelog](doc/antq-changelog.adoc).

## Unreleased

### Added

- Releases have a macOS (arm64) binary next to the Linux one.

## 0.1.0 (2026-12-26)

### Breaking

- Yeesun runs on Jolt only. It no longer runs on the JVM or babashka, so `clojure -M -m antq.core` with Yeesun as a git dep stops working. Use the binary.
- Only `deps.edn`, `bb.edn` and GitHub Actions files are read. Support for Leiningen, Boot, shadow-cljs, Maven, Gradle, CircleCI and Clojure CLI tools is gone, and so are `--check-gradle` and `--check-clojure-tools`.
- Removed `--transitive`, `--download`, the `clojure -T` and `-X` entry points, the Leiningen plugin and the `antq.api` namespace.
- Credentials in `:mvn/repos` and `s3p://` repository URLs are no longer handled. On Jolt, versions were already read without them.
- `--version` prints `yeesun` instead of `antq`, and requests to Maven repositories use `yeesun/<version> jolt/<version>` as the user agent.
- `deps.edn` at the root is now the Jolt project. The one in `jolt/` is gone.

The JSON and EDN reports keep every key they had.

### Added

- Detect the literal `version:` input of `jlt-commons/setup-jolt` steps as `jolt-lang/jolt`, and upgrade it in place.
- Detect `JOLT_VERSION`-style workflow `env:` pins (a literal, or `${{ inputs.X || '0.8.24' }}` / `${{ vars.X || '0.8.24' }}`) as `jolt-lang/jolt`, and upgrade them in place.
- `--jolt`: with `--upgrade`, change only `jolt-lang/jolt` pins and tag-pinned git deps in `deps.edn` and `bb.edn`, and report everything else without changing it. A Jolt pin that can't be rewritten in place is logged as an error and stays in the outdated set.
- `--tag-bare-shas`: find the tag on the commit of each git dep pinned by `:git/sha` alone, and with `--upgrade` write `:git/tag` in front of the sha without changing it. It prints a JSON line of results and exits 1 when a tag was found.
- A standalone binary built with Jolt. Maven versions and POMs are read with Jolt's own downloader, which waits and retries when a repository answers 429.

### Fixed

- Upgrading a GitHub Actions workflow no longer drops lines that dedent only part way after a deeper line, such as the body of an `if ...; then` whose condition spans a `\` continuation in a `run:` script, and it keeps trailing whitespace on lines it doesn't change. The YAML parser (rewrite-indented 0.2.44) loses those lines, so the result is now written back onto the original text.
