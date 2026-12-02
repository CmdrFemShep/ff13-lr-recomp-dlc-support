// USA retail LR outfit archives use _u names; these owned World packages contain _e.
// Startup-only, additive compatibility aliases. No package/header/license/save edits.
#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <chrono>
#include <cstdint>
#include <exception>
#include <filesystem>
#include <fstream>
#include <functional>
#include <string>
#include <string_view>
#include <system_error>
#include <vector>

#if defined(_WIN32) && !defined(__CYGWIN__)
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#else
#include <cerrno>
#include <fcntl.h>
#include <unistd.h>
#if defined(__linux__)
#include <sys/syscall.h>
#endif
#endif

namespace lr_dlc_aliases {
namespace fs = std::filesystem;
struct Build {
  uint32_t title, media, version;
  bool patched_module;
};
inline bool Supported(Build b) {
  return b.title == 0x5351081B && b.media == 0x4A99274C && b.version == 8 &&
         !b.patched_module;
}
struct Pack {
  const char* folder;
  const char* id;
  // filelist img/scr, white img/scr; exact original extraction lengths.
  std::array<uintmax_t, 4> lengths;
};
inline constexpr std::array<Pack, 9> kPacks{{
    {"83390E42A6FDEE760278559CE66649F64C09101D53", "0000010", {1336, 208, 3696640, 20480}},
    {"9268DFE0E320D8B65CD04BCBF0F78E6B7D28A9BC53", "0000009", {1336, 208, 3723264, 20480}},
    {"D9C56B66F61153F14AFD7CBF7AA31FB6EE0F80E353", "0000003", {1176, 208, 3899392, 10240}},
    {"1BB2B8A929615BAEC25B293625EA2C9B3C8BD62953", "0000004", {1192, 208, 4225024, 10240}},
    {"25094DC649BFF935AE16038B471CF29766C6685C53", "0000001", {1168, 176, 4173824, 6144}},
    {"70B94D3CD7C5CD4A546902087356F279C9DE7B5C53", "0000002", {1176, 208, 4986880, 10240}},
    {"9D8A1D0AD40C07492C01ECCFA6B70D280BF6F6C653", "0000006", {1336, 208, 3684352, 20480}},
    {"92D82C27E5EEAA0CE88929E387E2442FF208425253", "0000016", {2592, 288, 11671552, 20480}},
    {"9251120B48236631B2EEF29B796AEC8FF633EA1C53", "0000012", {1144, 208, 3751936, 10240}},
}};
struct Result {
  unsigned created = 0, preserved = 0, errors = 0;
  bool unsupported_build = false;
};
using Log = std::function<void(std::string_view)>;

inline std::string Name(const Pack& p, size_t index, char region) {
  return std::string(index < 2 ? "filelist_p" : "white_p") + p.id +
         (index % 2 ? "scr_" : "img_") + region + ".x360.bin";
}
namespace detail {
inline fs::file_status Status(const fs::path& p, std::error_code& ec) {
  auto s = fs::symlink_status(p, ec);
  if (ec == std::errc::no_such_file_or_directory) ec.clear();
  return s;
}
// Inspect every directory, including the configured root's ancestors. Never follow
// a user-provided symlink/junction to write aliases in another tree.
inline bool RealDirectories(const fs::path& p) {
  if (!p.is_absolute() || p.lexically_normal() != p) return false;
  std::error_code ec;
  if (fs::canonical(p, ec) != p || ec) return false;
  for (fs::path v = p; !v.empty();) {
    auto s = Status(v, ec);
    if (ec || !fs::is_directory(s) || fs::is_symlink(s)) return false;
    auto parent = v.parent_path();
    if (parent == v) break;
    v = std::move(parent);
  }
  return true;
}
struct Snapshot {
  uintmax_t bytes;
  fs::file_time_type modified;
};
inline bool File(const fs::path& p, uintmax_t length, Snapshot* out = nullptr) {
  std::error_code ec;
  auto s = Status(p, ec);
  if (ec || !fs::is_regular_file(s) || fs::is_symlink(s)) return false;
  if (fs::hard_link_count(p, ec) != 1 || ec || fs::file_size(p, ec) != length || ec)
    return false;
  auto modified = fs::last_write_time(p, ec);
  if (ec) return false;
  if (out) *out = {length, modified};
  return true;
}
inline bool Unchanged(const fs::path& p, const Snapshot& s) {
  Snapshot current{};
  return File(p, s.bytes, &current) && current.modified == s.modified;
}
inline bool Equal(const fs::path& a, const fs::path& b, uintmax_t length) {
  std::ifstream x(a, std::ios::binary), y(b, std::ios::binary);
  std::array<char, 64 * 1024> xb{}, yb{};
  if (!x || !y) return false;
  while (length) {
    auto n = static_cast<std::streamsize>(std::min<uintmax_t>(length, xb.size()));
    x.read(xb.data(), n); y.read(yb.data(), n);
    if (x.gcount() != n || y.gcount() != n ||
        !std::equal(xb.begin(), xb.begin() + n, yb.begin())) return false;
    length -= static_cast<uintmax_t>(n);
  }
  return x.peek() == std::char_traits<char>::eof() &&
         y.peek() == std::char_traits<char>::eof() && !x.bad() && !y.bad();
}
enum class Publish { created, exists, failed };
// std::filesystem::rename may overwrite on POSIX. Never use it here. Native
// no-replace rename is atomic; hard-link publication is a safe fallback on file
// systems that support links. Otherwise fail closed rather than risk overwrite.
inline Publish PublishNoReplace(const fs::path& temp, const fs::path& target) {
#if defined(_WIN32) && !defined(__CYGWIN__)
  if (MoveFileExW(temp.wstring().c_str(), target.wstring().c_str(), MOVEFILE_WRITE_THROUGH))
    return Publish::created;
  auto error = GetLastError();
  if (error == ERROR_FILE_EXISTS || error == ERROR_ALREADY_EXISTS) return Publish::exists;
#elif defined(__linux__) && defined(SYS_renameat2)
  if (syscall(SYS_renameat2, AT_FDCWD, temp.c_str(), AT_FDCWD, target.c_str(), 1u) == 0)
    return Publish::created;  // RENAME_NOREPLACE = 1
  if (errno == EEXIST) return Publish::exists;
  if (errno != ENOSYS && errno != EINVAL && errno != EOPNOTSUPP) return Publish::failed;
#endif
  std::error_code ec;
  fs::create_hard_link(temp, target, ec);
  if (!ec) {
    fs::remove(temp, ec);
    return Publish::created;
  }
  if (ec == std::errc::file_exists) return Publish::exists;
  return Publish::failed;
}
struct Pending {
  fs::path source, temp, target;
  Snapshot snapshot;
  bool owned = false;
};
inline bool RemoveOwnedTemp(const Pending& v) {
  if (!v.owned) return true;
  std::error_code ec;
  fs::remove(v.temp, ec);
  return !ec;
}
// Record ownership immediately after exclusive creation, even when a later
// write/flush fails. A conflicting temp is never considered ours or removed.
inline bool CopyExclusive(Pending& v) {
  std::ifstream source(v.source, std::ios::binary);
  if (!source) return false;
#if defined(_WIN32) && !defined(__CYGWIN__)
  struct Writer {
    HANDLE handle;
    ~Writer() { if (handle != INVALID_HANDLE_VALUE) CloseHandle(handle); }
  } writer{CreateFileW(v.temp.wstring().c_str(), GENERIC_WRITE, 0, nullptr,
                       CREATE_NEW, FILE_ATTRIBUTE_NORMAL, nullptr)};
  if (writer.handle == INVALID_HANDLE_VALUE) return false;
#else
  struct Writer {
    int fd;
    ~Writer() { if (fd >= 0) close(fd); }
  } writer{open(v.temp.c_str(), O_WRONLY | O_CREAT | O_EXCL
#ifdef O_NOFOLLOW
                | O_NOFOLLOW
#endif
                , 0600)};
  if (writer.fd < 0) return false;
#endif
  v.owned = true;
  std::array<char, 64 * 1024> buffer{};
  uintmax_t left = v.snapshot.bytes;
  while (left) {
    const auto n = static_cast<std::streamsize>(std::min<uintmax_t>(left, buffer.size()));
    source.read(buffer.data(), n);
    if (source.gcount() != n) return false;
    size_t written = 0;
    while (written < static_cast<size_t>(n)) {
#if defined(_WIN32) && !defined(__CYGWIN__)
      DWORD count = 0;
      if (!WriteFile(writer.handle, buffer.data() + written,
                     static_cast<DWORD>(n - written), &count, nullptr) || !count) return false;
#else
      auto count = write(writer.fd, buffer.data() + written, static_cast<size_t>(n) - written);
      if (count < 0 && errno == EINTR) continue;
      if (count <= 0) return false;
#endif
      written += static_cast<size_t>(count);
    }
    left -= static_cast<uintmax_t>(n);
  }
  if (source.peek() != std::char_traits<char>::eof() || source.bad()) return false;
#if defined(_WIN32) && !defined(__CYGWIN__)
  return FlushFileBuffers(writer.handle) != 0;
#else
  return fsync(writer.fd) == 0;
#endif
}
inline std::string Nonce() {
  static std::atomic<uint64_t> next{0};
  return std::to_string(std::chrono::steady_clock::now().time_since_epoch().count()) +
         "-" + std::to_string(next.fetch_add(1));
}
}  // namespace detail

// content_root is the SDK's configured user_data_root (not the game data root).
// Call before launching guest threads. Unknown packs and voice data are ignored.
inline Result Prepare(const fs::path& content_root, Build build, const Log& log = {}) {
  Result result;
  if (!Supported(build)) { result.unsupported_build = true; return result; }
  auto error = [&](std::string message) {
    ++result.errors;
    if (log) log(message);
  };
  std::vector<detail::Pending> pending;
  auto cleanup = [&] {
    for (auto& v : pending) {
      if (!detail::RemoveOwnedTemp(v)) error("cannot remove owned alias temporary file");
    }
    pending.clear();
  };
  try {
    if (content_root.empty() || !content_root.is_absolute()) {
      error("configured content root is empty or relative"); return result;
    }
    std::error_code ec;
    auto root_status = detail::Status(content_root, ec);
    if (ec) { error("cannot inspect configured content root"); return result; }
    if (root_status.type() == fs::file_type::not_found) return result;
    if (!detail::RealDirectories(content_root)) {
      error("configured content root has a link or is not canonical"); return result;
    }
    const auto marketplace = content_root / "0000000000000000" / "5351081B" / "00000002";
    auto status = detail::Status(marketplace, ec);
    if (!ec && status.type() == fs::file_type::not_found) return result;
    if (ec || !detail::RealDirectories(marketplace)) {
      error("marketplace directory has a link or cannot be inspected"); return result;
    }
    for (const auto& pack : kPacks) {
      const auto directory = marketplace / pack.folder;
      status = detail::Status(directory, ec);
      if (!ec && status.type() == fs::file_type::not_found) continue;
      if (ec || !detail::RealDirectories(directory)) {
        error(std::string(pack.folder) + ": expected an extracted, non-link package directory");
        continue;
      }
      auto identifier = directory / "identifier";
      std::array<char, 9> id{};
      if (!detail::File(identifier, id.size())) {
        error(std::string(pack.folder) + ": identifier is missing or linked"); continue;
      }
      std::ifstream in(identifier, std::ios::binary);
      if (!in.read(id.data(), id.size()) ||
          std::string_view(id.data(), 7) != pack.id || id[7] != '\0') {
        error(std::string(pack.folder) + ": identifier differs; no aliases generated"); continue;
      }
      bool valid = true;
      for (size_t i = 0; i < pack.lengths.size(); ++i) {
        const auto target = directory / Name(pack, i, 'u');
        status = detail::Status(target, ec);
        if (ec) { error("cannot inspect " + target.filename().string()); valid = false; break; }
        if (status.type() != fs::file_type::not_found) {
          ++result.preserved;  // even a short file, directory or dangling link: never overwrite
          continue;
        }
        const auto source = directory / Name(pack, i, 'e');
        detail::Snapshot snapshot{};
        if (!detail::File(source, pack.lengths[i], &snapshot)) {
          error(Name(pack, i, 'e') + ": missing, linked or unexpected length"); valid = false; break;
        }
        const auto temp = directory / (".lr-usa-alias-" + detail::Nonce() + ".tmp");
        pending.push_back({source, temp, target, snapshot, false});
        if (!detail::CopyExclusive(pending.back())) {
          error("cannot stage " + target.filename().string()); valid = false; break;
        }
        if (!detail::File(temp, pack.lengths[i]) || !detail::Equal(source, temp, pack.lengths[i]) ||
            !detail::Unchanged(source, snapshot)) {
          error("staged copy differs: " + target.filename().string()); valid = false; break;
        }
      }
      if (valid) {
        for (const auto& v : pending) {
          if (!detail::RealDirectories(directory) || !detail::Unchanged(v.source, v.snapshot) ||
              !detail::File(v.temp, v.snapshot.bytes)) { valid = false; break; }
        }
        if (!valid) error(std::string(pack.folder) + ": source or directory changed before publication");
      }
      if (valid) {
        for (const auto& v : pending) {
          const auto published = detail::PublishNoReplace(v.temp, v.target);
          if (published == detail::Publish::created) ++result.created;
          else if (published == detail::Publish::exists) ++result.preserved;
          else error("atomic no-replace publication failed: " + v.target.filename().string());
        }
      }
      cleanup();
    }
  } catch (const std::exception& e) {
    error(std::string("alias preparation stopped: ") + e.what());
    cleanup();
  }
  return result;
}
}  // namespace lr_dlc_aliases
