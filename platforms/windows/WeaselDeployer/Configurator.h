#pragma once

#include <WanxiangMaintenance.h>
#include <cstddef>
#include <filesystem>
#include <functional>
#include <string>
#include <vector>

enum class DeploymentStage { Preparing, Compiling, Frontend, Resuming };
using DeploymentProgress = std::function<void(DeploymentStage)>;

struct SyncOutcome {
  std::filesystem::path directory;
  bool notice_delivered = false;
  bool data_synced = false;
  std::wstring error;
};

struct DictionaryOutcome {
  bool completed = false;
  std::wstring message;
};

struct SyncIdChange {
  bool changed = false;
  std::wstring error;
};

class Configurator {
 public:
  explicit Configurator();

  void Initialize();
  int Run(bool installing);
  int UpdateWorkspace(bool report_errors = false,
                      const DeploymentProgress& progress = {},
                      const std::function<bool()>& prepare = {});
  // Only call with the server maintenance guard already held.
  int DeployWorkspaceInMaintenance(const DeploymentProgress& progress = {},
                                   bool allow_partial = false);
  // Read on the settings owner before launching or after joining a worker.
  size_t WorkspaceRevision() const { return workspace_revision_; }
  // Share the existing server-maintenance boundary for short settings writes.
  int WithMaintenance(const std::function<int()>& work,
                      bool report_errors = false,
                      weasel::MaintenanceKind kind = weasel::MaintenanceKind::None);
  int DictManagement();
  static int ListDictionaries();
  int DictManagement(const std::vector<std::wstring>& args,
                     DictionaryOutcome* outcome = nullptr);
  std::filesystem::path SyncDirectory() const;
  int SetSyncDirectory(const std::filesystem::path& directory);
  std::wstring SyncId() const;
  int RenameSyncId(const std::wstring& expected_id, const std::wstring& new_id,
                   SyncIdChange* outcome = nullptr);
  int SyncUserData(SyncOutcome* outcome = nullptr);

 private:
  size_t workspace_revision_ = 0;
};
