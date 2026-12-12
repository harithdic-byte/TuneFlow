#!/usr/bin/env bash
# Looks up the newest Yarn build and Fabric API build for Minecraft 1.21.11 and writes them into gradle.properties.
# Needs internet access to meta.fabricmc.net and maven.fabricmc.net.
set -euo pipefail
cd "$(dirname "$0")/.."
MC=$(grep '^minecraft_version=' gradle.properties | cut -d= -f2)

YARN=$(curl -fsS "https://meta.fabricmc.net/v2/versions/yarn/${MC}" | python3 -c 'import sys,json; d=json.load(sys.stdin); print(d[0]["version"])')
FAPI=$(curl -fsS "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml" \
  | grep -o "<version>[^<]*+${MC}</version>" | sed 's/<[^>]*>//g' | sort -V | tail -n1)

[ -n "$YARN" ] && [ -n "$FAPI" ] || { echo "Could not resolve versions (yarn='$YARN', fabric-api='$FAPI')"; exit 1; }
sed -i "s|^yarn_mappings=.*|yarn_mappings=${YARN}|; s|^fabric_version=.*|fabric_version=${FAPI}|" gradle.properties
echo "yarn_mappings=${YARN}"
echo "fabric_version=${FAPI}"
