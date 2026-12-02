# Build your own CT + DLC APK from your disc

This is the original source-build workflow extended with optional, verified
outfit DLC. **No existing APK is an input.** You supply your own supported Xbox
360 ISO and your own original DLC packages. The build recompiles the game,
builds the CT controls into `libmain`, and bundles your selected DLC into your
private APK. On first game start, the app verifies and installs that bundled
content into its runtime content directory. The USA archive aliases are then
created by the existing missing-only compatibility helper.

The public repository and downloadable source package contain the software,
package-identification metadata and instructions. They do not contain your ISO,
DLC, content headers, generated game code, native game libraries or saves.
**Keep your locally built APK private:** it contains code generated from your
game and any DLC you selected.

Quickstart also extracts a private first-boot shader seed from your own ISO and
its decompressed executable image. These generated `.xsh`/`.psmeta` files stay
in ignored local build folders and your private APK; no shader data is included
in the public source download. The first launch still compiles Vulkan shader
libraries for your device and driver. Runtime `.xpso` descriptions are optional.

## Requirements

- Windows 10/11 x64, Git for Windows/Git Bash, Python 3.9 or newer, and Developer
  Mode enabled as in the original build instructions.
- About 30 GB free for the first build; allow one to several hours. Toolchains
  and intermediate files are reused on later runs.
- Your USA Xbox 360 disc ISO: title `5351081B`, media `4A99274C`, XEX `0.0.0.8`,
  **no title update**. The executable must have SHA256
  `52d3c11378fa041e086dabfd79994e7eaa63e47f28e5c98878c71573823d5afb`.
- Optional: original outfit STFS containers matching the table below. Extract
  outer ZIP/7z/RAR wrappers first. Preserve the original 42-character filenames.
  They can be nested in a directory; the importer scans it recursively.

The DLC importer uses Node >=22. The script uses an existing compatible Node
or downloads a checksum-pinned portable Windows x64 runtime from
[the official Node.js distribution](https://nodejs.org/dist/v26.14.0/), into
ignored `out/tools/`. It does not need a system-wide Node installation.

## One build command

In Git Bash:

```bash
git -c core.symlinks=true clone --recurse-submodules \
  https://github.com/CmdrFemShep/ff13-lr-recomp-dlc-support.git /c/lr
cd /c/lr
bash tools/quickstart.sh "/c/Users/you/Games/Lightning Returns (USA).iso" \
  --dlc "/c/Users/you/Games/Lightning Returns DLC"
```

Repeat `--dlc` to select several files/directories. Omit it for the base game
with CT controls only. Append `--install` to install the APK and copy the base
game data to one authorized, USB-connected Android device. Without `--install`,
the build does not contact a device.

Output: `android/app/build/outputs/apk/debug/app-debug.apk`. Its native game
library is compiled with the normal Release native configuration; the APK is
locally debug-signed as in the original quickstart workflow. Keep your local
signing key if you want future builds to install as updates.

Install that APK on your device. For a manual installation, put your own ISO on
the device and use the app's normal **Import from ISO** flow to supply the base
game data. Your selected outfit content is already in your private APK and is
installed when the game runtime starts; it does not need a second DLC picker.

## Exact supported outfit inputs

These are the nine **World-labelled Xbox 360 outfit packages inspected with the
USA base above**. They are not separate USA/Japan/EU editions of the base game.
Every package has title `5351081B`, content type `00000002`, metadata version 2,
and raw stored media/version/base-version fields `00000000`. Those zero fields
do not mean every region or game update is supported.

| Outfit package | Original container filename | Bytes |
|---|---|---:|
| FFX Yuna | `25094DC649BFF935AE16038B471CF29766C6685C53` | 4,276,224 |
| FFX-2 Yuna | `70B94D3CD7C5CD4A546902087356F279C9DE7B5C53` | 5,099,520 |
| FFVII Aerith | `D9C56B66F61153F14AFD7CBF7AA31FB6EE0F80E353` | 4,001,792 |
| FFVII Cloud | `1BB2B8A929615BAEC25B293625EA2C9B3C8BD62953` | 4,333,568 |
| Shining Prince | `9D8A1D0AD40C07492C01ECCFA6B70D280BF6F6C653` | 3,796,992 |
| Dark Samurai | `9268DFE0E320D8B65CD04BCBF0F78E6B7D28A9BC53` | 3,833,856 |
| Art of War | `83390E42A6FDEE760278559CE66649F64C09101D53` | 3,809,280 |
| Tomb Raider | `9251120B48236631B2EEF29B796AEC8FF633EA1C53` | 3,854,336 |
| The Premium Collection | `92D82C27E5EEAA0CE88929E387E2442FF208425253` | 11,829,248 |

The [full metadata manifest](dlc-usa-garbs-manifest.json) records every full
container SHA256 and every extracted file's size/SHA256. The
[outfit requirements guide](dlc-usa-garbs.md) explains those fields. An outer
ZIP's filename or checksum is not an input identity.

Each package is optional and supplies only its own content. Supply all nine to
match the documented outfit set, or only the subset you own. The importer
preserves original package metadata; it does not create new licenses. Avatar
items and Japanese voice DLC are outside this outfit importer.

## Rebuilding and changing your selection

The staged private data is in `android/app/src/main/assets/owned_dlc/`, excluded
from Git. An identical selection is verified and reused. A differing existing
selection is rejected rather than silently overwritten. To choose a different
set, move that generated folder outside the checkout first, then run the build
with the new `--dlc` inputs. If no inputs are supplied while a staged selection
exists, quickstart explicitly reports that it will reuse that selection.

The app keeps existing identical runtime files. It does not overwrite a
different preexisting file or remove a user's saves/content. A failed bundle
verification reports an error and leaves the base game available. To remove
previously installed outfit content, back up your saves and manage the app's
runtime content separately; merely rebuilding an APK does not delete it.

## Verification and reporting

The importer validates the complete original container hash, title/type,
read-only STFS structure, block hashes and all expected extracted members before
publishing a staged bundle. Android verifies every staged file again before
installing it. The native helper supplies the 36 missing USA archive aliases.

Build success is separate from gameplay qualification. See the current
[validation status](../README.md#validation-status); report the actual source
commit, game base and selected package identifiers when reporting a problem.
