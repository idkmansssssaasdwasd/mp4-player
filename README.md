# CustomDisc

Paper plugin for **Minecraft / Paper 26.3** (Java 25): YouTube custom music discs, positional jukebox audio,
and a craftable iPod-style MP3 player with a GUI, private playback, a now-playing HUD and a generated resource pack.

> **Status: written against the Paper 26.3 API but not compiled or run by its author.**
> The JDK-only parts (pack builder, PNG writer, URL parser, process runner) were compiled and tested.
> The Paper-dependent classes get their first real compile on your first GitHub Actions run. If CI reports a
> compile error, it will point at the exact line; see "Most likely places to need a tweak" at the end.

## Features

| Feature | How it works |
|---|---|
| `/customdisc create <link>` | Reads the video title with yt-dlp, downloads audio, converts to mono OGG with FFmpeg, gives you a disc named after the video |
| Jukebox playback | Right-click a jukebox holding a custom disc. Audio is positional (volume encodes range), players walking in later hear it too |
| MP3 Player | Craft it, hold it, right-click. GUI: Paste link, Play, Stop, Repeat. Audio is private to the player |
| Async + cache | Downloads run on a worker pool; finished songs are cached in `plugins/CustomDisc/cache`, duplicates are de-duplicated |
| HUD | Action-bar "now playing" with colour fade-in / hold / fade-out |
| Resource pack | Pixel-art textures + item models are generated in code; each song gets its own tiny sound pack, served by a built-in web server |

### Recipes
- **MP3 Player**: `I G I / I N I / I R I`: I = iron ingot, G = glass pane, N = note block, R = redstone
- **Blank Disc** (x2): `_ I _ / I C I / _ I _`: I = iron ingot, C = coal

### Commands and permissions
| Command | Permission (default) |
|---|---|
| `/customdisc create <youtube-link>` | `customdisc.create` (op) |
| `/customdisc give <mp3\|blank> [player]` | `customdisc.give` (op) |
| `/customdisc list`, `status`, `clearcache`, `reload` | `customdisc.admin` (op) |
| Use MP3 player / jukebox discs | `customdisc.mp3` (everyone) |
| Paste links into the MP3 player | `customdisc.mp3.download` (everyone) |
| Skip cooldown and blank-disc requirement | `customdisc.bypass` (op) |

## 1. GitHub setup

1. Create an empty repository on github.com (e.g. `CustomDisc`).
2. In this folder:
   ```bash
   git init
   git add .
   git commit -m "Initial CustomDisc plugin"
   git branch -M main
   git remote add origin https://github.com/<you>/CustomDisc.git
   git push -u origin main
   ```
3. Open the repo's **Actions** tab. The *Build CustomDisc* workflow runs on every push.
   When it is green, open the run and download the **CustomDisc-plugin** artifact (the JAR)
   and **CustomDisc-resource-pack** (the base pack, optional, the plugin serves its own copy).
4. For a release page with the JAR attached: `git tag v1.0.0 && git push origin v1.0.0`.

The workflow uses JDK 25 (Temurin) and Gradle 9.1.0, so no Gradle wrapper is required.
To build locally you need JDK 25 and Gradle 9.1+: `gradle build` (JAR in `build/libs/`).

## 2. Server installation

### Requirements
- Paper **26.3**, Java **25**
- **yt-dlp** and **FFmpeg (with libvorbis)** installed on the machine running the server
- One **open TCP port** (default 8765) reachable by your players, for the resource-pack web server

### Install the tools
- **Linux:**
  ```bash
  sudo apt install ffmpeg
  sudo curl -L https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp_linux -o /usr/local/bin/yt-dlp
  sudo chmod a+rx /usr/local/bin/yt-dlp
  ```
  Keep yt-dlp updated (`yt-dlp -U`): YouTube changes break old versions regularly.
  Recent yt-dlp versions may also want a JavaScript runtime such as Deno for YouTube; check yt-dlp's own docs if downloads fail.
- **Windows:** `winget install yt-dlp.yt-dlp Gyan.FFmpeg`, or put both `.exe` files somewhere and set absolute paths in `config.yml`.
- **Docker / hosting panels:** the tools must exist *inside* the container, and the port must be published. Many shared Minecraft hosts do not allow this.

### Install the plugin
1. Put `CustomDisc-1.0.0.jar` in `plugins/` and start the server once.
2. Open `plugins/CustomDisc/config.yml` and set
   `resource-pack.public-url: "http://<your-public-ip-or-domain>:8765"` (no trailing slash).
