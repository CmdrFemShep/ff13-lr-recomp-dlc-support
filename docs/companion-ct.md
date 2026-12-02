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

The new source port has passed the Android host suite: **70 passed, 4 skipped,
0 failed**, including **10 CT tests**. Synthetic sparse-memory engine tests passed
for default-off behavior, bounds, invalid selections, enemy-only writes, ATB
restoration and quantity transactions. The engine and exact JNI bridge source
linked for Android arm64 with no undefined symbols; the exact frame-adapter
source compiled with the NDK. These are component checks.

A complete ReXGlue/game/APK build was not run because the isolated checkout lacks
the generated game and SDK build inputs. No APK from this source port was deployed
or qualified on a device.

A separate, earlier APK has historical player confirmation of Infinite Health
and Fast Kill toggling correctly in battle, plus bounded state checks for Gil,
EP, the ATB flag and selected-item changes. Those results establish the earlier
implementation's behavior; they do not establish device behavior of this new
source build. An advancing day-clock Freeze Timer check was explicitly deferred.
The earlier outfit appearance check does not certify every DLC battle ability.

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
