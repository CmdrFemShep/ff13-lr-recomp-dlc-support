// Synthetic sparse guest memory only; no game data or 4 GiB mapping is needed.
#include "lr_ct.h"

#include <cstdio>
#include <cstring>
#include <map>
#include <vector>

static int failures;
#define CHECK(x) do { if (!(x)) { std::printf("FAIL line %d: %s\n", __LINE__, #x); ++failures; } } while (0)

struct Fixture {
  std::map<uint64_t, uint8_t> bytes;
  std::vector<std::pair<uint64_t, size_t>> writes;
  bool deny_writes = false;
  lrct::Engine engine;
  lrct::Memory memory{this,
      [](void* p, uint64_t a, void* out, size_t n) {
        auto& f = *static_cast<Fixture*>(p);
        for (size_t i = 0; i < n; ++i) if (!f.bytes.count(a + i)) return false;
        for (size_t i = 0; i < n; ++i) static_cast<uint8_t*>(out)[i] = f.bytes.at(a + i);
        return true;
      },
      [](void* p, uint64_t a, const void* in, size_t n) {
        auto& f = *static_cast<Fixture*>(p);
        if (f.deny_writes) return false;
        for (size_t i = 0; i < n; ++i) if (!f.bytes.count(a + i)) return false;
        for (size_t i = 0; i < n; ++i) f.bytes[a + i] = static_cast<const uint8_t*>(in)[i];
        f.writes.emplace_back(a, n);
        return true;
      }};
  void Word(uint64_t a, uint32_t v) {
    bytes[a] = uint8_t(v >> 24); bytes[a + 1] = uint8_t(v >> 16);
    bytes[a + 2] = uint8_t(v >> 8); bytes[a + 3] = uint8_t(v);
  }
  void Text(uint64_t a, const char* s, size_t n) {
    for (size_t i = 0; i < n; ++i) bytes[a + i] = 0;
    for (size_t i = 0; i < std::strlen(s) && i < n; ++i) bytes[a + i] = uint8_t(s[i]);
  }
  uint32_t Read(uint64_t a) { uint32_t v = 0; CHECK(memory.U32(a, v)); return v; }
  void Supported() { Word(0x82914288, 0x806B284C); Word(0x82667478, 0x506BF800); }
  void Party() {
    Word(0x8315817C, 0x200038); Word(0x8312F808, 0x200000);
    Word(0x202888, 2660); Word(0x20288C, 10000); Word(0x20284C, 3120);
  }
  static constexpr uint32_t kRecord = 0x700000;
  void Item(bool stackable = true) {
    Supported(); Party();
    Word(0x831203AC, 0x300000); Word(0x300000 + 2032, 0x400000);
    Word(0x400000, 0x8211E548); Word(0x400010, 0);
    Text(0x400030, "#MainItemMenu", 31); Word(0x4000C0, 0x500000);
    Word(0x500000, 0x8211E858); Word(0x500200, 3); Word(0x500204, 1);
    Word(0x50024C, 0); Word(0x500218, 0); bytes[0x500214] = 0;
    Word(0x200038 + 0x1760 + 3 * 4, 0x600000);
    Word(0x600000, 0x82180414); Word(0x600028, 1); Word(0x600034, kRecord);
    Word(0x600030, kRecord + 24); Word(0x60004C, stackable ? 1 : 0);
    Text(kRecord, "mat_z_019", 16); Word(kRecord + 16, stackable ? 0xABCD0002 : 0xABCD0001);
    Word(kRecord + 20, 0x12345678);
  }
};

