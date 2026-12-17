#!/usr/bin/env bash
# Announces a release on Discord as a Components V2 card: the version, its release notes, a way to
# download each jar, a button to the release page and a role mention at the bottom.
#
# The downloads are the jars on the GitHub release. Through a webhook made by the Discord bot (its
# /webhook create), they are a menu: choosing a jar, the bot answers only to whoever chose, with a
# button that downloads it. Discord only lets a bot's webhooks have menus, so through any other webhook
# (or when Discord refuses the menu) they are a button per jar.
#
# Usage: discord-release.sh <version> <release notes .md> <jar>...
# Environment:
#   DISCORD_WEBHOOK_URL  the channel's webhook; nothing is sent when it's empty
#   DISCORD_ROLE_ID      role mentioned at the bottom of the card (optional)
#   GITHUB_*             set by GitHub Actions (repository)
set -euo pipefail

source "$(dirname "$0")/discord-lib.sh"

if [[ -z "${DISCORD_WEBHOOK_URL:-}" ]]; then
    echo "DISCORD_WEBHOOK_URL is not set; skipping the Discord announcement."
    exit 0
fi

version="$1"
notes="$2"
shift 2
server="${GITHUB_SERVER_URL:-https://github.com}"
repo="${GITHUB_REPOSITORY:?}"
role="${DISCORD_ROLE_ID:-}"
# where the release's jars are downloaded from; the bot's menu takes it in its custom ID
base="$server/$repo/releases/download/v$version/"
paper=$(bash "$(dirname "$0")/paper-versions.sh")

# The jars, Paper first, then each loader by Minecraft version: "order<TAB>minecraft<TAB>loader<TAB>file"
jars=$(
    for jar in "$@"; do
        name=$(basename "$jar")
        case "$name" in
            "ManhuntStar-$version.jar") printf '0\t%s\tPaper\t%s\n' "$paper" "$name" ;;
            "ManhuntStar-fabric-$version+"*.jar) mc="${name#"ManhuntStar-fabric-$version+"}"; printf '1\t%s\tFabric\t%s\n' "${mc%.jar}" "$name" ;;
            "ManhuntStar-neoforge-$version+"*.jar) mc="${name#"ManhuntStar-neoforge-$version+"}"; printf '2\t%s\tNeoForge\t%s\n' "${mc%.jar}" "$name" ;;
            *) printf '3\t\t\t%s\n' "$name" ;;
        esac
    done | sort -t $'\t' -k1,1n -k2,2V | jq -Rn '[inputs | split("\t") | {minecraft: .[1], loader: .[2], file: .[3]}]'
)

# The card; $1 = how the jars are downloaded: "menu" or "buttons"
card() {
    jq -n \
        --arg downloads "$1" \
        --argjson jars "$jars" \
        --arg base "$base" \
        --rawfile notes "$notes" \
        --arg version "$version" \
        --arg release_url "$server/$repo/releases/tag/v$version" \
        --arg repo "$repo" \
        --arg role "$role" \
        --argjson now "$(date +%s)" \
        '
        # a message holds up to 4000 characters of text in total
        ($notes | gsub("\\s+$"; "") | if length > 3000 then .[0:3000] + "\n..." else . end) as $body
        | ($jars | map(. + {
            label: (if .loader == "" then .file else "\(.loader) · Minecraft \(.minecraft)" end),
            short: (if .loader == "" then .file else "\(.loader) \(.minecraft)" end)
          })) as $jars
        | (if $jars == [] then []
           elif $downloads == "menu" then
             [{ type: 1, components: [{
                 type: 3,
                 custom_id: "download:\($base)",
                 placeholder: "Download a jar…",
                 options: ($jars | map({ label: .label[0:100], value: .file, description: .file[0:100] }))
             }] }]
           else
             [range(0; $jars | length; 5) as $i | { type: 1, components: ($jars[$i:$i + 5] | map(
                 { type: 2, style: 5, label: .short[0:80], url: ($base + (.file | @uri)) }
             )) }]
           end) as $download_rows
        | (
            [
              { type: 10, content: "## 🚀 ManhuntStar \($version)" },
              { type: 10, content: $body }
            ]
            + $download_rows
            + [
              { type: 1, components: [{ type: 2, style: 5, label: "View release", url: $release_url }] },
              { type: 14, divider: true, spacing: 1 },
              { type: 10, content: "-# \(if $role != "" then "<@&\($role)> · " else "" end)\($repo) · <t:\($now):f>" }
            ]
          ) as $inner
        | {
            flags: 32768,
            components: [{ type: 17, accent_color: 15844367, components: $inner }],
            allowed_mentions: (if $role != "" then { roles: [$role] } else { parse: [] } end)
          }
        '
}

# The menu needs a webhook made by a bot (its application_id is set), a custom ID of up to 100
# characters and up to 25 jars
downloads="buttons"
owner=$(curl -sS --retry 3 "$DISCORD_WEBHOOK_URL" 2> /dev/null | jq -r '.application_id // empty' 2> /dev/null || true)
custom_id="download:$base"
if [[ -n "$owner" ]] && (( ${#custom_id} <= 100 )) && (( $(jq length <<< "$jars") <= 25 )); then
    downloads="menu"
fi

if [[ "$downloads" == "menu" ]]; then
    card menu > "$discord_tmp/discord.json"
    code=$(discord_post "$discord_tmp/discord.json")
    if [[ "$code" == 2* ]]; then
        echo "Discord announcement sent (with the download menu)."
        exit 0
    fi
    echo "Discord refused the card with the download menu (HTTP $code): $(discord_response)"
    echo "Sending it with a button per jar."
fi

card buttons > "$discord_tmp/discord.json"
code=$(discord_post "$discord_tmp/discord.json")
if [[ "$code" != 2* ]]; then
    echo "::warning::Could not send the Discord announcement (HTTP $code): $(discord_response)"
    exit 0
fi
echo "Discord announcement sent (with a button per jar)."
