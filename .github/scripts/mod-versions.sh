#!/usr/bin/env bash
# Prints the Minecraft versions the mods are built for, from gradle.properties, one line per group of
# loaders built for the same versions: "<loaders><TAB><versions>". With the same versions for both,
# "Fabric and NeoForge<TAB>26.2, 26.3"; otherwise a line for Fabric (minecraftVersions) and one for
# NeoForge (neoforgeMinecraftVersions), when it has any. Nothing when there are no mods.
#
# Usage: mod-versions.sh [gradle.properties]
set -euo pipefail

properties="${1:-gradle.properties}"
list() {
    { sed -n "s/^$1=//p" "$properties" 2> /dev/null || true; } | sed 's/ //g; s/,/, /g'
}
fabric=$(list minecraftVersions)
neoforge=$(list neoforgeMinecraftVersions)

if [[ -z "$fabric" ]]; then
    exit 0
fi
if [[ "$fabric" == "$neoforge" ]]; then
    printf 'Fabric and NeoForge\t%s\n' "$fabric"
else
    printf 'Fabric\t%s\n' "$fabric"
    if [[ -n "$neoforge" ]]; then
        printf 'NeoForge\t%s\n' "$neoforge"
    fi
fi
