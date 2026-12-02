#include "lr_ct.h"

#include <cstring>
#include <limits>

namespace lrct {
namespace {
bool Range(uint64_t address, size_t bytes) {
  return address >= 0x10000 && address < 0x100000000ull && bytes &&
         bytes <= 0x100000000ull - address;
}
bool Party(const Memory& m, uint32_t& party) {
  uint32_t owner = 0, ep = 0, maximum = 0;
  return m.U32(0x8315817C, party) && party && m.U32(0x8312F808, owner) && owner &&
         uint64_t(owner) + 0x38 == party && m.U32(uint64_t(party) + 0x2850, ep) &&
         m.U32(uint64_t(party) + 0x2854, maximum) && maximum && maximum <= 100000 && ep <= maximum;
}
bool Id(const std::array<char, 16>& id, bool recovery) {
  const auto* end = static_cast<const char*>(std::memchr(id.data(), 0, id.size()));
  if (!end || end == id.data()) return false;
  for (const char* c = id.data(); c != end; ++c) if (*c < 32 || *c > 126) return false;
  return !std::strncmp(id.data(), "it_", 3) ||
         (!recovery && (!std::strncmp(id.data(), "mat_", 4) || !std::strncmp(id.data(), "key_", 4)));
}
bool BagItem(const Memory& m, uint32_t bag, uint32_t index, bool recovery, Selection& out) {
  uint32_t vt = 0, capacity = 0, start = 0, end = 0, stackable = 0, count = 0;
  const uint64_t b = bag;
  if (!bag || !m.U32(b, vt) || vt != 0x82180414 || !m.U32(b + 0x28, capacity) || !capacity ||
      capacity > (recovery ? 12u : 1000u) || index >= capacity ||
      !m.U32(b + 0x34, start) || !start || !m.U32(b + 0x30, end) ||
      uint64_t(start) + capacity * 24u > end || uint64_t(end) > uint64_t(start) + 1024u * 24u ||
      (!recovery && (!m.U32(b + 0x4C, stackable) || stackable > 1))) return false;
  const uint64_t record = uint64_t(start) + index * 24u;
  std::array<char, 16> id{};
  if (!Range(record, 24) || !m.Read(record, id.data(), id.size()) || !Id(id, recovery) ||
      !m.U16(record + 18, count) || !count || count > (stackable ? 99u : 1u)) return false;
  out = {uint32_t(record), index, count, recovery ? 0u : 1u, stackable ? 99u : 1u, id};
  return true;
}
// Original GuiMainItemMenu/GuiBattleItemMenu selection paths. Equipment, synthetic rows,
// unowned records, stale lists and malformed bags never become writable selections.
bool Selected(const Memory& m, Selection& out) {
  uint32_t party = 0, manager = 0, node = 0;
  if (!Party(m, party) || !m.U32(0x831203AC, manager) || !manager ||
      !m.U32(uint64_t(manager) + 2032, node)) return false;
  for (unsigned visited = 0; node && visited < 256; ++visited) {
    uint32_t vt = 0, next = 0;
    const uint64_t n = node;
    if (!m.U32(n, vt) || !m.U32(n + 16, next)) return false;
    if (vt == 0x8211E548 || vt == 0x82135EB8) {
      const bool recovery = vt == 0x82135EB8;
      char tag[32]{};
      uint32_t list = 0, list_vt = 0, index = 0, bag = 0;
      if (!m.Read(n + 48, tag, 31) || std::strcmp(tag, recovery ? "#BattleItemMenu" : "#MainItemMenu") ||
          !m.U32(n + (recovery ? 0xB4 : 0xC0), list) || !list || !m.U32(list, list_vt) ||
          list_vt != (recovery ? 0x82136070u : 0x8211E858u)) return false;
      const uint64_t l = list;
      if (recovery) {
        if (!m.U32(l + 0x120, index) || uint64_t(party) + 0x13A0 > UINT32_MAX) return false;
        bag = party + 0x13A0;
      } else {
        uint32_t type = 0, visible = 0, flags = 0;
        uint8_t special = 0;
        if (!m.U32(l + 0x200, type) || !m.U32(l + 0x204, visible) || !visible || visible > 1000 ||
            !m.U32(l + 0x24C, index) || index >= visible || !m.U32(l + 0x218, flags) ||
            !m.Read(l + 0x214, &special, 1) || ((flags & 0x08000000u) && special != 0xFFu) ||
            (type != 0 && type != 3 && type != 4 && type != 7) ||
            !m.U32(uint64_t(party) + 0x1760 + type * 4, bag)) return false;
      }
      return BagItem(m, bag, index, recovery, out);
    }
    if (next == node) return false;
    node = next;
  }
  return false;
}
std::string Label(const Selection& s) {
  if (!std::strcmp(s.id.data(), "it_potion")) return "Potion";
  if (!std::strcmp(s.id.data(), "mat_z_019")) return "Poisonous Sting";
  if (!std::strcmp(s.id.data(), "mat_z_002")) return "Niblet Hairball";
  return s.id.data();
}
bool Enemy(uint32_t spec) {
  return spec >> 24 == 'm' && ((spec >> 16) & 255) >= '0' && ((spec >> 16) & 255) <= '9' &&
         ((spec >> 8) & 255) >= '0' && ((spec >> 8) & 255) <= '9' &&
         (spec & 255) >= '0' && (spec & 255) <= '9';
}
}  // namespace

bool Memory::Read(uint64_t a, void* out, size_t n) const {
  return out && read && Range(a, n) && read(context, a, out, n);
}
bool Memory::U32(uint64_t a, uint32_t& out) const {
  uint8_t bytes[4];
  if ((a & 3) || !Read(a, bytes, 4)) return false;
  out = uint32_t(bytes[0]) << 24 | uint32_t(bytes[1]) << 16 | uint32_t(bytes[2]) << 8 | bytes[3];
  return true;
}
bool Memory::U16(uint64_t a, uint32_t& out) const {
  uint8_t bytes[2];
  if ((a & 1) || !Read(a, bytes, 2)) return false;
  out = uint32_t(bytes[0]) << 8 | bytes[1];
  return true;
}
bool Memory::Store32(uint64_t a, uint32_t value) const {
  const uint8_t bytes[4] = {uint8_t(value >> 24), uint8_t(value >> 16), uint8_t(value >> 8), uint8_t(value)};
  return !(a & 3) && write && Range(a, 4) && write(context, a, bytes, 4);
}
bool Memory::Store16(uint64_t a, uint32_t value) const {
  const uint8_t bytes[2] = {uint8_t(value >> 8), uint8_t(value)};
  return !(a & 1) && value <= 65535 && write && Range(a, 2) && write(context, a, bytes, 2);
}
bool Selection::SameItem(const Selection& b) const {
  return record == b.record && index == b.index && context == b.context && id == b.id;
}

void Engine::Apply(const Memory& m, uint32_t battle_target, int flags) {
  uint32_t value = 0;
  if ((flags & kFastKill) && battle_target && m.U32(battle_target, value) && value == 0x8210BCB0) {
    uint32_t global = 0, table = 0;
    if (m.U32(0x830D839C, global) && global && m.U32(uint64_t(global) + 0x154, table) && table) {
      for (uint32_t i = 0; i < 24; ++i) {
        uint32_t actor = 0, vt = 0, spec = 0, hp = 0, copy = 0, maximum = 0;
        if (!m.U32(uint64_t(table) + i * 4, actor) || !actor) continue;
        const uint64_t a = actor;
        if (!m.U32(a, vt) || vt != 0x8203BAB0 || !m.U32(a + 0x23B8, spec) || !Enemy(spec) ||
            !m.U32(a + 0x2F0, hp) || !m.U32(a + 0x318, copy) || !m.U32(a + 0x394, maximum) ||
            !maximum || maximum > 1000000000u || hp <= 1 || hp > maximum) continue;
        if (m.Store32(a + 0x2F0, 1) && copy == hp) m.Store32(a + 0x318, 1);
      }
    }
  }
  if (flags & kInfiniteGil) {
    uint32_t party = 0, gil = 0;
    if (Party(m, party) && m.U32(uint64_t(party) + 0x2814, gil) && gil < 999999999u)
      m.Store32(uint64_t(party) + 0x2814, 999999999u);
  }
  if ((flags & kInfiniteAtb) || owns_atb_) {
    uint32_t code = 0, atb = 0;
    if (m.U32(0x82667478, code) && code == 0x506BF800 && m.U32(0x831153C4, atb)) {
      if (flags & kInfiniteAtb) {
        // Acquire ownership only after a successful write. Never erase other flag bits.
        if (m.Store32(0x831153C4, atb | 0x80000000u) && !owns_atb_) {
          original_atb_bit_ = atb & 0x80000000u;
          owns_atb_ = true;
        }
      } else if (m.Store32(0x831153C4, (atb & 0x7FFFFFFFu) | original_atb_bit_)) {
        owns_atb_ = false;
      }
    }
  }
}

void Engine::Frame(const Memory& m, uint32_t battle_target) {
  // Fail closed until both verified USA guest instruction signatures are present.
  // These are PPC guest instructions, not ARM64 host prologues or ASLR-dependent offsets.
  uint32_t gil_code = 0, atb_code = 0;
  const bool supported = m.U32(0x82914288, gil_code) && gil_code == 0x806B284C &&
                         m.U32(0x82667478, atb_code) && atb_code == 0x506BF800;
  capabilities_.store(supported ? kFlagMask | kSelectedItem : 0);
  if (!supported) {
    std::lock_guard lock(mutex_);
    has_selection_ = false;
    if (pending_token_) {
      results_.emplace_back(pending_token_, "Game state unavailable; no quantity changed.");
      if (results_.size() > 16) results_.pop_front();
      pending_token_ = 0;
    }
    return;
  }
  Apply(m, battle_target, flags_.load());
  Selection pending;
  int token;
  {
    std::lock_guard lock(mutex_);
    token = pending_token_;
    pending = pending_;
  }
  Selection selected;
  if (token || (frames_++ % 6) == 0) {
    const bool valid = Selected(m, selected);
    std::string result;
    if (token) {
      if (!valid || !selected.SameItem(pending) || pending.quantity < 1 || pending.quantity > selected.maximum)
        result = "Selection changed; no quantity changed.";
      else if (m.Store16(uint64_t(selected.record) + 18, pending.quantity)) {
        selected.quantity = pending.quantity;
        result = "Set " + Label(selected) + " to " + std::to_string(selected.quantity) +
                 ". Reopen the item list to refresh its displayed count.";
      } else result = "Item is no longer writable; no quantity changed.";
    }
    std::lock_guard lock(mutex_);
    has_selection_ = valid;
    selection_ = selected;
    if (token) {
      results_.emplace_back(token, result);
      if (results_.size() > 16) results_.pop_front();
      pending_token_ = 0;
    }
  }
}

std::string Engine::Status() const {
  return Capabilities() ? "Cheats available for the supported USA game." :
                          "Waiting for the supported USA game; extended cheats are disabled.";
}
std::string Engine::SelectionText() const {
  std::lock_guard lock(mutex_);
  if (!has_selection_) return "Highlight an owned item in Inventory.";
  return Label(selection_) + " — slot " + std::to_string(selection_.index + 1) + ", quantity " +
         std::to_string(selection_.quantity) + (selection_.maximum == 1 ? " (individual slot; maximum 1)." : ".");
}
int Engine::QueueQuantity(int quantity) {
  std::lock_guard lock(mutex_);
  if (quantity < 1 || quantity > 99) rejection_ = "Choose a quantity from 1 to 99.";
  else if (!(Capabilities() & kSelectedItem) || !has_selection_) rejection_ = "Highlight an owned item in Inventory first.";
  else if (uint32_t(quantity) > selection_.maximum) rejection_ = "This item uses individual slots; its maximum is 1.";
  else if (pending_token_) rejection_ = "A quantity change is already queued.";
  else if (next_token_ == std::numeric_limits<int>::max()) rejection_ = "Restart the game before another quantity change.";
  else {
    pending_ = selection_;
    pending_.quantity = uint32_t(quantity);
    pending_token_ = ++next_token_;
    return pending_token_;
  }
  return 0;
}
std::optional<std::string> Engine::QuantityResult(int token) const {
  std::lock_guard lock(mutex_);
  if (token <= 0) return rejection_;
  if (token == pending_token_) return std::nullopt;
  for (const auto& result : results_) if (result.first == token) return result.second;
  return "Quantity request expired; no additional change was made.";
}
Engine& GetEngine() { static Engine engine; return engine; }
}  // namespace lrct