static void MemoryGuards() {
  Fixture f;
  uint32_t value = 0;
  f.Word(0x10000, 0x12345678);
  CHECK(f.memory.U32(0x10000, value) && value == 0x12345678);
  CHECK(!f.memory.U32(0x10001, value));
  CHECK(!f.memory.U32(0xFFFFFFFFull, value));
  CHECK(!f.memory.U32(0x100010000ull, value));
  CHECK(!f.memory.Store16(0x10001, 9));
  CHECK(!f.memory.Store16(0x10000, 65536));
  CHECK(!f.memory.Store32(0, 9));
  CHECK(!f.memory.Store32(0x20000, 9));
  CHECK(f.writes.empty());
  // Requested flags alone cannot enable unknown builds.
  f.engine.SetFlags(127); f.engine.Frame(f.memory, 0);
  CHECK(f.engine.Capabilities() == 0 && f.writes.empty());
  CHECK(f.engine.QueueQuantity(99) == 0);
}
static void AtbAndGil() {
  Fixture f; f.Supported(); f.Party(); f.Word(0x831153C4, 0x123);
  f.engine.Frame(f.memory, 0); CHECK(f.writes.empty()); // defaults off
  f.engine.SetFlags(lrct::kInfiniteAtb | lrct::kInfiniteGil);
  f.engine.Frame(f.memory, 0);
  CHECK(f.Read(0x831153C4) == 0x80000123); CHECK(f.Read(0x20284C) == 999999999);
  f.Word(0x831153C4, 0x80000456); // other engine flags changed while enabled
  f.engine.SetFlags(0); f.engine.Frame(f.memory, 0);
  CHECK(f.Read(0x831153C4) == 0x456); CHECK(f.Read(0x20284C) == 999999999);
  f.Word(0x20284C, 50); f.engine.Frame(f.memory, 0); CHECK(f.Read(0x20284C) == 50);
  // If the engine already had its debug flag on, disabling CT preserves it.
  f.Word(0x831153C4, 0x80000099);
  f.engine.SetFlags(lrct::kInfiniteAtb); f.engine.Frame(f.memory, 0);
  f.engine.SetFlags(0); f.engine.Frame(f.memory, 0); CHECK(f.Read(0x831153C4) == 0x80000099);
  // A wrapped/mismatched party pointer must not address low guest memory.
  f.Word(0x8312F808, 0xFFFFFFF8); f.Word(0x8315817C, 0x30);
  f.engine.SetFlags(lrct::kInfiniteGil); f.writes.clear(); f.engine.Frame(f.memory, 0);
  CHECK(f.writes.empty());
}
static void EnemiesOnly() {
  Fixture f; f.Supported(); f.Word(0x810000, 0x8210BCB0);
  f.Word(0x830D839C, 0x820000); f.Word(0x820154, 0x830000);
  for (uint32_t i = 0; i < 24; ++i) f.Word(0x830000 + i * 4, 0);
  const uint32_t actors[] = {0x840000, 0x850000, 0x860000, 0x870000};
  const uint32_t specs[] = {0x70633030, 0x6D323933, 0x6D616263, 0x6D333030};
  for (unsigned i = 0; i < 4; ++i) {
    f.Word(0x830000 + i * 4, actors[i]); f.Word(actors[i], 0x8203BAB0);
    f.Word(actors[i] + 0x23B8, specs[i]); f.Word(actors[i] + 0x2F0, i == 3 ? 0 : 100);
    f.Word(actors[i] + 0x318, 100); f.Word(actors[i] + 0x394, 200);
  }
  f.engine.SetFlags(lrct::kFastKill); f.engine.Frame(f.memory, 0); CHECK(f.writes.empty());
  f.engine.Frame(f.memory, 0x810000);
  CHECK(f.Read(actors[0] + 0x2F0) == 100); CHECK(f.Read(actors[1] + 0x2F0) == 1);
  CHECK(f.Read(actors[1] + 0x318) == 1); CHECK(f.Read(actors[2] + 0x2F0) == 100);
  CHECK(f.Read(actors[3] + 0x2F0) == 0); CHECK(f.writes.size() == 2);
  f.engine.SetFlags(0); f.Word(actors[1] + 0x2F0, 90); f.engine.Frame(f.memory, 0x810000);
  CHECK(f.Read(actors[1] + 0x2F0) == 90);
}
static void Quantities() {
  Fixture f; f.Item(); f.engine.Frame(f.memory, 0);
  CHECK(f.engine.SelectionText().find("Poisonous Sting") != std::string::npos);
  CHECK(f.engine.QueueQuantity(0) == 0); CHECK(f.engine.QueueQuantity(100) == 0);
  int token = f.engine.QueueQuantity(99); CHECK(token > 0);
  CHECK(!f.engine.QuantityResult(token)); CHECK(f.writes.empty());
  CHECK(f.engine.QueueQuantity(50) == 0); // single queued transaction
  auto before = f.bytes;
  f.engine.Frame(f.memory, 0);
  CHECK(f.engine.QuantityResult(token)->find("to 99") != std::string::npos);
  CHECK(f.Read(Fixture::kRecord + 16) == 0xABCD0063);
  CHECK(f.writes.size() == 1 && f.writes[0].first == Fixture::kRecord + 18 && f.writes[0].second == 2);
  before[Fixture::kRecord + 19] = 99; CHECK(before == f.bytes); // no IDs/flags/padding changed
  token = f.engine.QueueQuantity(2); f.engine.Frame(f.memory, 0);
  CHECK(f.Read(Fixture::kRecord + 16) == 0xABCD0002);
  // Selection moves after UI request: no writes to the previous or replacement slot.
  token = f.engine.QueueQuantity(99); f.Text(Fixture::kRecord, "mat_z_002", 16);
  f.writes.clear(); f.engine.Frame(f.memory, 0);
  CHECK(f.writes.empty()); CHECK(f.engine.QuantityResult(token)->find("Selection changed") != std::string::npos);
  token = f.engine.QueueQuantity(50); f.Word(0x400000, 0); // menu closed after request
  f.engine.Frame(f.memory, 0); CHECK(f.writes.empty()); CHECK(f.engine.QuantityResult(token).has_value());
  CHECK(f.engine.QueueQuantity(50) == 0);
  Fixture single; single.Item(false); single.engine.Frame(single.memory, 0);
  CHECK(single.engine.QueueQuantity(99) == 0); CHECK(single.engine.QueueQuantity(1) > 0);
  // A queued request loses qualification if the supported instructions disappear.
  Fixture lost; lost.Item(); lost.engine.Frame(lost.memory, 0);
  token = lost.engine.QueueQuantity(99); lost.Word(0x82914288, 0);
  lost.engine.Frame(lost.memory, 0);
  CHECK(lost.writes.empty()); CHECK(lost.engine.QuantityResult(token)->find("unavailable") != std::string::npos);
  // Recovery items have the original inline bag and selection path, maximum one.
  Fixture recovery; recovery.Supported(); recovery.Party();
  recovery.Word(0x831203AC, 0x300000); recovery.Word(0x300000 + 2032, 0x400000);
  recovery.Word(0x400000, 0x82135EB8); recovery.Word(0x400010, 0);
  recovery.Text(0x400030, "#BattleItemMenu", 31); recovery.Word(0x4000B4, 0x500000);
  recovery.Word(0x500000, 0x82136070); recovery.Word(0x500120, 0);
  const uint32_t bag = 0x200038 + 0x13A0;
  recovery.Word(bag, 0x82180414); recovery.Word(bag + 0x28, 1);
  recovery.Word(bag + 0x34, Fixture::kRecord); recovery.Word(bag + 0x30, Fixture::kRecord + 24);
  recovery.Text(Fixture::kRecord, "it_potion", 16); recovery.Word(Fixture::kRecord + 16, 0xABCD0001);
  recovery.engine.Frame(recovery.memory, 0);
  CHECK(recovery.engine.SelectionText().find("Potion") != std::string::npos);
  CHECK(recovery.engine.QueueQuantity(99) == 0);
  token = recovery.engine.QueueQuantity(1); CHECK(token > 0); recovery.engine.Frame(recovery.memory, 0);
  CHECK(recovery.engine.QuantityResult(token)->find("Set Potion") != std::string::npos);
}
static void InvalidSelections() {
  const std::pair<uint64_t, uint32_t> invalid[] = {
    {0x600028, 1001}, {0x600030, Fixture::kRecord + 23}, {0x600034, 0xFFFFFFF0},
    {0x500200, 1}, {0x50024C, 1}, {0x500218, 0x08000000}, {0x400010, 0x400000},
    {0x600000, 0xDEADBEEF}, {0x8312F808, 0xFFFFFFF8}
  };
  for (const auto& bad : invalid) {
    Fixture f; f.Item();
    if (bad.first == 0x400010) f.Word(0x400000, 0x12345678); // unrecognized cyclic menu node
    f.Word(bad.first, bad.second); f.engine.Frame(f.memory, 0);
    CHECK(f.engine.QueueQuantity(20) == 0); CHECK(f.writes.empty());
  }
  Fixture f; f.Item(); f.Text(Fixture::kRecord, "not_an_item", 16);
  f.engine.Frame(f.memory, 0); CHECK(f.engine.QueueQuantity(20) == 0);
}
int main() {
  MemoryGuards(); AtbAndGil(); EnemiesOnly(); Quantities(); InvalidSelections();
  std::printf("test_lr_ct: %s (%d failures)\n", failures ? "FAIL" : "PASS", failures);
  return failures ? 1 : 0;
}
