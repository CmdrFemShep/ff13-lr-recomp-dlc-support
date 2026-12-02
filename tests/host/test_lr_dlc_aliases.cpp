// Synthetic data only. No game, DLC, SDK or phone dependency.
#include "lr_dlc_aliases.h"
#include <cstdio>
#include <stdexcept>

namespace fs = std::filesystem;
using namespace lr_dlc_aliases;
static int failures = 0;
#define CHECK(v) do { if (!(v)) { std::printf("FAIL line %d: %s\n", __LINE__, #v); ++failures; } } while (0)
constexpr Build kUsa{0x5351081B, 0x4A99274C, 8, false};
struct Fixture {
  fs::path base, root;
  Fixture() {
    base = fs::absolute("out/test_lr_dlc_aliases").lexically_normal();
    fs::create_directories(base);
    root = base / ("case-" + detail::Nonce());
    if (!fs::create_directory(root)) throw std::runtime_error("exclusive fixture creation failed");
  }
  ~Fixture() {
    // Only this newly-created generated child; never a supplied path or real content root.
    if (fs::canonical(root).parent_path() == fs::canonical(base) &&
        root.filename().string().starts_with("case-")) fs::remove_all(root);
  }
  fs::path directory(const Pack& p) const {
    return root / "0000000000000000/5351081B/00000002" / p.folder;
  }
};
static void write(const fs::path& path, uintmax_t bytes, char value = 'x') {
  fs::create_directories(path.parent_path());
  std::ofstream out(path, std::ios::binary);
  std::array<char, 64 * 1024> b{}; b.fill(value);
  while (bytes) {
    auto n = std::min<uintmax_t>(bytes, b.size());
    out.write(b.data(), static_cast<std::streamsize>(n)); bytes -= n;
  }
  if (!out) throw std::runtime_error("synthetic fixture write failed");
}
static void pack(Fixture& f, const Pack& p) {
  auto d = f.directory(p); fs::create_directories(d);
  std::ofstream id(d / "identifier", std::ios::binary); id.write(p.id, 7); id.put('\0'); id.put('\0'); id.close();
  for (size_t i = 0; i < 4; ++i) write(d / Name(p, i, 'e'), p.lengths[i], char('a' + i));
}
static bool no_aliases(const fs::path& d, const Pack& p) {
  for (size_t i = 0; i < 4; ++i) if (fs::exists(d / Name(p, i, 'u'))) return false;
  return true;
}
static void all36_and_idempotence() {
  Fixture f;
  for (auto& p : kPacks) pack(f, p);
  auto unknown = f.root / "0000000000000000/5351081B/00000002/UNKNOWN";
  write(unknown / "filelist_p0000010img_e.x360.bin", 1336);
  auto header = f.root / "0000000000000000/5351081B/Headers/00000002/keep.header";
  auto save = f.root / "0000000000000000/5351081B/00000001/keep/APP.DAT";
  write(header, 19); write(save, 23);
  auto r = Prepare(f.root, kUsa); CHECK(r.created == 36 && r.errors == 0 && r.preserved == 0);
  uintmax_t total = 0;
  for (auto& p : kPacks) for (size_t i = 0; i < 4; ++i) {
    total += p.lengths[i];
    CHECK(detail::Equal(f.directory(p) / Name(p, i, 'e'), f.directory(p) / Name(p, i, 'u'), p.lengths[i]));
  }
  CHECK(total == 43956264);
  r = Prepare(f.root, kUsa); CHECK(r.created == 0 && r.preserved == 36 && r.errors == 0);
  CHECK(!fs::exists(unknown / "filelist_p0000010img_u.x360.bin"));
  CHECK(fs::file_size(header) == 19 && fs::file_size(save) == 23);
}
static void missing_bad_length_and_identifier() {
  for (int kind = 0; kind < 3; ++kind) {
    Fixture f; const auto& p = kPacks[0]; pack(f, p); auto d = f.directory(p);
    if (kind == 0) fs::remove(d / Name(p, 3, 'e'));
    if (kind == 1) write(d / Name(p, 2, 'e'), 17);
    if (kind == 2) write(d / "identifier", 9, '0');
    auto r = Prepare(f.root, kUsa); CHECK(r.created == 0 && r.errors > 0); CHECK(no_aliases(d, p));
    for (auto& e : fs::directory_iterator(d)) CHECK(!e.path().filename().string().starts_with(".lr-usa-alias-"));
  }
}
static void existing_u_wins_and_publish_race() {
  Fixture f; const auto& p = kPacks[0]; pack(f, p); auto d = f.directory(p);
  auto target = d / Name(p, 0, 'u'); write(target, 1, 'U');
  auto r = Prepare(f.root, kUsa); CHECK(r.created == 3 && r.preserved == 1 && r.errors == 0);
  CHECK(fs::file_size(target) == 1); std::ifstream in(target); CHECK(in.get() == 'U');
  auto temp = d / "synthetic-publish.tmp"; write(temp, 4, 'T');
  CHECK(detail::PublishNoReplace(temp, target) == detail::Publish::exists);
  CHECK(fs::file_size(target) == 1 && fs::file_size(temp) == 4);
  detail::Pending conflict{d / Name(p, 0, 'e'), temp, target, {p.lengths[0], fs::last_write_time(d / Name(p, 0, 'e'))}};
  CHECK(!detail::CopyExclusive(conflict) && !conflict.owned); CHECK(fs::file_size(temp) == 4);
  CHECK(detail::RemoveOwnedTemp(conflict)); CHECK(fs::file_size(temp) == 4);
  auto short_source = d / "synthetic-short.bin"; write(short_source, 65537);
  detail::Pending partial{short_source, d / "synthetic-partial.tmp", d / "unused-target",
                          {131072, fs::last_write_time(short_source)}};
  CHECK(!detail::CopyExclusive(partial) && partial.owned);
  CHECK(fs::file_size(partial.temp) == 65536);
  CHECK(detail::RemoveOwnedTemp(partial) && !fs::exists(partial.temp));
}
static void build_path_and_links() {
  Fixture f; const auto& p = kPacks[0]; pack(f, p);
  for (auto b : {Build{0, kUsa.media, 8, false}, Build{kUsa.title, 0, 8, false},
                 Build{kUsa.title, kUsa.media, 9, false}, Build{kUsa.title, kUsa.media, 8, true}}) {
    auto r = Prepare(f.root, b); CHECK(r.unsupported_build && !r.created);
  }
  CHECK(Prepare(fs::path("relative"), kUsa).errors > 0);
  CHECK(Prepare(f.root / "..", kUsa).errors > 0);
  auto source = f.directory(p) / Name(p, 0, 'e'); auto moved = f.root / "outside.bin";
  fs::rename(source, moved); std::error_code ec; fs::create_symlink(moved, source, ec);
  if (!ec && fs::is_symlink(fs::symlink_status(source))) {
    auto r = Prepare(f.root, kUsa); CHECK(r.created == 0 && r.errors > 0);
    CHECK(no_aliases(f.directory(p), p));
  } else {
    // MSYS may implement create_symlink by copying the target when native link
    // privileges are unavailable. Such a regular copy is not a link fixture.
    std::printf("SKIP source symlink unavailable or emulated as a regular copy\n");
  }
  fs::remove(source); ec.clear(); fs::create_hard_link(moved, source, ec);
  if (!ec) {
    auto r = Prepare(f.root, kUsa); CHECK(r.created == 0 && r.errors > 0);
    CHECK(no_aliases(f.directory(p), p));
  } else std::printf("SKIP source hard-link creation unavailable\n");
}
int main() {
  all36_and_idempotence(); missing_bad_length_and_identifier();
  existing_u_wins_and_publish_race(); build_path_and_links();
  std::printf("test_lr_dlc_aliases: %s\n", failures ? "FAILED" : "all checks passed");
  return failures ? 1 : 0;
}
