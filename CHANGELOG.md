# Changelog

Generated automatically on every merge into main.

## 2.2.2 - 2026-12-17

### New

- The Fabric mod for Minecraft 26.4 (also runs on 26.4.1) (9b5e6e6)

### Fixed

- On NeoForge, a hit Manhunt* cancels (a bot's shield, invincible bots, the countdown in the ring, the end of the match) no longer leaves memory behind (6abc5cf)

### Updated

- Gradle 9.9.3 to 9.9.4 (56b46fb)
- paper-api 26.3.build.273 to 26.3.build.277 (17dd9fa)
- FastStats 0.33.0 to 0.33.1 (299292d)
- Loom 1.19.7 to 1.20.2 (a64d02d)
- ModDevGradle 2.0.150 to 2.0.151 (8099d5f)

**Paper:** 26.2-26.3 · **Fabric:** 26.2, 26.3, 26.4 · **NeoForge:** 26.2, 26.3 · **Java:** 25

**Full changelog since 2.2.1:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v2.2.1...v2.2.2

## 2.2.1 - 2026-12-09

### Fixed

- When another mod breaks while a bot's body is created (TaCZ Refabricated with PlayerAnimationLib), the creator is told which mod is at fault, and the bot no longer stays in the list without a body (e68a635)

### Updated

- ModDevGradle 2.0.148 to 2.0.150 (437bd52)
- Bump net.fabricmc.fabric-loom from 1.19.4 to 1.19.7 (dcebde3)
- paper-api 26.3.build.262 to 26.3.build.273 (26a092e)
- Bump gradle-wrapper from 9.9.2 to 9.9.3 (5284dca)

**Paper:** 26.2-26.3 · **Fabric and NeoForge:** 26.2, 26.3 · **Java:** 25

**Full changelog since 2.2.0:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v2.2.0...v2.2.1

## 2.2.0 - 2026-12-02

### New

- Anonymous statistics and error reports on FastStats also from the mods on your client (singleplayer and LAN), on by default; Options → Telemetry Data → FastStats turns them off (636adb7)
- The bots no longer know where the player is: their compass shows only the direction, and the position comes from what they and their team see (692db31)
- The bots hear what a sculk sensor would pick up from a player (steps, landing, blocks broken or placed...), farther when the player sprints and never a sneaking player's steps (22d6c3f)
- Entering the Nether or the End for the first time tells the bots where the player went, as the advancement does, even with the advancement messages off (ea0a7f4)
- CONTRIBUTING.md, ACCESSIBILITY.md and a pull request template (545ee0b)

### Changed

- The README explains ManhuntStar in plain words, without option names or code names; building it, the API and sending changes are in CONTRIBUTING.md (126fa56)
- Respawning near the target, bringing far bots back, silent deaths and the cave ambush go by where the bots' team last saw or heard the player, never by where the player really is (dd33df0)
- Add Contributor Covenant Code of Conduct (81fa655)

### Fixed

- The language goes to FastStats as plugin_language, since language is one of FastStats' own fields and can't be a data source (3f1f65f)
- Nothing is sent on FastStats' first run on a server or computer, also when another plugin or mod set FastStats up first (f3baaf4)

### Updated

- Bump gradle-wrapper from 9.9.1 to 9.9.2 (64bd303)
- Bump io.papermc.paper:paper-api (c464957)
- FastStats 0.33.0, with its new context builders on Paper, Fabric and NeoForge (2b92ab2)

**Paper:** 26.2-26.3 · **Fabric and NeoForge:** 26.2, 26.3 · **Java:** 25

**Full changelog since 2.1.1:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v2.1.1...v2.2.0

## 2.1.1 - 2026-11-25

### New

- The menu asks for names in a dialog text box instead of the chat (203195d)
- The match ends: victory when the Ender Dragon dies, defeat by manhunt.defeat, titles, the bots' party or gloom and a summary in the chat (cb8c6db)

### Fixed

- The mods' menu keeps the cursor where it was when a click opens the next screen (8754394)
- A player who walks off on top of their tower is followed up there, instead of the bot climbing down (af4db3f)
- The bots' melee reach follows the player's rule, and a player running at a bot is no longer hit before they can see it in reach (b7a22d1)
- A bot's shield blocks only once raised for a moment, and an axe takes it down, as a player's (5ad762a)

### Updated

- Bump io.papermc.paper:paper-api (f57baf1)
- Bump gradle-wrapper from 9.8.2 to 9.9.1 (3bd4c4c)
- Bump org.sonarqube from 7.5.0.8588 to 7.6.0.18749 (3c444e1)

**Paper:** 26.2-26.3 · **Fabric and NeoForge:** 26.2, 26.3 · **Java:** 25

**Full changelog since 2.1.0:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v2.1.0...v2.1.1

## 2.1.0 - 2026-11-14

### New

- Anonymous statistics on FastStats instead of bStats, now also on the Fabric and NeoForge dedicated servers (faststats.statistics: false turns them off; they start off where bStats was off for every plugin) (2e0019a)
- Error reports on FastStats, only ManhuntStar's own errors and without IP addresses or user names (faststats.error-reports: false turns them off) (f8e3655)
- Updating ManhuntStar keeps your config.yml values and the texts you edited in lang/, adds what's new and keeps a copy of the old file in old/ (6535eeb)

### Changed

- The Fabric and NeoForge mods also run in singleplayer and LAN worlds (install them on your client); players still join with a vanilla client (9a2cfd5)

### Fixed

- A config.yml, language file or bots.yml with a YAML error is never rewritten, so your values and saved bots aren't lost (d542c54)
- Upgrading from 1.5, a config.yml that can't be migrated keeps its values, and respawn: nao keeps respawn off (468e730)
- On Minecraft 26.3, a bot's horse or boat paused right after being hit no longer stays invulnerable after the hunt resumes (d451448)

**Paper:** 26.2-26.3 · **Fabric and NeoForge:** 26.2, 26.3 · **Java:** 25

**Full changelog since 2.0.0:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v2.0.0...v2.1.0

## 2.0.0 - 2026-11-09

### New

- SonarQube Cloud analysis in the Build workflow (183f193)
- Fabric and NeoForge mods for Minecraft 26.2 and 26.3, server side only (players join with a vanilla client) (3b3337b)
- Releases carry the Fabric and NeoForge mods, also on Modrinth and CurseForge (5142b91)

### Changed

- The bots' AI and the hunt rules moved to a core shared by the plugin and the mods (the plugin plays the same) (5cb47d8)
- Modrinth versions also list Minecraft's patch releases (26.2.1 and the like) (15a6479)
- README with a CurseForge button, and the Discord invite that doesn't expire (f5cba75)
- Shorter release notes, with the Minecraft versions of the mods (d95cee5)
- CodeRabbit also reviews pull requests into dev, leaving out files that don't need a review (1ca4f44)
- Worlds that unload or close leave Manhunt*'s world cache, so they aren't kept in memory (30f4e57)

**Paper:** 26.2-26.3 · **Fabric and NeoForge:** 26.2, 26.3 · **Java:** 25

**Full changelog since 1.6.1:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v1.6.1...v2.0.0

## 1.6.1 - 2026-11-05

### New

- SECURITY.md (6bf5a28)
- Modrinth, Hangar and Discord buttons in the README (20fd3de)

### Changed

- Update Discord role ID in release workflow (51214c0)
- Revise security reporting instructions (183769c)
- "Create SECURITY.md" listed as New in the release notes (06f4485)
- Release notes accept Add:, Change:, Update: and Remove: too (5a1a5c5)
- /manhunt create takes skin and at right after the name or the amount (53cddc3)
- Code comments in English in the files changed by these fixes and in the tests (aec10fc)
- Test failure messages in English (422524f)

### Updated

- Bump the actions group across 1 directory with 3 updates (b1e3afd)

### Removed

- Portuguese values and old option names in commands (33455a5)

**Paper:** 26.2-26.3 · **Java:** 25

**Full changelog since 1.6.0:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v1.6.0...v1.6.1

## 1.6.0 - 2026-11-03

### New

- One jar for Paper 26.2 and 26.3 (17e7580)
- Discord notification for dev builds (1ce8986)
- Plugin icon in the README (65762f6)
- Discord announcement for every release (b0cd90f)
- Issue forms for bug reports and feature requests (3336297)
- Repository labels as code (a9c71cd)
- Update check that tells admins when a new version is out (38f0068)
- Anonymous statistics on bStats (4d8b0c1)
- Releases published on Modrinth and Hangar (41f4bcb)
- Release notes overrides for older commits (9f5fac7)

### Changed

- Clarify Paper server version in README (ddd6de4)
- Revise README formatting and enhance clarity (18bb77d)
- README: one jar for 26.2 and 26.3, supported versions and Discord notifications (b1771f9)
- README focused on using the plugin (c33c7c6)
- Discord build notifications as a Components V2 card with a role mention (938db4c)
- Release notes grouped into New, Changed, Updated and Removed (e9d72a8)
- bStats plugin ID 35100 (3c9e420)
- Release notes keep the case of names such as bStats (30b496e)

### Updated

- GitHub Actions on Node 24 (upload-artifact v7), kept up to date by Dependabot (124409d)

**Paper:** 26.2-26.3 · **Java:** 25

**Full changelog since 1.5.5:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v1.5.5...v1.6.0

## 1.5.5 - 2026-10-31

### Changes

- Release faz os pushes com o RELEASE_TOKEN (499ba0b)
- Add GNU General Public License v3 to LICENSE.md (e2331fb)
- Sistema de idiomas, config e README em inglês (de303c2)
- Build workflow and GitHub files in English (0fc1c03)

**Paper:** 26.3 · **Java:** 25

**Full changelog since 1.5.4:** https://github.com/KAIKOAUGUSTIN/ManhuntStar/compare/v1.5.4...v1.5.5

## 1.5.4 - 2026-10-31

### Changes

- Paper 26.3 support (a807b94)
- Automatic release on every merge into main (c340437)

### Dependencies

- Bump io.papermc.paper:paper-api (3a31a3f)
- Bump gradle-wrapper from 9.8.0 to 9.8.2 (3af64c4)
- Bump org.junit:junit-bom (fa6ee77)

**Paper:** 26.3 · **Java:** 25
