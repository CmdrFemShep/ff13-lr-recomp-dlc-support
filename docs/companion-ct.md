# Companion CT controls

The Android companion display has a **CT** button in its bottom-right corner.
Tap it to open the cheat panel; tap **Close** or **CT** to return to the map and
companion view. The panel uses touch and keeps gamepad focus on the game screen.
Enable the companion with **CTRL > Second screen** on a device with an Android
presentation display.

## Controls

All six switches are off on a fresh installation. Their requested states are
remembered and applied on the next game start. The existing HP, EP and clock
preferences remain shared with the original CTRL controls; the three additional
switches use separate preferences.

| Control | Effect |
|---|---|
| Infinite Health | Exposes the existing upstream control: restores Lightning's HP in battle. A single hit larger than her maximum HP can still knock her out. |
| Fast Kill | Sets living, validated enemy actors to 1 HP during an active battle. The game's normal attack and defeat handling still runs; player actors are excluded. |
| Infinite ATB | Enables the game's player ATB flag. Turning it off restores that flag's previous high bit and preserves unrelated flag bits. |
| Infinite Gil | Tops up a validated loaded party's currency to **999,999,999**. Turning it off stops further top-ups; it does not restore the previous balance. |
| Infinite EP | Exposes the existing upstream control that holds EP at its maximum. |
| Freeze Timer | Exposes the existing upstream world-clock control. Its effect on an advancing day clock remains untested in this source port. |

Additional controls stay disabled until the native game reports support. The
panel refreshes this status while open. With an older native library that lacks
the CT bridge, the original HP, EP and clock controls remain available.

### Set Selected Item Quantity

1. Open the game's **Inventory** and highlight an owned stackable item.
2. Open **CT**, check the displayed selection and choose a quantity from **1 to 99**.
3. Tap **Set quantity** once and read the result. Reopen the game's item list to
   refresh its cached displayed count.

The request changes one existing record; it does not add an item or create an
inventory slot. Individual, nonstackable records have a maximum of **1**, even
though the quantity selector can display 99. Equipment and synthetic rows are
excluded. A closed menu, invalid record or changed selection rejects the request.

The UI queues the request and stays responsive. If the game is paused and the
result is still pending after five seconds, the panel says so and keeps **Set
quantity** disabled. Resume the game; the panel checks for the result without
submitting another change.

Gil and item changes can be retained by the game's next save. Turning a switch
off or closing CT does not undo changes already made to game state. Keep a
backup of any save you want to preserve before experimenting.

## Supported game and DLC

The native checks target the USA Xbox 360 base: title ID **5351081B**, media ID
**4A99274C**, XEX version **0.0.0.8**, with **no title update**. Other regions and
updates are untested. See the [USA DLC garb requirements](dlc-usa-garbs.md) and
[metadata manifest](dlc-usa-garbs-manifest.json) for the exact executable and
optional outfit inputs. Outfit rendering does not require Japanese voice data.

## Contributor notes

The CT engine is compiled into the normal `libmain` target. It uses the existing
game-frame hook and battle-window lifetime tracking. It does not load a separate
cheat library, patch host instructions or install an ARM64 trampoline.

- [`CtPanel.java`](../android/app/src/main/java/com/lrrecomp/android/CtPanel.java)
  owns the touch UI, capability refresh and request-result polling.
- [`CtState.java`](../android/app/src/main/java/com/lrrecomp/android/CtState.java)
  keeps the extra requested flags separate from the existing three-bit
  [`Cheats.java`](../android/app/src/main/java/com/lrrecomp/android/Cheats.java) mask.
- [`lr_ct.h`](../src/lr_ct.h) and [`lr_ct.cpp`](../src/lr_ct.cpp) implement the
  source-built engine. Its memory callbacks reject invalid ranges; pointer-plus-
  offset arithmetic remains 64-bit until checked.
- [`android_glue.cpp`](../src/android/android_glue.cpp) exposes JNI snapshots and
  queue operations. [`lr_hooks.cpp`](../src/lr_hooks.cpp) calls the engine on the
  game thread.

Persistent extra flags are **8** (Fast Kill), **16** (ATB) and **32** (Gil).
Capability **64** enables the selected-item action and is not a saved switch.
The original bits **1/2/4** retain their upstream meanings.

The Java/native bridge is:

```java
static native int nativeCapabilities();
static native String nativeStatus();
static native void nativeSetFlags(int flags);
static native String nativeSelection();
static native int nativeSetQuantity(int quantity);
static native String nativeQuantityResult(int requestId);
```

Selection text comes from a game-thread snapshot. A quantity request returns a
positive token when queued; a nonpositive token identifies a rejection.
`nativeQuantityResult` returns `null` while pending and a terminal message when
finished; a nonpositive token asks for the rejection message. JNI never reads
guest inventory memory on the UI thread.

