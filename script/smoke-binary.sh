#!/usr/bin/env bash
# Runs a yeesun binary on a small outdated project: script/smoke-binary.sh <binary>
# Needs the network: it asks Maven Central, Clojars and GitHub for versions.
set -euo pipefail

bin="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
dir="$(mktemp -d)"
trap 'rm -rf "${dir:?}"' EXIT
cd "$dir"

mkdir -p .github/workflows
# The native library can't be found, so jolt itself would run the task to build
# it. The binary must not: it runs on projects whose code isn't trusted.
cat > deps.edn <<'EDN'
{:deps {org.clojure/data.json {:mvn/version "2.5.0"} ; keep this comment
        io.github.jolt-lang/crypto {:git/tag "v0.5.0" :git/sha "0000000"}}
 :jolt/native [{:name "trap" :build trap :linux ["no-such.so"] :darwin ["no-such.dylib"]}]
 :tasks {trap "touch trapped"}}
EDN
cat > .github/workflows/ci.yml <<'YAML'
on: [push]
jobs:
  test:
    runs-on: ubuntu-latest
    steps:
      - uses: jlt-commons/setup-jolt@v1
        with:
          version: 0.8.20
YAML

"$bin" --version

# exits 1 when something is outdated
status=0
"$bin" --jolt --reporter=json > report.out || status=$?
[ "$status" -eq 1 ] || { echo "report: expected exit 1, got $status"; exit 1; }
python3 - <<'PY'
import json
deps = {d["name"]: d for d in json.loads(open("report.out").read().splitlines()[-1])}
for name in ("org.clojure/data.json", "io.github.jolt-lang/crypto", "jolt-lang/jolt"):
    assert deps[name]["latest-version"], name
released = deps["org.clojure/data.json"]["released-at"]
assert released and released.startswith("2023-12-"), released
PY

"$bin" --jolt --upgrade --force --reporter=json > upgrade.out || true
! grep -q 'version: 0.8.20' .github/workflows/ci.yml || { echo "the Jolt pin was not upgraded"; exit 1; }
! grep -q '"v0.5.0"' deps.edn || { echo "the git dep was not upgraded"; exit 1; }
grep -q '"2.5.0"} ; keep this comment' deps.edn || { echo "--jolt changed more than it should"; exit 1; }

[ ! -e trapped ] || { echo "the project's build task ran"; exit 1; }
echo "smoke test passed"
