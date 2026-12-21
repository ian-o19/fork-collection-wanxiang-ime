#pragma once

#include <windows.h>
#include <algorithm>
#include <filesystem>
#include <optional>
#include <string>
#include <utility>
#include <vector>

namespace weasel {

inline constexpr wchar_t kUserDbSnapshotSuffix[] = L".userdb.tsv";

// EVO validates the basename against /db_name before merging a snapshot.
inline std::wstring DictionaryFromSnapshot(const std::filesystem::path& file) {
  const auto name = file.filename().wstring();
  constexpr size_t suffix = sizeof(kUserDbSnapshotSuffix) / sizeof(wchar_t) - 1;
  if (name.size() <= suffix || name.front() == L'.' ||
      name.compare(name.size() - suffix, suffix, kUserDbSnapshotSuffix) != 0)
    return {};
  return name.substr(0, name.size() - suffix);
}

// Local LevelDB UserDBs are directories with the .userdb suffix directly
// under the Rime user data directory. This is discovery only: the native
// maintenance APIs still validate the database format/metadata when acting
// on a selected database. Never acquire a LevelDB lock just to list names.
inline std::optional<std::vector<std::wstring>> DiscoverLocalUserDictionaries(
    const std::filesystem::path& user_dir) {
  std::vector<std::wstring> names;
  WIN32_FIND_DATAW entry{};
  HANDLE find = FindFirstFileW((user_dir / L"*.userdb").c_str(), &entry);
  if (find == INVALID_HANDLE_VALUE) {
    const DWORD error = GetLastError();
    if (error == ERROR_FILE_NOT_FOUND || error == ERROR_PATH_NOT_FOUND) return names;
    return std::nullopt;
  }
  struct FindHandle {
    HANDLE handle;
    ~FindHandle() { FindClose(handle); }
  } guard{find};
  constexpr wchar_t suffix[] = L".userdb";
  constexpr size_t suffix_size = 7;
  do {
    // Ignore hidden staging names, snapshots, ordinary files and reparse
    // points. Keep the exact case-sensitive suffix used by the core.
    if (!(entry.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY) ||
        (entry.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT))
      continue;
    std::wstring name(entry.cFileName);
    if (name.size() <= suffix_size || name.front() == L'.' ||
        name.compare(name.size() - suffix_size, suffix_size, suffix) != 0)
      continue;
    name.resize(name.size() - suffix_size);
    names.push_back(std::move(name));
  } while (FindNextFileW(find, &entry));
  if (GetLastError() != ERROR_NO_MORE_FILES) return std::nullopt;
  std::sort(names.begin(), names.end());
  return names;
}

}  // namespace weasel
