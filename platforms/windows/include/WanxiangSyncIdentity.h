#pragma once

#include <windows.h>
#include <filesystem>
#include <fstream>
#include <string>
#include <string_view>
#include <vector>
#include <WanxiangUserDictionaries.h>

namespace weasel {

// installation_id is a single child directory name, not a path.
// Reject names that Windows aliases or treats as device files.
inline bool ValidSyncId(const std::wstring& id) {
  if (id.empty() || id.size() > 255 || id.front() == L' ' ||
      id.back() == L' ' || id.back() == L'.' ||
      id.find_first_of(L"\\/:*?\"<>|") != std::wstring::npos)
    return false;
  for (wchar_t c : id)
    if (c < 32) return false;
  auto base = id.substr(0, id.find(L'.'));
  while (!base.empty() && base.back() == L' ') base.pop_back();
  const auto equal = [&](const wchar_t* name) {
    return CompareStringOrdinal(base.c_str(), -1, name, -1, TRUE) == CSTR_EQUAL;
  };
  if (equal(L"CON") || equal(L"PRN") || equal(L"AUX") || equal(L"NUL") ||
      equal(L"CONIN$") || equal(L"CONOUT$")) return false;
  if (base.size() == 4 &&
      (CompareStringOrdinal(base.c_str(), 3, L"COM", 3, TRUE) == CSTR_EQUAL ||
       CompareStringOrdinal(base.c_str(), 3, L"LPT", 3, TRUE) == CSTR_EQUAL) &&
      ((base[3] >= L'1' && base[3] <= L'9') ||
       base[3] == L'\u00b9' || base[3] == L'\u00b2' || base[3] == L'\u00b3'))
    return false;
  return true;
}

enum class SyncDirectoryRename { Moved, Missing, Conflict, CaseOnly, Unsafe, Failed };

inline bool MissingSyncPath(DWORD error) {
  return error == ERROR_FILE_NOT_FOUND || error == ERROR_PATH_NOT_FOUND;
}

// Rename in place, without merging, copying, replacing, or following a
// device-directory junction. The caller owns the Rime maintenance lock.
inline SyncDirectoryRename RenameSyncDeviceDirectory(
    const std::filesystem::path& source, const std::filesystem::path& destination) {
  if (!source.is_absolute() || !destination.is_absolute() ||
      source.parent_path() != destination.parent_path() ||
      !ValidSyncId(source.filename().wstring()) ||
      !ValidSyncId(destination.filename().wstring()))
    return SyncDirectoryRename::Unsafe;
  if (CompareStringOrdinal(source.filename().c_str(), -1,
                           destination.filename().c_str(), -1, TRUE) == CSTR_EQUAL)
    return SyncDirectoryRename::CaseOnly;

  const DWORD target = GetFileAttributesW(destination.c_str());
  if (target != INVALID_FILE_ATTRIBUTES) return SyncDirectoryRename::Conflict;
  if (!MissingSyncPath(GetLastError())) return SyncDirectoryRename::Failed;

  const DWORD current = GetFileAttributesW(source.c_str());
  if (current == INVALID_FILE_ATTRIBUTES)
    return MissingSyncPath(GetLastError()) ? SyncDirectoryRename::Missing :
                                           SyncDirectoryRename::Failed;
  if (!(current & FILE_ATTRIBUTE_DIRECTORY) || (current & FILE_ATTRIBUTE_REPARSE_POINT))
    return SyncDirectoryRename::Unsafe;

  // No MOVEFILE_REPLACE_EXISTING: even if another device creates the
  // destination after the check, the existing data must not be overwritten.
  if (MoveFileExW(source.c_str(), destination.c_str(), MOVEFILE_WRITE_THROUGH))
    return SyncDirectoryRename::Moved;
  const DWORD error = GetLastError();
  return error == ERROR_ALREADY_EXISTS || error == ERROR_FILE_EXISTS
      ? SyncDirectoryRename::Conflict : SyncDirectoryRename::Failed;
}

// Change precisely the owner header of a completed EVO snapshot. Preserve
// all other bytes (including CRLF, count, tick, manual stamps and word rows).
// The header is small; stream the potentially large vocabulary in chunks.
inline bool RewriteSyncSnapshotOwner(std::istream& input, std::ostream& output,
                                     const std::string& owner) {
  if (owner.empty() || owner.find_first_of("\t\r\n") != std::string::npos ||
      owner.find('\0') != std::string::npos)
    return false;
  constexpr std::string_view key = "#@/user_id\t";
  constexpr std::string_view type = "#@/db_type\t";
  bool found = false, userdb = false;
  size_t header_bytes = 0;
  while (input.peek() == '#' || input.peek() == '\n' || input.peek() == '\r') {
    std::string line;
    char c = 0;
    bool newline = false;
    while (input.get(c)) {
      if (++header_bytes > 256 * 1024) return false;
      if (c == '\n') { newline = true; break; }
      line.push_back(c);
    }
    if (input.bad()) return false;
    const bool cr = !line.empty() && line.back() == '\r';
    const auto content = std::string_view(line).substr(0, line.size() - (cr ? 1 : 0));
    if (content.rfind("# sync_complete", 0) == 0) return false;
    if (content.substr(0, key.size()) == key) {
      const auto value = content.substr(key.size());
      if (found || value.empty() || value.find_first_of("\t\r\n") != std::string_view::npos)
        return false;
      found = true;
      output << key << owner;
      if (cr) output.put('\r');
    } else {
      if (content.substr(0, type.size()) == type) {
        if (userdb || content.substr(type.size()) != "userdb") return false;
        userdb = true;
      }
      output.write(line.data(), static_cast<std::streamsize>(line.size()));
    }
    if (newline) output.put('\n');
    if (!output) return false;
    if (!newline) break;
  }
  if (!found || !userdb || input.bad()) return false;
  char buffer[64 * 1024];
  while (input.read(buffer, sizeof(buffer)) || input.gcount() > 0) {
    output.write(buffer, input.gcount());
    if (!output) return false;
  }
  return input.eof() && !input.bad() && output.good();
}

// Keep originals until the rename commits so a failure can restore every
// existing snapshot. The local databases are not opened by this operation.
class SyncSnapshotOwnerChange {
 public:
  explicit SyncSnapshotOwnerChange(std::filesystem::path directory)
      : directory_(std::move(directory)) {}

