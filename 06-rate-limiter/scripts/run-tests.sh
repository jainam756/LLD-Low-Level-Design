#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p out/test
find src/main/java src/test/java -name '*.java' | sort > out/all-sources.txt
javac --release 17 -d out/test @out/all-sources.txt
java -ea -cp out/test com.lld.ratelimiter.RateLimiterTests
