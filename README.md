# yeesun

yeesun finds outdated dependencies in [Jolt](https://github.com/jolt-lang/jolt) projects and updates them in place. It's a standalone binary, so there is no JVM to install.

It began as a fork of [antq](https://github.com/clj-commons/antq), written by [Masashi Iizuka](https://github.com/liquidz) and now maintained by [clj-commons](https://clj-commons.org/). Most of the code here is still theirs. See [Credits](#credits).

If your project runs on the JVM, use antq. It covers Leiningen, Boot, shadow-cljs, Maven, Gradle and CircleCI, and yeesun reads none of those.

## What it reads

| Files | Project type | Pins |
|---|---|---|
| `deps.edn` | `clojure-cli` | Maven versions, git tags and shas |
| `bb.edn` | `babashka` | the same |
| `.github/workflows/*.yml`, `.github/actions/**/action.yml` | `github-action` | actions, tool versions, and the Jolt version |

The Jolt version is picked up from two places in a workflow, and both are reported as `jolt-lang/jolt`:

- the `version:` input of a `jlt-commons/setup-jolt` step
- an `env:` entry named `JOLT_VERSION` or `NAME_JOLT_VERSION`, at workflow, job or step level. The value can be a literal such as `0.8.24` or `v0.8.24`, or exactly `${{ inputs.X || '0.8.24' }}` or `${{ vars.X || '0.8.24' }}`

A `v` prefix is kept on upgrade. Matrix entries, `with:` inputs of other actions, `latest` and any other `${{ }}` expression are skipped.

## Install

You need Jolt to build it, and git, OpenSSL 3 and libyaml to run it.

```sh
git clone https://github.com/jlt-commons/yeesun
cd yeesun
jolt binary       # writes target/yeesun
```

Pushing a `v*` tag builds binaries for Linux (x86_64) and macOS (arm64) and attaches them to a [release](https://github.com/jlt-commons/yeesun/releases). The macOS one is unsigned, so clear its quarantine flag before the first run: `xattr -d com.apple.quarantine yeesun`.

Use the binary, rather than `jolt -M -m antq.core`, on any project you don't trust. When `jolt` starts in a project's directory it loads that project's `:jolt/native` libraries and can run the task that builds them. The binary does neither.

## Use

Run it from the root of a project:

```sh
yeesun                              # report what is outdated
yeesun --upgrade                    # ask about each update, then write it
yeesun --jolt --upgrade --force     # move the Jolt pin and tagged git deps, no questions
yeesun --jolt --reporter=json       # one JSON array on the last line of stdout
```

It exits with 1 when something is outdated and 0 when nothing is.

### Options for Jolt projects

**`--jolt`** limits what `--upgrade` may change to `jolt-lang/jolt` pins in workflows and git deps that have both `:git/tag` and `:git/sha`. Everything else is still reported and still counts towards the exit code, but it isn't touched. Without `--upgrade` the option changes nothing.

Some Jolt pins can be read but not rewritten in place: a quoted `uses:`, `with:` placed before `uses:`, a flow-style `env: {...}`, a quoted key, or a YAML float such as `0.10`. yeesun logs an error that names the file and leaves the pin in the outdated set.

**`--tag-bare-shas`** looks at git deps pinned by `:git/sha` alone and finds the tag on each commit. Add `--upgrade` to write `:git/tag` in front of the sha, which itself stays the same. The usual outdated check doesn't run. The last line of stdout is a JSON array:

```json
[{"name":"foo/bar","file":"deps.edn","sha":"abc1234","tag":"v1.0.0","result":"taggable"}]
```

| `result` | Meaning |
|---|---|
| `tagged` | the tag was written |
| `taggable` | a tag was found, not written |
| `no-tag` | no tag on that commit, or a short sha that matches more than one |
| `tags-unreadable` | `git ls-remote` failed, or the dep has no git url |

When several tags point at one commit, the highest version wins. The exit code is 1 if any entry is `tagged` or `taggable`.

### All options

| Option | Effect |
|---|---|
| `--upgrade` | Update versions, asking about each one |
| `--force` | With `--upgrade`, don't ask |
| `--jolt` | See above |
| `--tag-bare-shas` | See above |
| `--exclude=<name[@version]>` | Leave out a dependency, a version (`foo/bar@1.2.3`) or a range (`foo/bar@1.2.x`) |
| `--focus=<name[@version]>` | Check only this dependency. With a version, move to exactly that one. Wins over `--exclude` |
| `--skip=<project-type>` | Don't read one of the project types in the first table |
| `--directory=<dir>`, `-d` | Search another directory as well as the current one |
| `--exclude-cwd` | Don't search the current directory |
| `--file=<project-type>=<file>` | Read a file that has an unusual name or place |
| `--reporter=<name>` | `table` (default), `json`, `edn` or `format` |
| `--error-format=<template>` | Your own line per dependency, see below |
| `--cooldown=<days>d` | Only move to Maven versions released at least that long ago, for example `7d` |
| `--ignore-locals` | Ignore versions installed in `~/.m2` |
| `--no-changes` | Don't look up changelog and diff links, which is faster |
| `--changes-in-table` | Show those links in the table |
| `--no-progress`, `--no-color` | Plainer output. `NO_COLOR` works too |
| `--verbose` | Log more, including lookups that failed |
| `--version`, `--help` | |

`--exclude`, `--focus`, `--skip`, `--directory` and `--file` can be repeated. All but `--file` also take a list separated by colons, as in `--exclude=a/a:b/b`. Maven names always need both parts, so write `rewrite-clj/rewrite-clj`.

`--error-format` is a [Mustache](https://mustache.github.io/) template. This one makes GitHub Actions annotations:

```sh
yeesun --error-format="::error file={{file}}::{{message}}"
```

It can use `file`, `name`, `version`, `latest-version`, `latest-name`, `changes-url`, `released-at`, `latest-released-at`, `cooldown`, `cooldown-version`, `cooldown-released-at` and `message`.

A release date for `--cooldown` is the `Last-Modified` header of the version's POM. A version without one counts as too new, and a mirror may report the day it cached the file instead.

### Excluding in the file itself

Put `:antq/exclude` metadata on a dependency. The key kept its name, so files written for antq still work.

```clojure
{:deps {foo/bar ^:antq/exclude {:mvn/version "1.0.0"}             ; never check it
        foo/baz ^{:antq/exclude "1.2.x"} {:mvn/version "1.1.0"}   ; skip a range
        foo/qux ^{:antq/exclude ["2.0.0" "2.1.0-alpha*"]} {:mvn/version "1.9.0"}}}
```

### Timeouts

Each is in milliseconds and defaults to `ANTQ_DEFAULT_TIMEOUT`, which is 10000: `ANTQ_LS_REMOTE_TIMEOUT` for `git ls-remote`, `ANTQ_GITHUB_API_TIMEOUT`, `ANTQ_MAVEN_TIMEOUT` and `ANTQ_POM_TIMEOUT`.

### Limits

Maven repositories are read anonymously and over HTTPS only. `~/.m2/settings.xml` is ignored, so private repositories, mirrors and proxies set there don't work, and neither do S3 repositories. Transitive dependencies aren't checked.

## Who runs it

Two `ci-builds` repositories run yeesun in a daily sweep that opens pull requests across an organization. [jlt-commons/ci-builds](https://github.com/jlt-commons/ci-builds) covers this one and [jolt-lang/ci-builds](https://github.com/jolt-lang/ci-builds) covers Jolt's own libraries. Each pins a yeesun commit as `YEESUN_SHA` in `.github/workflows/bump.yml`.

They depend on the options `--jolt`, `--tag-bare-shas`, `--upgrade`, `--force`, `--focus`, `--exclude` and `--reporter=json`, on the keys of the JSON report, and on the exit codes. Treat a change to any of those as breaking.

## Development

```sh
jolt test      # needs the network
jolt binary    # builds target/yeesun
jolt smoke     # runs target/yeesun on a small outdated project
jolt lint      # needs clj-kondo and cljstyle
```

The namespaces are still called `antq.*`. That keeps the entry point the sweeps know, `antq.core`, and makes it easy to compare a file with the original.

What changed is in the [changelog](CHANGELOG.md).

## Credits

yeesun exists because of antq. [Masashi Iizuka (@liquidz)](https://github.com/liquidz) created it in 2020 and wrote most of the code that yeesun runs on: the version checks, the reporters, the upgraders, and [rewrite-indented](https://github.com/liquidz/rewrite-indented), the library that edits YAML without reformatting it. [Lee Read (@lread)](https://github.com/lread) and [Michiel Borkent (@borkdude)](https://github.com/borkdude) maintain antq today at clj-commons, and [many others](https://github.com/clj-commons/antq/graphs/contributors) have contributed. Thank you all.

yeesun split off from [antq commit `b9ba070`](https://github.com/clj-commons/antq/commit/b9ba070f60ab126279f35dd88e05d64bfa458f2c), and the full history up to there is in this repository, along with [antq's changelog](doc/antq-changelog.adoc). It has since dropped everything a Jolt project doesn't need, so its changes no longer fit upstream. Please report yeesun's bugs [here](https://github.com/jlt-commons/yeesun/issues) and not to antq.

The port to Jolt is by [Burin Choomnuan](https://github.com/burinc), who started it and added the Jolt pin and tag support. [Yogthos](https://github.com/yogthos) contributed the work that lets it run without a JVM, as a standalone binary.

## License

Copyright © 2020-2026 [Masashi Iizuka](https://scrapbox.io/uochan/uochan), additional contributions © 2026 Michiel Borkent and Lee Read.
Changes made in yeesun © 2026 the yeesun contributors.

yeesun is distributed under the same terms as antq. This program and the accompanying materials are made available under the terms of the [Eclipse Public License 2.0](LICENSE), which is available at http://www.eclipse.org/legal/epl-2.0.

This Source Code may also be made available under the following Secondary Licenses when the conditions for such availability set forth in the Eclipse Public License, v. 2.0 are satisfied: GNU General Public License as published by the Free Software Foundation, either version 2 of the License, or (at your option) any later version, with the GNU Classpath Exception which is available at https://www.gnu.org/software/classpath/license.html.