  bool Prepare(const std::string& owner) {
    std::error_code ec;
    for (std::filesystem::directory_iterator it(directory_, ec), end;
         !ec && it != end; it.increment(ec)) {
      const auto name = it->path().filename();
      // An interrupted migration may still contain the only original snapshot.
      if (name.wstring().rfind(L".wanxiang-id-", 0) == 0) return false;
      const auto dict = DictionaryFromSnapshot(name);
      if (dict.empty() || (dict.size() >= 8 && dict.compare(dict.size() - 8, 8, L".pending") == 0))
        continue;
      const DWORD attrs = GetFileAttributesW(it->path().c_str());
      if (attrs == INVALID_FILE_ATTRIBUTES ||
          (attrs & (FILE_ATTRIBUTE_DIRECTORY | FILE_ATTRIBUTE_REPARSE_POINT)))
        return false;
      files_.push_back({name, false});
    }
    if (ec) return false;
    if (files_.empty()) return true;
    const auto prefix = L".wanxiang-id-" + std::to_wstring(GetCurrentProcessId()) +
                        L"-" + std::to_wstring(GetTickCount64()) + L"-";
    for (unsigned i = 0; i < 32; ++i) {
      const auto candidate = prefix + std::to_wstring(i);
      if (CreateDirectoryW((directory_ / candidate).c_str(), nullptr)) {
        stage_ = candidate;
        break;
      }
      if (GetLastError() != ERROR_ALREADY_EXISTS) return false;
    }
    if (stage_.empty() || !CreateDirectoryW((Stage() / L"original").c_str(), nullptr) ||
        !CreateDirectoryW((Stage() / L"updated").c_str(), nullptr)) return false;
    // Prepare every replacement before moving any original.
    for (const auto& file : files_) {
      std::ifstream input(directory_ / file.name, std::ios::binary);
      std::ofstream output(Updated(file.name), std::ios::binary | std::ios::trunc);
      if (!input || !output || !RewriteSyncSnapshotOwner(input, output, owner))
        return false;
      output.close();
      if (!output) return false;
    }
    for (auto& file : files_) {
      if (!MoveFileExW((directory_ / file.name).c_str(), Original(file.name).c_str(),
                       MOVEFILE_WRITE_THROUGH)) return false;
      file.moved = true;
    }
    return true;
  }

  void Relocate(const std::filesystem::path& directory) { directory_ = directory; }

  bool Publish() {
    for (const auto& file : files_) {
      if (!file.moved || !MoveFileExW(Updated(file.name).c_str(),
                                    (directory_ / file.name).c_str(),
                                    MOVEFILE_WRITE_THROUGH))
        return false;
    }
    return true;
  }

  // Existing snapshots are restored from the staging copy, including on error.
  bool Restore() {
    bool ok = true;
    for (auto& file : files_) {
      if (!file.moved) continue;
      if (MoveFileExW(Original(file.name).c_str(), (directory_ / file.name).c_str(),
                      MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH))
        file.moved = false;
      else
        ok = false;
    }
    return ok;
  }

  // Do not clean up if rollback failed: original files remain recoverable.
  bool Cleanup() {
    if (stage_.empty()) return true;
    std::error_code ec;
    std::filesystem::remove_all(Stage(), ec);
    if (!ec) stage_.clear();
    return !ec;
  }

 private:
  struct Snapshot { std::filesystem::path name; bool moved; };
  std::filesystem::path directory_, stage_;
  std::vector<Snapshot> files_;

  std::filesystem::path Stage() const { return directory_ / stage_; }
  std::filesystem::path Original(const std::filesystem::path& name) const {
    return Stage() / L"original" / name;
  }
  std::filesystem::path Updated(const std::filesystem::path& name) const {
    return Stage() / L"updated" / name;
  }
};

}  // namespace weasel
