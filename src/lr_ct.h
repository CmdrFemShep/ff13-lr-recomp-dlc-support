// Optional companion cheat panel. No SDK/JNI dependency: the same engine is host-tested.
#pragma once

#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <deque>
#include <mutex>
#include <optional>
#include <string>
#include <utility>

namespace lrct {
constexpr int kFastKill = 8;
constexpr int kInfiniteAtb = 16;
constexpr int kInfiniteGil = 32;
constexpr int kSelectedItem = 64;  // capability, never a persistent switch
constexpr int kFlagMask = kFastKill | kInfiniteAtb | kInfiniteGil;

// Callbacks reject unmapped/unwritable ranges instead of dereferencing arbitrary guest pointers.
// All addresses remain 64-bit until checked, including pointer + offset calculations.
struct Memory {
  void* context;
  bool (*read)(void*, uint64_t, void*, size_t);
  bool (*write)(void*, uint64_t, const void*, size_t);
  bool Read(uint64_t address, void* out, size_t bytes) const;
  bool U32(uint64_t address, uint32_t& out) const;
  bool U16(uint64_t address, uint32_t& out) const;
  bool Store32(uint64_t address, uint32_t value) const;
  bool Store16(uint64_t address, uint32_t value) const;
};

struct Selection {
  uint32_t record = 0, index = 0, quantity = 0, context = 0, maximum = 0;
  std::array<char, 16> id{};
  bool SameItem(const Selection& other) const;
};

class Engine {
 public:
  void SetFlags(int flags) { flags_.store(flags & kFlagMask); }
  int Capabilities() const { return capabilities_.load(); }
  std::string Status() const;
  // Called once per game frame. UI/JNI methods only touch snapshots and queues.
  void Frame(const Memory& memory, uint32_t battle_target);
  std::string SelectionText() const;
  int QueueQuantity(int quantity);  // >0 token, 0 rejection (QuantityResult(0) explains why)
  std::optional<std::string> QuantityResult(int token) const;  // nullopt = still queued

 private:
  void Apply(const Memory& memory, uint32_t battle_target, int flags);
  mutable std::mutex mutex_;
  std::atomic<int> flags_{0}, capabilities_{0};
  bool owns_atb_ = false;
  uint32_t original_atb_bit_ = 0;
  uint64_t frames_ = 0;
  Selection selection_{}, pending_{};
  bool has_selection_ = false;
  int pending_token_ = 0, next_token_ = 0;
  std::string rejection_ = "Highlight an owned item in Inventory first.";
  std::deque<std::pair<int, std::string>> results_;
};

Engine& GetEngine();
}  // namespace lrct

// SDK adapter in lr_hooks.cpp; uses the existing companion battle-window lifetime hook.
void LrCtGameFrame(uint8_t* base);
