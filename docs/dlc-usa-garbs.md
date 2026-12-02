# USA DLC garb archives

This document describes the nine outfit DLC packages inspected with the USA
Xbox 360 base and the filename mismatch that prevented their garbs from rendering.
DLC is optional for the base game. Supply your own original packages; this repository
and the accompanying [manifest](dlc-usa-garbs-manifest.json) contain metadata only.
Japanese voices and Freeze Timer are separate from this fix.

## Required base and optional packages

Use the same base as the recompiled game:

| Field | Tested value |
|---|---|
| Title ID | `5351081B` |
| Media ID | `4A99274C` |
| XEX version | `0.0.0.8` |
| Title update | None |
| `default.xex` SHA256 | `52d3c11378fa041e086dabfd79994e7eaa63e47f28e5c98878c71573823d5afb` |

The game import checks the USA executable. Other regions and title updates are
untested; the World label on a DLC archive does not establish compatibility with
other base executables.

Each package below is needed only for its own content. Duplicate outer ZIP names
are not additional packages. Avatar add-ons with content type `00009000` are outside
this list.

| Package | Seven-digit pack identifier | Original container bytes |
|---|---|---:|
| FFX Yuna | `0000001` | 4,276,224 |
| FFX-2 Yuna | `0000002` | 5,099,520 |
| FFVII Aerith | `0000003` | 4,001,792 |
| FFVII Cloud | `0000004` | 4,333,568 |
| Shining Prince | `0000006` | 3,796,992 |
| Dark Samurai | `0000009` | 3,833,856 |
| Art of War | `0000010` | 3,809,280 |
| Tomb Raider | `0000012` | 3,854,336 |
| The Premium Collection | `0000016` | 11,829,248 |
| **Total** | **9 packages** | **44,834,816** |

The manifest records each original container's exact filename, display name,
byte count, full SHA256, content-ID descriptor, title, media and version fields,
plus every extracted filename, byte count and SHA256. These identify the inspected
inputs; no outer ZIP hash is implied. A container filename is 42 hexadecimal
characters, while its recorded `headerContentId` is the separate 20-byte descriptor
read from `XContentHeader.content_id` at offset `0x32C`. All nine observed descriptors
match the first 40 filename characters; the final `53` remains part of the filename.
A descriptor, a full-file SHA256 and a separately calculated header hash are
three different values.

All nine packages are `LIVE`, content type `00000002`, metadata version 2, title
`5351081B`. Their stored media ID, version and base version are each `00000000`.
The package media ID is distinct from the base game's `4A99274C`; the zero fields
do not mean every base region or update is supported.

## Original file layout

The Android app has no raw Xbox DLC file picker. The [local source-build workflow](build-with-owned-dlc.md) now includes a strict STFS importer for these nine original packages and can bundle your selected content into your private APK.
It operates on packages already extracted into the runtime's configured content
tree, with their matching runtime metadata supplied from your own installation.
Selecting a raw `LIVE` container in the ISO importer is not supported. The alias
helper does not create content headers, licenses or entitlement records.

In this integration, `<content-root>` is the SDK's configured `user_data_root()`,
passed directly to `ContentManager` in SDK v0.10.1. It is separate from the game
data root; do not append another `content/` directory. The runtime content tree
contains each original package under:

```text
<content-root>/0000000000000000/5351081B/00000002/<container-filename>/
    identifier
    filelist_p<identifier>img_e.x360.bin
    filelist_p<identifier>scr_e.x360.bin
    white_p<identifier>img_e.x360.bin
    white_p<identifier>scr_e.x360.bin
```

Here `<identifier>` is the package's seven-digit number. Each `identifier` file is
9 bytes in the inspected input. Preserve the original package filename, identifier,
file contents and runtime metadata. Runtime content headers are managed separately
under `0000000000000000/5351081B/Headers/00000002/`; this manifest includes no header
bytes or ownership records and does not generate or alter them.

## Why the garbs were missing

