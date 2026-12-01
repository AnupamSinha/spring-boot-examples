#!/usr/bin/env bash
# Lists artifacts managed by one Spring Boot BOM but not by another.
# Usage: scripts/check-bom-pins.sh 4.1.0 4.2.0
set -euo pipefail
FROM=${1:?from version}
TO=${2:?to version}
base=https://repo1.maven.org/maven2/org/springframework/boot/spring-boot-dependencies
tmp=$(mktemp -d)
for v in "$FROM" "$TO"; do
  curl -sf "$base/$v/spring-boot-dependencies-$v.pom" \
    | tr -d '\n' \
    | grep -oE '<dependency> *<groupId>[^<]+</groupId> *<artifactId>[^<]+</artifactId>' \
    | sed -E 's#<dependency> *<groupId>([^<]+)</groupId> *<artifactId>([^<]+)</artifactId>#\1:\2#' \
    | sort -u > "$tmp/$v.txt"
done
echo "Managed in $FROM but not in $TO (declare a version yourself if you use them):"
comm -23 "$tmp/$FROM.txt" "$tmp/$TO.txt"
echo "(managed artifacts: $FROM=$(wc -l < "$tmp/$FROM.txt" | tr -d ' '), $TO=$(wc -l < "$tmp/$TO.txt" | tr -d ' '))"