Immediately before an item write, the game thread resolves the selection again
and checks its record address, index, context, item ID and current per-item limit.
Only the aligned big-endian 16-bit quantity is written. The native engine also
checks the supported USA guest instruction signatures before enabling the new
controls. Keep those guards and ATB restoration semantics when changing this code.

## Validation status

Checks on **2 December 2026** distinguish the intermediate source-built test APK
from the final local release APK. No private APK or its game/DLC/shader payloads
are distributed with this source release.

The Android host suite passed **81 tests, with 5 skipped and 0 failed** across 86
tests, including the CT and owned-DLC importer tests. Synthetic sparse-memory
engine tests covered default-off behavior, bounds, invalid selections, enemy-only
writes, ATB restoration and quantity transactions. The exact engine/JNI bridge
linked for Android arm64 without undefined symbols. The complete own-ISO
ReXGlue/game/APK build and all 240 native targets also completed; these build and
component checks are distinct from gameplay checks.

The separate `.ctbeta` device installation had its beta.1 native core verified,
reached the title and the Ark, and loaded a cloned copy of the owner's save.
The following checks were completed on that source-built test APK:

| Check | Observed result |
|---|---|
| CT UI and preferences | All six switches toggled on/off; the original and additional preference masks **7 / 56** were checked. |
| Infinite ATB | The loaded player's ATB flag changed from `0` to `0x80000000` on enabling the switch. This does not replace the synthetic restoration/bounds checks above. |
| Infinite Gil | Loaded party balance changed from **3,540** to **999,999,999**. |
| Infinite Health / Fast Kill | UI checked; source-built combat behavior remains untested. |
| Infinite EP | UI checked; spending EP with the switch enabled remains untested. |
| Freeze Timer | UI checked; behavior while the day clock advances remains untested. |
| Set Selected Item Quantity | Source-built item writes remain untested. |

An own-ISO-seeded diagnostic APK
(`c4417d595497fc7eaefbdd2345682d12384996e29a451806c56dbcf2e0378feb`)
completed 276 seconds of precompilation plus a 3-second background pass during an
**asynchronous** cold launch, with zero reported compilation errors; its UI still
showed unreadable white/blue placeholders. A separate fresh-cache diagnostic
selected **synchronous** compilation manually and rendered the full title after
the waiting prompt was skipped with Start/Back. These diagnostics used their own
test data with all caches set aside; the owner's working app data was not an input.

The release source now selects that startup mode automatically in Java. A newly
installed seed, missing pipeline-description file, or a file of 12 bytes or fewer
selects synchronous compilation for that run. A later launch with populated
pipeline descriptions explicitly selects normal asynchronous compilation. No
SDK/native renderer change is involved. The private own-ISO scan found 7,590
shaders (215 vertex, 7,375 pixel), with no unreadable archives. **Nine focused
synthetic host tests passed**, including cold/warm startup selection.

The final automatic-bootstrap APK, version `0.1.0-ct-dlc`, **passed the bounded
fresh-cache launch check**. It is 96,042,615 bytes; SHA256:
`9d4725bc0ca1e1890fc19fc71ac29b541d0f264f5eae6011839428eff7bccd13`.
Both internal and external shader caches were verified empty before launch.
The app installed 17,654,756 shader bytes into an empty cache and logged its
automatic synchronous startup selection, without a manual compilation-mode
override. The full title was readable; the lower-screen CT native controls were
ready and all switches were off. Its nine native libraries matched the fresh
source build used for the intermediate tests.

The owner confirmed DLC garb models rendered on the intermediate source-built
test APK; [Cosmocrator is shown in the source-build screenshot](images/source-build-dlc-thor.png).
The final APK's check establishes its startup and native readiness; the earlier
`.ctbeta` state/model checks retain their separate scope. It does not add combat
HP/Fast Kill, EP-spending, selected-item-write or advancing day-clock tests. The
isolated test app was removed afterward, preserving the owner's working APK and
existing saves.

A separate, earlier modified APK has historical player confirmation of Infinite
Health/Fast Kill toggling correctly in combat, plus bounded checks for Gil, EP,
ATB and selected-item changes. Those results belong to that implementation.
Other regions/title updates, the advancing day clock and exhaustive DLC battle
abilities/progression remain untested; archive parsing or an earlier model
appearance check does not establish all of those behaviors.

Useful contributor checks, from the repository root unless shown otherwise:

```sh
python -I tests/host/check_cheat_bits.py .
g++ -std=c++20 -O1 -Wall -Wextra -Werror -pthread -Isrc \
    tests/host/test_lr_ct.cpp src/lr_ct.cpp -o out/test_lr_ct
./out/test_lr_ct
cd android
./gradlew --no-daemon --console=plain -PlrSkipNativeCheck=true :app:testDebugUnitTest
```

Create `out/` first and use the configured Android SDK and SDL Java inputs. The
Java-only option skips native-library packaging checks; it does not produce a
qualified playable APK.