The USA executable's `sub_822EA910` requests `filelist_p<identifier>img_u.x360.bin`
and `filelist_p<identifier>scr_u.x360.bin`. The inspected World-labelled packages
provide `_e` names instead. The corresponding white archives also use `_e`.
Package and item discovery can therefore succeed while the actual archive-open
attempt fails with `0xC000000F`. Item statistics alone do not prove the model
archive was loaded.

The original workaround added byte-identical `_u` aliases for all four `_e` files
in each package: **36 files, 43,956,264 bytes**. It retained the `_e` originals and
changed no payload, identifier, package metadata, save, executable or APK. Existing
checks covered 18 filelists, 558 image entries and 48 script entries, including
archive bounds and exact inflated sizes. The aliases themselves are game data and
must not be committed to the repository.

## Startup compatibility aliases

`lr_dlc_aliases::Prepare` runs from `OnPreLaunchModule`, before guest content
scans. It checks the loaded executable's title, media, version and non-patch
status, then creates only missing aliases below the configured runtime content
root. It needs no SDK resolver patch. The operation is limited to the nine
package directories and identifiers listed in the manifest:

1. Preserve existing `_u` content. An existing destination takes precedence;
   never replace, truncate or rewrite it.
2. Validate the known package directory and its seven-digit `identifier` before
   considering any source. Do not follow links outside that package.
3. For each missing destination, use only its matching original `_e` file in that
   same package. Cover both `filelist` and `white`, for `img` and `scr`. The
   manifest supplies all four exact mappings, sizes and hashes per package.
4. Verify a completed byte-identical copy before publishing the absent alias.
   A length error, unsafe path or competing destination must not become a
   successful overwrite.
5. Leave other names, voice archives, base archives, packages and regions alone.
   Preserve original `_e` files, package metadata, runtime headers, saves and
   settings. Report failures without claiming the archive was mounted.

This adds at most 36 aliases, 43,956,264 bytes, for the inspected inputs. Their
contents come from the user's own extracted packages at runtime. A source-only
PR includes no game files, decrypted assets, keys, tickets or ownership values.

The historical runtime results below qualify the additive alias workaround.
They do not qualify a new build of this startup implementation.

## Evidence and limits

An actual parsed runtime archive table contained all **18** expected outfit
archives, one `img` and one `scr` per package, with nonzero parsed filelist pointers,
`enabled = 1` and observed priority 2. Recorded paths used either the numeric
package mount or the canonical route, for example:

```text
0000001:/white_p0000001img_u.x360.bin
GAME:/weiss_data/dlc/0000001/white_p0000001img_u.x360.bin
```

Match those named archives rather than a fixed total archive count: unrelated
registrations vary by scene. Before this change, the `sub_822EA910` diagnostic
said `archive mounted` unconditionally after the attempted call; that message
was not a success check. The new `archive mount attempt returned` diagnostic
only records that the call returned. It makes no return-code or archive-open
success claim.

The owner subsequently confirmed that all garbs rendered after the alias fix on
their AYN Thor installation. This is historical appearance confirmation, not
exhaustive qualification of every DLC battle ability, progression path, save state,
region or a new source build.

Japanese voice data is **not required** for these outfits. In the successful
archive-table capture, the priority-0 voice `UPDATE` archive was disabled while
all outfit archives remained enabled at priority 2. Voice configuration depends
on the separate `UPDATE:/filelist_patch_u.x360.bin` data path; without it the source
selects English voices. The raw Japanese voice package is outside this manifest
and the outfit fallback rule.

## Source references

- [`IsoImport.java`](../android/app/src/main/java/com/lrrecomp/android/IsoImport.java):
  USA title and executable check.
- [`lr_hooks.cpp`](../src/lr_hooks.cpp): `sub_822EA910`, DLC discovery diagnostics,
  and `LrSettingsInit` for separate voice selection.
- [`lr_dlc_aliases.h`](../src/lr_dlc_aliases.h): bounded startup alias preparation.
- [`lr_app.h`](../src/lr_app.h): pre-launch integration and Japanese update-data
  detection.
- [Xenia's STFS definitions](https://github.com/xenia-project/xenia/blob/master/src/xenia/vfs/devices/stfs_xbox.h):
  packed `XContentHeader` and metadata field semantics.
