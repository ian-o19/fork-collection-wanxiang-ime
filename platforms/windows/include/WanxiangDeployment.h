#pragma once

#include <windows.h>
#include <rime_api.h>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <optional>
#include <set>
#include <string>

namespace weasel {

// The deployer and input service have different Rime instances. Persist
// only an authoritative, complete partial batch, never infer success from
// stale schema files. This file belongs to the compiled workspace.
struct PartialDeployment {
  std::set<std::string> successful, failed;
  bool degraded() const { return !failed.empty(); }
  bool ContainsInitial(const std::string& id) const {
    return successful.count(id) && !failed.count(id);
  }
};

inline bool ValidSchemaId(const std::string& id) {
  return !id.empty() && id.size() < 512 &&
         id.find_first_of("\r\n\t") == std::string::npos;
}

inline std::optional<PartialDeployment> KnownPartialDeployment(
    const RimeDeploymentResult& result, bool other_failure) {
  if (result.success || other_failure) return std::nullopt;
  auto read = [](const RimeStringList& src, std::set<std::string>& dst) {
    if (!src.list || !src.size || src.size > 4096) return false;
    for (size_t i = 0; i < src.size; ++i)
      if (!src.list[i] || !ValidSchemaId(src.list[i]) ||
          !dst.insert(src.list[i]).second) return false;
    return true;
  };
  PartialDeployment partial;
  std::set<std::string> all;
  if (!read(result.schema_ids, all) ||
      !read(result.successful_schemas, partial.successful) ||
      !read(result.failed_schemas, partial.failed)) return std::nullopt;
  auto combined = partial.successful;
  for (const auto& id : partial.failed)
    if (!combined.insert(id).second) return std::nullopt;
  if (combined != all) return std::nullopt;
  return partial;
}

inline std::filesystem::path PartialDeploymentPath(const std::filesystem::path& build) {
  return build / L".wanxiang-partial";
}

// Bound the result to the exact compiled default configuration generation;
// do not reuse it after a different deployment or external replacement.
inline std::optional<std::string> DeploymentGeneration(const std::filesystem::path& build) {
  std::error_code ec;
  const auto file = build / L"default.yaml";
  const auto time = std::filesystem::last_write_time(file, ec);
  if (ec) return std::nullopt;
  const auto size = std::filesystem::file_size(file, ec);
  if (ec) return std::nullopt;
  // Windows file timestamps have 100ns resolution. Use a portable 64-bit
  // representation, including with standard libraries using a wider rep.
  using WindowsTicks = std::chrono::duration<long long, std::ratio<1, 10000000>>;
  const auto ticks = std::chrono::duration_cast<WindowsTicks>(time.time_since_epoch()).count();
  return std::to_string(ticks) + ":" + std::to_string(size);
}

inline std::optional<PartialDeployment> ReadPartialDeployment(
    const std::filesystem::path& build) {
  std::error_code ec;
  const auto path = PartialDeploymentPath(build);
  if (!std::filesystem::exists(path, ec))
    return ec ? std::nullopt : std::optional<PartialDeployment>(PartialDeployment{});
  const auto size = std::filesystem::file_size(path, ec);
  if (ec || size > 2 * 1024 * 1024) return std::nullopt;
  std::ifstream input(path, std::ios::binary);
  std::string line;
  const auto generation = DeploymentGeneration(build);
  if (!generation || !std::getline(input, line) ||
      line != "wanxiang-partial-v1 " + *generation) return std::nullopt;
  PartialDeployment result;
  for (size_t count = 0; std::getline(input, line); ++count) {
    if (count >= 4096 || line.size() < 3 || line[1] != '\t' ||
        !ValidSchemaId(line.substr(2))) return std::nullopt;
    auto& ids = line[0] == '+' ? result.successful : result.failed;
    if ((line[0] != '+' && line[0] != '-') ||
        !ids.insert(line.substr(2)).second) return std::nullopt;
  }
  if (!input.eof() || result.successful.empty() || result.failed.empty()) return std::nullopt;
  for (const auto& id : result.failed)
    if (result.successful.count(id)) return std::nullopt;
  return result;
}

inline bool WriteDeploymentStamp(const std::filesystem::path& build,
                                 const char* version) {
  const auto temp = build / L".wanxiang-deployed.next";
  std::ofstream output(temp, std::ios::binary | std::ios::trunc);
  output << version << '\n';
  output.close();
  if (output && MoveFileExW(temp.c_str(), (build / L".wanxiang-deployed").c_str(),
                           MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH))
    return true;
  std::error_code ec;
  std::filesystem::remove(temp, ec);
  return false;
}

inline bool WritePartialDeployment(const std::filesystem::path& build,
                                   const std::optional<PartialDeployment>& partial) {
  const auto path = PartialDeploymentPath(build);
  std::error_code ec;
  if (!partial) {
    std::filesystem::remove(path, ec);
    return !ec;
  }
  const auto generation = DeploymentGeneration(build);
  if (!generation) return false;
  const auto temp = build / L".wanxiang-partial.next";
  std::ofstream output(temp, std::ios::binary | std::ios::trunc);
  output << "wanxiang-partial-v1 " << *generation << '\n';
  for (const auto& id : partial->successful) output << "+\t" << id << '\n';
  for (const auto& id : partial->failed) output << "-\t" << id << '\n';
  output.close();
  if (output && MoveFileExW(temp.c_str(), path.c_str(),
                           MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH))
    return true;
  std::filesystem::remove(temp, ec);
  return false;
}

// config_open("default") shares the read-only ConfigData with the switcher.
// Keep this handle alive until finalize; the deployed YAML and source
// selection remain unchanged. Preserve whole entries (including case rules).
// No frontend session, UserDB, or compilation is needed.
struct DeploymentConfig {
  RimeApi* api;
  RimeConfig value{};
  explicit DeploymentConfig(RimeApi* rime) : api(rime) {}
  ~DeploymentConfig() { if (value.ptr) api->config_close(&value); }
  DeploymentConfig(const DeploymentConfig&) = delete;
  DeploymentConfig& operator=(const DeploymentConfig&) = delete;
};

inline bool FilterPartialSchemas(RimeApi* api, const PartialDeployment& partial,
                                 RimeConfig& pinned, bool apply = true) {
  if (!partial.degraded() || pinned.ptr) return false;
  DeploymentConfig defaults(api), filtered(api), entry(api);
  if (!api->config_open("default", &defaults.value) ||
      !api->config_init(&filtered.value) ||
      !api->config_create_list(&filtered.value, "") ||
      !api->config_init(&entry.value)) return false;
  const auto count = api->config_list_size(&defaults.value, "schema_list");
  std::set<std::string> seen;
  size_t kept = 0;
  bool usable = false;
  for (size_t i = 0; i < count; ++i) {
    const auto key = "schema_list/@" + std::to_string(i);
    char id[512]{};
    if (!api->config_get_string(&defaults.value, (key + "/schema").c_str(),
                                id, sizeof(id)) || !ValidSchemaId(id))
      return false;
    seen.insert(id);
    if (partial.failed.count(id)) continue;
    if (!partial.successful.count(id) ||
        !api->config_get_item(&defaults.value, key.c_str(), &entry.value) ||
        !api->config_set_item(&filtered.value, ("@" + std::to_string(kept++)).c_str(),
                              &entry.value)) return false;
    // Match Switcher::ParseSchemaListEntry: a successful schema with an
    // unsatisfied case condition is not a usable initial schema. The
    // separate deployer cannot call get_initial_schema before service start.
    bool enabled = true;
    const auto conditions = api->config_list_size(&entry.value, "case");
    for (size_t k = 0; k < conditions; ++k) {
      const auto condition = "case/@" + std::to_string(k);
      const char* variable = api->config_get_cstring(&entry.value, condition.c_str());
      if (!variable) continue;
      Bool value = False;
      if (!api->config_get_bool(&defaults.value, variable, &value) || !value) {
        enabled = false;
        break;
      }
    }
    usable |= enabled;
  }
  auto expected = partial.successful;
  expected.insert(partial.failed.begin(), partial.failed.end());
  if (!kept || !usable || seen != expected) return false;
  if (!apply) return true;
  if (!api->config_set_item(&defaults.value, "schema_list", &filtered.value))
    return false;
  pinned = defaults.value;
  defaults.value.ptr = nullptr;
  return true;
}

} // namespace weasel