3. Open/forward TCP 8765 on your firewall/router.
4. `/customdisc reload`, then `/customdisc status`. It should show yt-dlp, ffmpeg, **libvorbis: yes** and the pack URL.

## 3. Testing checklist

- [ ] Server starts, console shows "Resource-pack server listening" and no yt-dlp/ffmpeg warnings
- [ ] `/customdisc status` shows tool versions, libvorbis yes
- [ ] Joining shows the resource-pack prompt; after accepting, no errors
- [ ] `/customdisc give mp3` and `give blank` give items with custom textures
- [ ] Crafting the MP3 Player and Blank Disc works; recipes appear in the recipe book
- [ ] `/customdisc create https://youtu.be/<id>` shows progress messages, then a disc named after the video title
- [ ] Running the same command again is instant (cache hit, no cooldown)
- [ ] A too-long video, a live stream and a non-YouTube link are refused with a clear message
- [ ] Right-click a jukebox with the disc: a pack prompt appears the first time, then audio plays from the jukebox
- [ ] Audio gets quieter as you walk away; a second player walking up later also hears it
- [ ] Right-click the jukebox again: audio stops and the disc pops out; breaking the jukebox also stops audio
- [ ] Custom disc is not accepted by crafting (9 discs must NOT craft Music Disc 5)
- [ ] Hold the MP3 Player, right-click: GUI opens; Paste link, then paste a link in chat: loads and plays privately
- [ ] Other players do not hear the MP3 music; Stop button and Repeat toggle work
- [ ] HUD fades in, holds, fades out
- [ ] Relog: MP3 keeps its loaded song; discs still work; pack prompt returns once
- [ ] Restart the server: cached songs still play without re-downloading
- [ ] `config.yml` bad values or a missing yt-dlp produce friendly in-game errors, not stack traces

## Technical limitations (please read)

1. **Minecraft cannot stream audio.** Clients only play sounds from loaded resource packs. So every song is downloaded
   on the server, converted, packaged into a small resource pack, and **sent to each player who needs it**. Each new
   pack makes that client briefly reload resources (a short freeze/flash). This is unavoidable without a client mod.
2. **You must host the packs.** The plugin runs its own HTTP server; the port must be publicly reachable and
   `public-url` must be correct. Without it, textures and audio are disabled.
3. **Players must accept resource packs.** Declining means no textures and no audio.
4. **No seeking.** Minecraft sounds always start from the beginning, so a player who walks into range later hears the song from the start, not from the current position.
5. **Mono audio.** Positional attenuation only works on mono sounds, so everything is converted to mono OGG.
6. **Custom discs are plugin-driven.** Vanilla jukeboxes can only play songs registered by datapack at startup, so the disc sits in a
   real jukebox block but the plugin plays the sound. Consequently there is no vanilla comparator output, and playback does not
   resume after a server restart (re-insert the disc).
7. **HUD** uses the action bar with colour fading (chat colours have no alpha channel), not a custom shader/overlay.
8. **Items use vanilla base items with custom item models** (disc fragment / amethyst shard); a guard blocks them from being used in unrelated recipes.
9. **yt-dlp reliability.** YouTube changes frequently and may demand cookies/login on datacenter IPs
   (`tools.yt-dlp-extra-args` accepts e.g. `["--cookies", "/path/cookies.txt"]`). Keep yt-dlp updated.
10. **pack_format.** `resource-pack.pack-format` defaults to 75; a wrong value only shows a harmless warning. Adjust if you like.
11. **Legal.** Downloading YouTube audio can violate YouTube's Terms of Service and copyright law depending on use. Use it for content you have the right to use.
12. **Tool trust.** yt-dlp/ffmpeg are invoked without a shell, only with a validated 11-character video id, but they are still external programs running with the server's permissions.

## Most likely places to need a tweak (not compiled against Paper 26.3)

- `Jukebox#setRecord` with a non-playable item (`JukeboxListener.insert`): the stored-disc approach relies on it holding the item without starting vanilla playback.
- `Player#addResourcePack(UUID, String, byte[], String, boolean)` and `PlayerResourcePackStatusEvent#getID()` (`PackDelivery`).
- `ItemMeta#setItemModel`, `setMaxStackSize`, `setHideTooltip`, `itemName` (`Items`, `Mp3Gui`).
- Dependency pin in `build.gradle.kts`: `paper-api:26.3.build.258-stable`; bump to a newer 26.3 build if it is unavailable.
