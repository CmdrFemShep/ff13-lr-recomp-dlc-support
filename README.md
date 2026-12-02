# Lightning Returns: Final Fantasy XIII for Android
## DLC garb support and companion CT controls

This is [CmdrFemShep's fork](https://github.com/CmdrFemShep/ff13-lr-recomp-dlc-support) of [Lazaer-YZY's Android port](https://github.com/Lazaer-YZY/ff13-lr-recomp). The original project provides the native arm64 port, ReXGlue integration, renderer, Android app and live second-screen companion. This fork adds a companion cheat panel and compatibility fixes for nine documented DLC outfit packages.

These additions were developed with assistance from **ChatGPT Astra**. The original port and the projects it builds on remain credited below.

> [!IMPORTANT]
> **Source release `v0.1.0-ct-dlc`:** Built from the owner's supported ISO and checked on an **AYN Thor on 2 December 2026**. The final private APK rendered a readable title from empty shader caches using its automatic startup mode, and the CT native controls were ready with switches off. The owner also confirmed DLC garb models in source-built tests. See [validation status](#validation-status) for the exact checks and remaining gameplay limits.
>
> This is a **source-builder download**: supply your own supported ISO and optional DLC to build your private APK. No game or DLC files are included. APK links in the inherited documentation lead to **upstream releases**, which do not include this fork's new CT/DLC features.

<p align="center"><img src="docs/images/source-build-dlc-thor.png" width="820" alt="Cosmocrator DLC garb rendered in Customize Schemata on the intermediate source-built APK running on the AYN Thor"></p>
<p align="center"><em><strong>Source-built DLC appearance check, 2 December 2026.</strong> Cosmocrator renders in Customize Schemata on the intermediate source-built Thor test installation. The owner also confirmed the DLC garb models during this check.</em></p>

## What this fork adds

### Companion CT menu

A touch-only **CT** button in the companion display's bottom-right corner opens the cheat panel. It keeps gamepad focus on the game screen. Enable the companion through **CTRL → Second screen**, then tap **CT** to open or close the panel.

| Control | Behavior |
|---|---|
| Infinite Health | Uses the original battle HP control. A hit exceeding maximum HP can still knock Lightning out. |
| Fast Kill | Sets validated, living enemy actors to 1 HP; normal attacks and defeat handling still apply. |
| Infinite ATB | Enables the player ATB flag and restores its previous bit when disabled. |
| Infinite Gil | Tops up the loaded party's balance to 999,999,999. Disabling it stops further top-ups. |
| Infinite EP | Uses the original control that holds EP at its maximum. |
| Freeze Timer | Exposes the original world-clock control. An advancing day-clock test remains pending. |
| Set Selected Item Quantity | Changes one highlighted, owned inventory record: up to 99 for a stack, or 1 for an individual record. It does not create new items. |

All six switches default off on a fresh installation; requested settings are remembered. Item changes are queued once and revalidated on the game thread. Gil and item changes can persist in saves; turning a switch off does not undo an already saved change.

See [CT controls, implementation and validation limits](docs/companion-ct.md) for the selection workflow and exact behavior.

<p align="center"><img src="docs/images/companion-ct-thor-owner.png" width="500" alt="Earlier modified Lightning Returns build on the AYN Thor, showing the bottom-screen cheat menu and the CT button at the bottom right"></p>
<p align="center"><em>Tap CT at the bottom right of the companion screen to open this menu. This owner photo shows the earlier modified Thor build. The source-built CT interface has separate checks recorded below.</em></p>

### USA DLC garb compatibility

Some inspected outfit packages use `_e` archive names where the supported USA executable requests `_u` names. The startup helper creates **only missing, byte-identical `_u` aliases** from matching `_e` files. Existing USA files and the original package data are preserved.

The [source-build workflow](docs/build-with-owned-dlc.md) accepts your own supported ISO and optional original DLC containers. It verifies and extracts the selected packages, bundles them only into your locally built APK, and installs that private bundle at runtime. The Android app does not have a raw Xbox DLC file picker. The importer preserves original package metadata; it does not create new licenses. Japanese voice data is separate from the outfit fix.

- [Required base, exact nine packages and setup](docs/dlc-usa-garbs.md)
- [Package versions, filenames, sizes and SHA256 metadata](docs/dlc-usa-garbs-manifest.json)

Game dumps, DLC packages, keys, ownership records and saves are not supplied here.

### First-start shader preparation

The quickstart derives a private shader seed from your own disc and decompressed executable. No existing APK or another player's cache is required. On a launch that installs a new seed, or whose recorded pipeline descriptions are missing or contain only a header (12 bytes or fewer), the app selects **synchronous shader compilation for that launch** so first-use UI textures are drawn. Later launches with populated pipeline descriptions explicitly return to normal asynchronous compilation. The shader data stays in ignored local build output and your private APK; this source download includes only the preparation and startup code. No SDK or native renderer change is required for this startup selection.

## Supported game

Use your own USA Xbox 360 disc dump of *Lightning Returns: Final Fantasy XIII*:

| Field | Required base |
|---|---|
| Title ID | `5351081B` |
| Media ID | `4A99274C` |
| XEX version | `0.0.0.8` |
| Title update | None |

Other regions and title updates are untested. A DLC package's “World” label alone does not establish compatibility with another base executable. The DLC documentation includes the expected executable hash.

## Validation status

The source contribution was prepared against upstream main commit [`bc1590319ca01b1ee8f68c7a94f98a8b8ff7909a`](https://github.com/Lazaer-YZY/ff13-lr-recomp/commit/bc1590319ca01b1ee8f68c7a94f98a8b8ff7909a), with v1.2.6 used as a reference. Checks on 2 December 2026 distinguish the intermediate source-built test APK from the final local release APK. The private APKs and their bundled game, DLC and shader data are not distributed.

| Check | Result |
|---|---|
| Android host unit tests | **81 passed, 5 skipped, 0 failed** across 86 tests, including the CT and new owned-DLC importer tests. |
| Native host tests | Original cheat tests, the new synthetic-memory CT tests, DLC alias tests and Java/native cheat-bit agreement checks passed. |
| DLC alias tests | All 36 aliases, idempotence, input rejection and destination preservation passed. One real-symlink fixture was skipped in the MSYS host environment. |
| Owned-DLC staging and input preflight | 48 Node checks and 10 Python tests passed. All nine original containers staged and reverified; the Android installer passed a local 54-file install and idempotence check. No fixture game data is distributed. |
| Android arm64 NDK component checks | CT engine and the exact JNI bridge linked without undefined symbols; the game-frame adapter and DLC helper/test compiled. |
| Complete generated-game/ReXGlue/APK build | **Passed, 2 December 2026.** The Windows codegen CLI, Android arm64 Vulkan SDK, own-ISO codegen, all 240 native game/CT/DLC targets and complete APK built successfully from source. The published quickstart flow also completed with the verified toolchain cache, without an APK input or device actions. APK CRC/signature, six CT JNI exports and all 54 bundled DLC files plus manifest passed verification. |
| Private first-boot shader preparation | The own-ISO scan found **7,590 shaders: 215 vertex and 7,375 pixel**, with **0 unreadable archives**. **Nine focused synthetic host tests passed**, including new-seed, missing/header-only pipeline descriptions and populated-cache startup selection. The quickstart stages the privately derived shaders and pixel metadata; runtime pipeline descriptions are optional and GPU pipelines still compile on the device. No shader payload is committed. |
| Intermediate source-built APK launch | A separate `.ctbeta` installation, with its beta.1 native core verified, reached the title and the Ark using a cloned copy of the owner's save. These observations precede the final shader-seed rebuild. |
| Intermediate source-built CT checks | All six UI switches were toggled on/off and their preference masks **7 / 56** were checked. The player ATB flag changed from `0` to `0x80000000` on enabling ATB. Gil changed from **3,540 to 999,999,999**. These are bounded UI/state checks, not combat qualification of every switch. |
| Intermediate source-built DLC integration | Installed all **54 bundled files**, created **36 missing aliases**, and parsed all **18 expected outfit archives** with `enabled = 1`, priority **2**. The owner confirmed DLC garb models rendered; **Cosmocrator** is shown in the source-build screenshot above. |
| Cold-cache diagnosis | The initial **asynchronous** cold launch completed **276 seconds** of shader precompilation plus a **3-second** background pass with zero reported compilation errors, but its UI still showed unreadable white/blue placeholders. A separate fresh-cache diagnostic selected **synchronous** compilation manually; after skipping the waiting prompt with Start/Back, the complete title rendered correctly. This motivated the automatic startup selection verified below. |
| Final automatic-bootstrap APK | **Passed the bounded fresh-cache launch check.** Version `0.1.0-ct-dlc`, **96,042,615 bytes**, SHA256 `9d4725bc0ca1e1890fc19fc71ac29b541d0f264f5eae6011839428eff7bccd13`. Internal and external caches were verified empty before launch; the app installed **17,654,756 shader bytes from an empty cache** and logged automatic synchronous startup, without a manual compilation-mode override. The full title was readable and the lower-screen CT native controls were ready with all switches off. Its nine native libraries matched the fresh source build used for the intermediate checks. |

These checks do not include source-built Infinite Health/Fast Kill in combat, spending EP, selected-item writes or an advancing day-clock Freeze Timer test. The confirmed garb appearance does not qualify every DLC battle ability or progression path. Other regions/title updates remain untested. The final test installation was removed after qualification; the owner's working APK and existing saves were preserved.

A **separate, earlier modified APK** had owner confirmation of Infinite Health/Fast Kill toggling in combat and DLC garb models appearing on the Thor, plus bounded checks of Gil, EP, ATB and selected-item quantities. Those historical results belong to that earlier implementation and are not substituted for the source-build checks above.

The upstream screenshots, benchmark figures and release instructions retained below describe the **original port**. They are not additional test results for this fork.

**Historical beta note, 2 December 2026:**

> I'm busy with school and work right now and had chat gpt astra make this fork for now. I will update with the device test for the full release in a few days or a week depends on life.

<p align="center">
  <img width="562" height="792" alt="Lightning Returns running on my AYN Thor with the earlier modified APK" src="https://github.com/user-attachments/assets/e733aae9-698b-4aa5-8325-14ed5f093e25" />
</p>
<p align="center"><em>The earlier modified APK running on my AYN Thor. Its device checks are separate from the source validation described here.</em></p>

## Build this fork

The CT engine must be built into the normal **`libmain`** target with its JNI bridge. Copying the Java UI alone, or reusing an older native library, will not provide the new native controls. No separate cheat library or host-code trampoline is required.

Use the inherited Windows/Git Bash build workflow with your own supported ISO. Follow its Developer Mode, toolchain and Android USB-debugging prerequisites in the reference section below.

```bash
git -c core.symlinks=true clone --recurse-submodules \
  https://github.com/CmdrFemShep/ff13-lr-recomp-dlc-support.git /c/lr

bash /c/lr/tools/quickstart.sh \
  "/c/Users/you/Downloads/Lightning Returns (USA).iso" \
  --dlc "/c/Users/you/Games/Lightning Returns DLC"
```

Omit `--dlc` for the base game with cheats only. Append `--install` to install and copy the game data to a USB-connected device; without it, the build does not contact a device. No existing APK is needed. See [the exact ISO and DLC build guide](docs/build-with-owned-dlc.md). Keep the locally built APK private because it contains your recompiled game and selected DLC. The first full build can take one to several hours. Generated game sources, your extracted game files and the external SDK/build outputs are intentionally excluded from the repository; the build workflow creates or obtains them locally.

For an existing clone whose submodule is uninitialized:

```bash
git submodule update --init --recursive thirdparty/libadrenotools
```

See [`android/README.md`](android/README.md), the manual build steps below and the contributor checks in [`docs/companion-ct.md`](docs/companion-ct.md). Java-only tests using `lrSkipNativeCheck` do not produce or validate a playable APK.

## Issues and contributions

**Please let us know whether this fork works for you.** Successful setup reports are welcome too: include your device, Android version, release tag or commit, and whether the CT controls and DLC garbs work.

Share feedback or [open an issue in this fork](https://github.com/CmdrFemShep/ff13-lr-recomp-dlc-support/issues/new) if anything crashes, looks wrong or behaves unexpectedly. For problems, include the game/DLC versions, steps to reproduce, what you expected, what happened and relevant logs or screenshots. The inherited in-app reporting action may open upstream; please report fork-specific CT or DLC problems here.

Keep the supported-build checks, game-thread item revalidation, ATB restoration and missing-only DLC alias behavior intact when changing the implementation. Before claiming a release is device-tested, complete the full build and record the actual device checks.

## License and attribution

This fork retains the original project's [GNU GPL v3 license](LICENSE) and upstream attribution. Dependencies retain their respective licenses, including libadrenotools and the bundled free fonts.

*Lightning Returns: Final Fantasy XIII* is © Square Enix. This project is not affiliated with Square Enix. Supply your own supported game and DLC data.

## Original project README

The complete original README below is preserved from [Lazaer-YZY's upstream source](https://github.com/Lazaer-YZY/ff13-lr-recomp/blob/bc1590319ca01b1ee8f68c7a94f98a8b8ff7909a/README.md), including its credits. Its release links, benchmarks and compatibility claims describe the original port. Use the fork-specific ISO/DLC build instructions above for this release.

---

# Lightning Returns: Final Fantasy XIII for Android

A native Android (arm64) port of the Xbox 360 version of *Lightning Returns: Final Fantasy XIII*. It is not an emulator: the game's PowerPC code is **statically recompiled to C++** with the [ReXGlue SDK](https://github.com/rexglue/rexglue-sdk), built for arm64, and drawn by a Vulkan renderer derived from [Xenia](https://xenia.jp) that has been heavily tuned for mobile GPUs. Developed and tested on an **AYN Thor** (Snapdragon 8 Gen 2, Adreno 740), with **a live second screen** for dual-screen devices: the battle schemata, enemy weaknesses and an area map on the bottom screen.

<p align="center"><img src="docs/images/plaza_60fps.jpg" width="820" alt="Luxerion plaza at 60 fps on the AYN Thor, with the performance overlay on"></p>

<p align="center"><b><a href="https://github.com/Lazaer-YZY/ff13-lr-recomp/releases/download/v1.0/lr_thor_showcase_1080p60.mp4">▶ Watch the 2-minute video, both screens at 60 fps (MP4, 114 MB)</a></b> · <a href="https://github.com/Lazaer-YZY/ff13-lr-recomp/releases/download/v1.0/lr_thor_showcase_phone.mp4">smaller version (27 MB)</a></p>

> [!IMPORTANT]
> **You need your own copy of the game:** the USA Xbox 360 disc, dumped to an ISO. The ready-made APK ([Download](#download-the-apk)) contains the game's code, recompiled, and the second screen's maps, but none of the game's data: the app imports that from your ISO. This repository itself contains no game code or data.

## Highlights
- **Second screen on dual-screen devices** (AYN Thor and others): the active schema, ATB and abilities, enemy HP, EP and Libra weaknesses in battle; an area map that follows the camera in the field. Tap to switch schemata or map views. Costs no measurable performance.
- **Playable**: title, movies, field, battles, saves. Played from the prologue through Luxerion, Yusnaan and the Ark.
- **60 fps in gameplay out of the box**, with four frame-rate options from cool and quiet to smoothest (see [below](#four-frame-rate-options)). Cutscenes stay at the original 30.
- **720p, upscaled** to the screen with bilinear, AMD FSR 1.0 or AMD CAS; optional FXAA.
- **No shader stutter after the first start**: on the first start a screen at the title compiles every shader the game uses for your GPU driver, showing the progress and the time left; they are kept between sessions.
- **Runs well in the Thor's lowest power mode**: every number below is measured in AYN's *Standard* mode, not Performance or High Performance.
- **Controller or touch**: built-in, Bluetooth and USB controllers work, and on-screen touch buttons appear when none is connected (size, opacity and layout editable under CTRL; see the [screenshots](#screenshots)).
- **Cheats** (optional, off by default): infinite EP, infinite HP in battle and a frozen clock, switched on and off under CTRL while you play.
- **GPU driver bundled**: the open-source Turnip (Mesa) driver ships in the APK and is used automatically on Adreno.
- **Download and play**: install the APK, pick your ISO in the app, play. No PC needed. Or build it yourself with one command (`tools/quickstart.sh`).

## Screenshots
| | |
|---|---|
| <img src="docs/images/title.jpg" alt="Title menu"> | <img src="docs/images/yusnaan.jpg" alt="Yusnaan, the Patron's palace"> |
| <img src="docs/images/ark.jpg" alt="The Ark, with Hope"> | <img src="docs/images/phone_touch_battle.jpg" alt="A battle on a phone with the on-screen touch controls"> |

Captured on the Thor at the panel's 1920x1080, with the app's optional performance overlay in the top right. The battle (bottom right) is on a phone without a controller: the on-screen touch controls appear by themselves, and their size, opacity and layout are editable under CTRL.

## Second screen (AYN Thor and other dual-screen devices)
On a device with a second display, the bottom screen becomes a live companion to the game. It reads the game's own state while you play, so it is always in step with the top screen.

| | |
|---|---|
| <img src="docs/images/clip_battle_schemas.webp" alt="Switching schemata in battle: the active schema lights up on the bottom screen"> | <img src="docs/images/clip_target_switch.webp" alt="Switching targets: the bottom screen shows the new enemy's HP and weaknesses"> |
| **Battle**: all three schemata with their ATB gauges and abilities, the active one lit. Tap a schema to switch to it. | **Target**: the enemy's name, HP and Libra weaknesses (weak, half, resist), plus your EP. It follows target switches. |
| <img src="docs/images/clip_map_follow.webp" alt="Close-up map turning with the camera while exploring Luxerion"> | <img src="docs/images/clip_map_tap.webp" alt="A tap on the bottom screen switches from the close-up map to the area map"> |
| **Field**: a close-up map that turns with the camera: enemies in red, people in green, shops and points of interest. | **Tap** to switch to the whole area map, with the day, the clock and the current objective. |

<p align="center"><img src="docs/images/dual_battle.jpg" width="400" alt="Both screens in a battle"> <img src="docs/images/dual_area_map.jpg" width="400" alt="Both screens while exploring, area map on the bottom"></p>

- **Which devices:** the companion opens on any Android *presentation* display. That includes the bottom screen of dual-screen handhelds and, in principle, a second display attached over USB-C or HDMI. The layout scales to the display. It is tested on the AYN Thor (1240x1080 touch screen); other devices should work but are untested. Touch works on touch screens.
- **Cost:** measured on a 10-minute plaza walk at 60 fps: 1% low 44.4 fps with the second screen against 44.5 without, and +0.4 W. It draws on its own thread at 30-40 fps, never on the game's threads.
- **Setup:** none. The maps and screen artwork are built into the downloadable APK. A self-built APK bundles them from your game files at build time or, if it has none, generates them on the device at the first start (about two minutes, in the background). Turn the second screen off with CTRL > Second screen.
- **Font:** the game's HUD text is closest to Verdana. A self-built APK bundles the build PC's Verdana; the downloadable APK cannot (Verdana's licence forbids passing it on), so it uses a Verdana installed on the device, then your own copy, then the bundled [DejaVu Sans](https://dejavu-fonts.github.io/), which is close. For the exact look, copy `verdana.ttf` and `verdanab.ttf` from a Windows PC (`C:\Windows\Fonts`) into `Android/data/com.lrrecomp.android/files/fonts/` on the device.

## Performance on the AYN Thor
**Every number here is measured in the Thor's _Standard_ performance mode**, the lowest of its three (Standard, Performance, High Performance), with the fan on *Smart*, on the Snapdragon 8 Gen 2. Nothing is overclocked and no settings were changed for the tests. Measured with the scripts in `tools/`: 10-minute walks through Luxerion from the North Station plaza (the busiest town square), with the public build's default settings and the second screen on. CPU and GPU temperatures are the hottest sensor of each. Power is drawn over USB with a full battery, which equals what the device uses. No figure comes from a screen-recorded run, because recording both screens itself costs ~10 fps in 1% lows.

<p align="center"><img src="docs/images/heat.svg" width="760" alt="CPU and GPU temperature over a 10-minute walk at 60 and 30 fps"></p>

| 10-minute Luxerion walk (2026-11-13) | 60 fps | 30 fps |
|---|---|---|
| Average frame rate | **58.8 fps** (36,032 frames) | **30.0 fps** (18,312 frames) |
| 1% low | 37.3 fps | 25.8 fps |
| Frames over 45 ms | 2 | 7 (battle starts) |
| Power, whole device, average | **9.6 W** | **5.8 W** |
| CPU temperature, average / peak | 92 / 97 °C | 71 / 77 °C |
| GPU temperature, average / peak | 77 / 81 °C | 59 / 61 °C |
| GPU clock / busy | 593 MHz / 80% | 401 MHz / 53% |

The walk is a worst case: non-stop running and turning, with no menus, cutscenes or pauses. The in-game clock passes midnight during the 10 minutes, so night-time enemies appear and both runs include a few short battles. The few frames over 45 ms are the battle-start transition. The CPU runs hotter than the GPU (the game's main thread and its effect workers keep the big cores busy). These are sensors *inside* the Snapdragon chip, which is what decides throttling; the case you hold runs far cooler. For comparison, a normal 9-minute play session, also at 60 fps:

| Normal play, 9 minutes | Average | Peak |
|---|---|---|
| Chip (hottest sensor) | 72 °C | 86 °C |
| Mainboard, next to the chip | 50 °C | 56 °C |
| Battery | 27 °C | 28 °C |

Other measurements from the project log ([`DECISIONS.md`](DECISIONS.md)):

| Scene | Result |
|---|---|
| Standing in the plaza, power by frame rate | 30 fps **6.2 W** · 40 fps **7.6 W** · 60 fps **9.1-10.4 W** |
| Warp cutscene, Ark to Nova Chrysalia (60 fps, 140 s) | 0.2% of frames over 45 ms, 1% low **48 fps** |
| Battles at 60 fps (prologue, four fights) | 59-60 fps, worst frame 20-27 ms, peak 78 °C |
| Battle start (the screen-shatter transition) | freeze cut from ~1 s to ~0.2 s |
| Second screen on vs off (10-minute plaza walk, 60 fps) | 1% low 44.4 vs 44.5 fps, +0.4 W |
| Start-up after the first run | title screen in ~20 s; GPU setup 0.45 s |
| First start after installing | ~16 s to compile the shaders used in play; the rest (~5 min) continues quietly at the title |

### Four frame-rate options
Choose under **CTRL > Frame rate** (and the *Smoother 60 fps* box). Cutscenes always run at the game's original 30 fps. The frame-rate choice applies to gameplay and menus. Measured on the Thor in Standard mode, standing in the plaza for 90 s, with whole-device power over USB.

| | **30 fps** | **40 fps** | **60 fps** (default) | **60 fps + Smoother 60** |
|---|---|---|---|---|
| Power, whole device | **6.2 W** | 7.6 W | 10.2-10.4 W | 9.1-10.1 W |
| Chip temperature, standing | ~70 °C | ~84 °C | 91-94 °C | about the same as 60 |
| How it holds | a locked 30 | steady 40, 1% low 35.5 fps | 1% low 27 fps when the GPU is maxed out | 1% low 37 fps in the same scene |
| Display | 60 Hz | 120 Hz panel mode, 3 refreshes per frame | 60 Hz | 120 Hz panel mode, 2 refreshes per frame |
| Best for | battery play: about 40% less power than 60, cool and quiet | a middle ground: much smoother than 30 for about 2.7 W less than 60 | the default: full smoothness on a charger or for shorter sessions | the smoothest: a late frame shows after 25 ms instead of 33 |

- **Why Smoother 60 helps:** at 60 Hz, a frame that misses its 16.7 ms slot waits for the next refresh and shows after 33 ms, a visible hitch. On the 120 Hz panel mode it shows after 25 ms. In the Ark warp cutscene that cut the frames held longer than 33 ms from 48 to 1. It draws about the same power, but one warp test ran warmer, so it stays a choice and is off by default.
- **40 fps and Smoother 60 need a screen with a 120 Hz mode** (the Thor has one). The app switches the panel to it on its own. On a 60 Hz-only screen, pick 30 or 60. If a start at 40 fps doesn't get going, the app falls back to 30 fps the next time.
- **On battery** the frame rate is the biggest lever: 30 fps uses about 6 W and 60 fps about 10 W. The 10-minute walk above shows the same gap while moving (5.8 W against 9.6 W).

## Install
### Download the APK
No PC needed.
1. **On the device**, download [`lr-recomp-android-arm64.apk`](https://github.com/Lazaer-YZY/ff13-lr-recomp/releases/latest/download/lr-recomp-android-arm64.apk) from the [latest release](https://github.com/Lazaer-YZY/ff13-lr-recomp/releases/latest) and open it to install (allow your browser or file manager to install apps when Android asks).
2. **Put your ISO on the device** (internal storage or SD card): the USA disc, dumped from your own copy (see [What you need](#what-you-need)). The app runs only that release, because its game code was compiled from that disc's executable; it checks the disc and refuses any other before copying anything.
3. **Start *Lightning Returns*.** On Adreno devices the GPU driver page opens first: keep the bundled Turnip driver. Then the *Game folder* page: tap **Import from ISO…** and pick your ISO. The app extracts the 7 GB of game files (about 30 s on the Thor, longer from an SD card); you can delete the ISO afterwards.
4. **The first start** takes a few minutes, with the progress on screen: *Loading…* while the shader cache loads, then a *Preparing shaders* screen that compiles the shaders for your GPU driver (the game continues by itself when it is done), then the rest compiles in the background at the title while you can already play. See [Shader cache](#shader-cache).

Newer releases install over the old one and keep your saves and game files.

### What you need
- **The game**: *Lightning Returns: Final Fantasy XIII*, USA Xbox 360 disc, dumped to an ISO from your own copy (title ID `5351081B`, media ID `4A99274C`, XEX version 0.0.0.8, no title update). Other regions need their own manifest and are untested.
- **A Windows 10/11 PC** with [Git for Windows](https://git-scm.com/download/win) and [Python 3](https://www.python.org/downloads/) (tick "Add to PATH"). No admin rights needed: everything else is downloaded portably into `C:\dev`. About **30 GB** free disk space.
- **An Android phone or handheld with a Snapdragon chip** (Adreno 6xx, 7xx or 8xx GPU; Snapdragon 8 Gen 2 or newer recommended; tested on the AYN Thor, and since v1.2.3 on an Adreno 640), about 8 GB free. **A controller is optional:** without one the game shows on-screen touch buttons; built-in, Bluetooth and USB controllers work too. Devices with Mali GPUs (Dimensity, Exynos, Tensor) are untested: since v1.2.1 the renderer has fallbacks for the Vulkan features Mali drivers lack instead of refusing to start, but that is checked only by making the Thor's Adreno report a Mali's features. Since v1.2.4 they start on Arm's own driver with the renderer settings that fixed Mali players' glitches in the Dark Souls II port, which shares this renderer. If the game can't start, the GPU driver page says why; please open an issue with the logs (**CTRL → Save logs for a bug report …**).
- **Time**: the first build compiles the recompiled game, which takes **one to several hours** on a laptop.

### Build it yourself
1. **On the PC**, turn on Developer Mode (Settings > System > For developers) so Git can create symlinks.
2. **On the device**, turn on USB debugging (Settings > About > tap *Build number* 7 times, then Developer options > USB debugging), connect it with a USB cable and accept the prompt.
3. **In Git Bash**, clone the repository, then run the build with the path to your ISO:
   ```bash
   git -c core.symlinks=true clone https://github.com/Lazaer-YZY/ff13-lr-recomp.git /c/lr
   ```
   ```bash
   bash /c/lr/tools/quickstart.sh "/c/Users/you/Downloads/Lightning Returns (USA).iso" --install
   ```
   This downloads the toolchain, builds the recompiler, extracts your ISO, recompiles the game, builds the APK, installs it and copies the 7 GB of game files to the device. Steps that are already done are skipped, so if anything fails or you stop it, run the same command again. Leave out `--install` to only build the APK (`C:\lr\android\app\build\outputs\apk\debug\app-debug.apk`).
4. **Start the game** (*LR: FFXIII*) from the app drawer. The first start shows a *Preparing shaders* screen at the title (a few minutes, with the time left); the game continues by itself when it is done.

**App icon:** a self-built APK has a plain placeholder icon. The downloadable APK's is the game's key art, which this repository doesn't hold. To use an image of your own, run `python -I tools/make_icon.py logo.png` before building (an emblem or logo, ideally with a transparent background), or `python -I tools/make_icon.py picture.jpg --photo X,Y,SIDE` for a picture (the icon shows the square of SIDE pixels centred on X,Y).

**Game files without a USB copy:** install the APK on its own, put your ISO on the device, and on the first start (the *Game folder* page, also under CTRL) tap **Import from ISO…**. The app checks the disc's title ID and executable (it refuses any disc but the USA release) and extracts the game itself, in about 30 s on the Thor.

### Options (the CTRL button)
The game's own Settings menu is the Xbox 360 release's, unchanged. The port's options are behind the **CTRL** button at the top of the screen, in sections that open one at a time (Controls, Frame rate and performance, Image, Second screen, Game, Troubleshooting). **Exit game** at the top right closes the game (save in the game's menu first). After you change an option marked \*, the dialog offers to restart the game.

| Option | Choices (default first) | Notes |
|---|---|---|
| Frame rate | 60 · 40 · 30 · 60 smoother, in gameplay | Cutscenes stay at 30. 40 uses the 120 Hz panel mode (next start). *60 smoother* runs 60 fps on the 120 Hz panel mode: a late frame shows after 25 ms instead of 33 ms, at about the same power. See [Four frame-rate options](#four-frame-rate-options). |
| Resolution | 720p · 540p · 1080p | The size the 3D world is drawn at (next start). Menus and HUD stay 720p: 540p is scaled up into the 720p frame (faster, softer), 1080p is scaled down into it (smoother edges, more GPU work: about 27 fps instead of 30 on a Galaxy S10). |
| Wide screen | off · on | On screens wider than 16:9 (most phones) the 3D world fills the whole screen, with more to see at the sides; menus, HUD and minimap stay in the middle as on a 16:9 screen. Movies are never stretched: they keep 16:9 with bars at the sides, and one with black bars of its own at the top and bottom is zoomed, centred, until a pair of bars is gone. Next start. More pixels: about 24 fps instead of 28 on a Galaxy S10. Greyed out on 16:9 screens. |
| Upscaling | Bilinear · AMD FSR 1.0 · AMD CAS | FSR gives the sharpest edges. Restart required. |
| Anti-aliasing | Off · FXAA | FXAA runs at 720p before upscaling, so it softens the picture. |
| Performance overlay | off · on | fps and a frame-time graph. |
| Exact Xbox shader math | off · on | Slower. Only if something renders wrong (black or flashing pixels, broken lighting). |
| Touch controls | shown when no controller is connected | Size, opacity and layout are editable. |
| CTRL button | slides into a small tab · always shown · removed 30 s after the start | Removed: Android Back opens the settings instead. |
| GPU driver | Stable Turnip v2 (bundled) | Installed and selected automatically on first start (Adreno 6xx/7xx/8xx; sysmem mode on Adreno 710/720/722 and 8xx). Other Turnip builds can be downloaded on the GPU driver page but are untested with this game; Qualcomm's drivers are not supported. Mali phones start on Arm's own driver. |
| GPU compatibility (testing) | all off | Troubleshooting → Advanced: renderer paths to switch off one at a time on a phone whose picture is wrong. Next start. |
| Sustained performance mode | off | Troubleshooting → Advanced (versions after v1.2.6; before, it was on wherever a phone offers it): asks Android for clocks the phone can hold for hours, which on some phones caps the GPU well below its top speed. Try it only if your phone overheats. Greyed out where the phone does not offer it. |
| Second screen | on | The bottom-screen companion on dual-screen devices (see above). |
| Save backups | off | *Game → Save backups …*: copies of all save slots in a folder you choose (outside the app, so uninstalling keeps them), made after the game saves, at most every 10 minutes. The latest 10 and one per day for the last 7 days played are kept, up to 64 MB. Restoring one takes effect at the next start; the replaced saves are kept aside. |
| Cheats | all off | *Infinite EP* (EP stays at its maximum, so EP abilities cost nothing), *Infinite HP (in battle)* (Lightning's HP goes back to its maximum after every hit; a single hit larger than her maximum HP still knocks her out) and *Freeze the clock* (the days do not pass). Apply at once. A save made while a cheat is on keeps its effects (a frozen clock stays at its time). |
| Debug logging | off | Writes frame and GPU statistics to the log, for reporting a problem. Costs ~4% CPU. |

**Buttons on AYN handhelds (Thor, Odin 2):** in the handheld's Nintendo button layout, face buttons act by position (bottom = A, right = B, left = X, top = Y) so they match the on-screen prompts. In Xbox mode nothing is swapped.

## What was optimised
The first version that ran (Xenia's Vulkan backend plus the recompiled game, as-is on a phone) managed about 16 fps in the opening and hit 95 °C. The main changes since, all measured on the Thor (details and numbers in [`DECISIONS.md`](DECISIONS.md)):

**Smoothness and frame pacing**
- **No compile stalls.** Pipelines are never compiled on the GPU thread: a missing one is built in the background while its draws are skipped for a frame or two. Every shader the game has used is precompiled at the title screen, most-used first (~16 s on a fresh install), and the shader, pipeline and driver caches persist. (Early on, the pipeline store was wiped at every start by a file-mode bug, and every battle opened with a stall.)
- **Frame pacing.** The vblank thread sleeps to a deadline, presents use FIFO instead of MAILBOX, and "Smoother 60" runs 60 fps on the 120 Hz panel mode so a late frame costs 8 ms instead of 16 ms (warp cutscene: late frames 48 to 1).
- **Battle starts.** The game compacts its GPU heap at every battle start (~10,000 small copy draws). Skipping repeated memory-watch work and coalescing barriers cut that freeze from ~1 s to ~0.2 s.

**GPU (the Thor is GPU-bound at 60 fps)**
- **Shader translation.** The Xbox's "0 × anything = 0" multiply emulation is off by default (-12% GPU time), branches in translated shaders become structured control flow that Adreno's compiler handles well (-22%), and texture sign handling is specialised per texture (-9%).
- **Render targets.** Resolves go straight from the render target into the game's memory on the GPU, unused ownership transfers and memory dumps are skipped, and vertex data is read through one buffer view of shared memory (-10% to -24% GPU time per scene).
- **Fences.** Zero-timeout fence polls block on Turnip; removing them and submitting work before the game's per-frame GPU wait cut a heavy Ark frame from 50 to 33 ms.

**CPU and heat**
- **Threads on the right cores.** Game threads are kept off the efficiency cores, and at 30 fps off the prime core too (slow battle frames 22% to 3%, CPU use -20%).
- **No spinning.** The game's effect workers spin-wait on each other; those loops now use real (futex) waits, which made frame pacing regular (frames held exactly two refreshes 66% to 96%) and lowered heat. The engine's job system runs short jobs on the calling thread instead of spinning.
- **Idle threads stay idle.** The UI thread wasted 84% of a core repainting a menu nobody saw (now 5%); the title screen went from 82 °C to 53 °C.
- **Faster recompiled code.** Recompiler flags that keep PowerPC registers in local variables (-9% game code), Clang profile-guided optimisation trained on real play (-6 to -10%), and code built for the Thor's ARMv8.2 cores.

Tried and dropped: half-precision shaders, forcing Turnip's tiled (GMEM) rendering, higher internal resolutions (2x is ~3x the GPU work), Qualcomm's own drivers (one hangs, one renders areas wrong), Android's performance hints (ADPF), and other Turnip builds (no gain).

## Building by hand
`tools/quickstart.sh` runs these steps; use them to redo a single step. The scripts expect the repository at `C:\lr` and the tools under `C:\dev` (if you cloned elsewhere, quickstart links `C:\lr` to your clone).

<details>
<summary>Manual build steps</summary>

1. **Toolchain** into `C:\dev`: LLVM 22.1.8, CMake 4.4.5, Ninja, xwin (MSVC headers and libraries), JDK 17, and the Android SDK with NDK 28.2.
   ```bash
   mkdir -p /c/dev/dl /c/dev/logs && cd /c/lr
   bash tools/fetch_toolchain.sh && bash tools/setup_sdks.sh all
   git submodule update --init --recursive thirdparty/libadrenotools
   ```
2. **ReXGlue SDK v0.10.1** (commit `546a082`) with this project's patches from `patches/rexglue-sdk/`:
   ```bash
   git -c core.symlinks=true clone --recurse-submodules https://github.com/rexglue/rexglue-sdk.git /c/lr/sdk/rexglue-sdk
   cd /c/lr/sdk/rexglue-sdk && git checkout -b lr-android 546a082
   git -c user.name=you -c user.email=you@example.com am /c/lr/patches/rexglue-sdk/*.patch
   ```
   If a later build fails with `lzxd.c:1:1: error: expected identifier`, the symlinks were checked out as text files: `bash /c/lr/tools/fix_symlinks.sh /c/lr/sdk/rexglue-sdk`.
3. **Recompiler for the PC** (installs `rexglue` into `C:\dev\rexglue`): `cd /c/lr && bash tools/build_sdk_host.sh all`
4. **Runtime for Android** (installs into `C:\dev\rexglue-android`):
   ```bash
   source /c/lr/tools/env.sh && cd /c/lr/sdk/rexglue-sdk && scripts/configure_android.sh
   cmake --build out/build/android-arm64 --target install --parallel 8
   ```
5. **Game files**: `cd /c/lr && python -I tools/xdvdfs.py /path/to/your.iso extract "Input - Data/extracted"`
6. **Recompile the game** (~5 minutes), then apply the project's fix-ups (needed after every codegen):
   ```bash
   source /c/lr/tools/env.sh && cd /c/lr
   rexglue codegen lr_manifest.toml --ignore-stamp && python -I tools/patch_generated.py
   ```
7. **Build the APK**:
   ```bash
   echo "sdk.dir=C:/dev/android-sdk" > /c/lr/android/local.properties
   cd /c/lr && bash tools/build_android.sh configure build stage apk
   ```
8. **Install and copy the game files** (set `LR_ADB_SERIAL` if several devices are connected):
   ```bash
   bash tools/build_android.sh install && bash tools/push_game_data.sh "C:/lr/Input - Data/extracted"
   ```
   The files go to `Android/data/com.lrrecomp.android/files/game/` (`default.xex` and `weiss_data/`); copying that folder over USB with a file manager works too.

The project's profile-guided optimisation data (`out/pgo/lr.profdata`) is derived from the game and not in the repository, so your build's game code is a few percent slower unless you collect your own profile (see "PGO" in `DECISIONS.md`).
</details>

## Shader cache
**First start of the downloadable APK.** It carries a shader cache collected by playing through the game, so a fresh install compiles everything once at the start instead of stuttering (and drawing white menus) on first sight. On the Thor: about 45 s of *Loading…* while the cache loads, about 45 s of the *Preparing shaders* screen (play is held; START + BACK for 2 s skips it), then about 3.5 minutes of *Compiling the remaining shaders* in the corner of the title, where you can already play (starting the game pauses it until the next start). Later starts are quick. A self-built APK has no bundled cache and builds its own as you play.

Everything compiled is kept in `files/cache/shaders/shareable/` on the device:

| File | What it holds | Shareable |
|---|---|---|
| `5351081B.xsh` | the game's shaders as the game loaded them | yes, with people who own the game (it contains game code) |
| `5351081B.fbo.vk.xpso` | which shader and render-state combinations were used | yes |
| `5351081B.vk.pipelinecache` | the driver's compiled GPU code | no; it only fits the same GPU and driver |

The background precompile runs again only after an app update with new shader data or a GPU-driver change. To back up a cache, or merge in a friend's (Git Bash, device connected):
```bash
bash tools/shader_cache.sh pull
```
```bash
bash tools/shader_cache.sh push friend.zip
```

## Troubleshooting
- **Reporting a problem** (versions after v1.2.6; on older ones, use *Save logs* below and open an issue): on the phone, tap **CTRL → Troubleshooting → Report a problem on GitHub …**. It saves the logs in Download and opens this repository's issue form with the version, phone, GPU and settings filled in; describe the problem and attach the zip (GitHub doesn't let an app attach it for you). Turn on *Debug logging* first and restart the game for a more useful log.
- **Logs** for a bug report: on the phone, tap **CTRL**, then *Save logs for a bug report …*, and attach the zip it saves (usually in Downloads). They are in `Android/data/com.lrrecomp.android/files/logs/lr.log`; from a PC: `adb pull /sdcard/Android/data/com.lrrecomp.android/files/logs`
- **Hitches in new areas right after installing:** the shader screen was skipped (START + BACK). It continues at the title on the next start; let it finish once.
- **Wrong colours, black or flashing pixels:** turn on CTRL > Exact Xbox shader math (shaders rebuild once).
- **Build fails after a codegen:** run `python -I tools/patch_generated.py`; it is needed after every `rexglue codegen`.
- **Several devices connected:** set `LR_ADB_SERIAL=<serial>` for the scripts.
- The scripts end every device step by stopping the game and putting the device to sleep, so expect the screen to go off after an install or a copy.

## Repository layout
- `src/`: game-side code (hooks, Android glue) compiled with the recompiled C++.
- `android/`: the Android app (Gradle): activities, CTRL dialog, GPU driver store, touch controls, the second-screen companion and the ISO import.
- `docs/`: notes on how the shader pipeline works and on the game memory the second screen reads (`dual_screen_*_re.md`).
- `patches/rexglue-sdk/`: this project's 109 changes to the ReXGlue SDK (Android port, renderer, shaders, performance), as `git am` patches.
- `tools/`: build, install, benchmark and analysis scripts. `lr_manifest.toml`: the recompiler's manifest for this executable.
- [`DECISIONS.md`](DECISIONS.md), [`REFERENCE_NOTES.md`](REFERENCE_NOTES.md): dated log of every choice and measurement, research notes on the projects listed below.
- Git-ignored: `Input - Data/` (your game files), `generated/` (recompiled C++), `sdk/`, `refs/`, `out/`.

## References and credits
Ordered by how much this port relies on them.

1. **[ReXGlue SDK](https://github.com/rexglue/rexglue-sdk)** (BSD-style), derived from **[Xenia](https://xenia.jp)**: the recompiler, runtime and Vulkan GPU emulation everything is built on. This project carries 115 patches on v0.10.1.
2. **[lr-ffxiii-port](https://github.com/leftisthominid/lr-ffxiii-port)** by leftisthominid (GPL-3.0): an earlier ReXGlue port of this exact title. Its function analysis set, codegen flags and runtime hooks (including the movie/graphics-interrupt deadlock fix) were the starting point.
3. **[Lost Odyssey Recomp](https://github.com/freefrank/LostOdysseyRecomp)** (GPL-3.0): the Android app layer (activities, GPU driver store, game folder, touch overlay, Turnip loading) is adapted from it; also ideas for render-target handling and thread placement on phones.
4. **[Turnip / Mesa](https://docs.mesa3d.org/drivers/freedreno.html)** (MIT), packaged by **[whitebelyash](https://github.com/whitebelyash/AdrenoToolsDrivers)** (Stable Turnip v2): the bundled GPU driver, loaded with **[libadrenotools](https://github.com/bylaws/libadrenotools)** (BSD-2).
5. **[Lighthing-Recomp](https://github.com/naubasurq/Lighthing-Recomp)** (MIT): Final Fantasy XIII on the same engine; project layout, the codegen workflow and the texture `exp_adjust` fix.
6. **[SDL3](https://github.com/libsdl-org/SDL)** (zlib): windowing, input, audio and app lifecycle on Android. **[DejaVu Sans](https://dejavu-fonts.github.io/)** (Bitstream Vera licence): the second screen's font in the downloadable APK.
7. **[Xendroid+](https://github.com/phforner0/Xendroid-Plus)** and **[XeniOS](https://github.com/xenios-jp/XeniOS)**: ideas for mobile GPUs (texture sign specialisation, direct host resolve), re-implemented here.
8. **[UnleashedRecomp](https://github.com/hedge-dev/UnleashedRecomp)**, **[XenonRecomp](https://github.com/hedge-dev/XenonRecomp)**, **[XenosRecomp](https://github.com/hedge-dev/XenosRecomp)**: reference implementations of static and shader recompilation (register flags, shader precompile approach).
9. **[xenia-edge](https://github.com/has207/xenia-edge)**, **[Theft4](https://github.com/KoreanSeats1/Theft4)** and X360-Mobile: corroborating notes on resolve and transfer optimisations.
10. **[The Simpsons Game recomp](https://github.com/YesterMester/TheSimpsonsGameRecomp)** (GPL-3.0): its vertex memory export as compute dispatches, adapted for GPUs without vertex-stage stores (Arm's Mali driver).

## Licence
GNU GPL v3 (see [`LICENSE`](LICENSE)). *Lightning Returns: Final Fantasy XIII* is © Square Enix. This project is not affiliated with Square Enix. The repository contains no game code or data; the release APK contains code recompiled from the game's executable and the second screen's images made from the game files, and runs only with the player's own disc image.
