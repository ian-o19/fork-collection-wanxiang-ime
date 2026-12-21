#include <WanxiangDeployment.h>
#include <cassert>
#include <iostream>

using namespace weasel;
namespace fs = std::filesystem;

int main() {
  char good[] = "good", bad[] = "bad", conditional[] = "conditional";
  char* all[] = {bad, good, conditional};
  char* succeeded[] = {good, conditional};
  char* failed[] = {bad};
  RimeDeploymentResult batch{};
  batch.schema_ids = {3, all};
  batch.successful_schemas = {2, succeeded};
  batch.failed_schemas = {1, failed};
  const auto partial = KnownPartialDeployment(batch, false);
  assert(partial && partial->degraded() && partial->ContainsInitial(good));
  assert(!partial->ContainsInitial(bad));
  assert(!KnownPartialDeployment(batch, true));
  batch.success = True;
  assert(!KnownPartialDeployment(batch, false));
  batch.success = False;
  batch.failed_schemas = {1, succeeded};
  assert(!KnownPartialDeployment(batch, false));
  batch.failed_schemas = {1, failed};
  batch.successful_schemas = {1, succeeded};
  assert(!KnownPartialDeployment(batch, false));

  const auto root = fs::temp_directory_path() /
      (L"wanxiang-deployment-test-" + std::to_wstring(GetCurrentProcessId()));
  const auto build = root / L"build";
  fs::remove_all(root);
  fs::create_directories(build);
  const std::string original =
      "schema_list:\n"
      "  - schema: bad\n"
      "  - schema: conditional\n"
      "    case: [disabled]\n"
      "  - schema: good\n"
      "disabled: false\n";
  auto write = [&](const fs::path& file, const std::string& text) {
    std::ofstream output(file, std::ios::binary | std::ios::trunc);
    output << text;
    output.close();
    assert(output);
  };
  write(build / L"default.yaml", original);
  write(root / L"user.yaml", "var:\n  previously_selected_schema: bad\n");
  assert(ReadPartialDeployment(build) && !ReadPartialDeployment(build)->degraded());
  assert(WritePartialDeployment(build, partial));
  const auto restored = ReadPartialDeployment(build);
  assert(restored && restored->successful == partial->successful &&
         restored->failed == partial->failed);
  assert(WriteDeploymentStamp(build, "fixture"));
  assert(fs::is_regular_file(build / L".wanxiang-deployed"));

  // Run against the exact native DLL staged by Windows CI. This proves the
  // filtered ConfigData is shared by the actual switcher across API calls,
  // and that neither the compiled YAML nor the user's selection is changed.
  const auto dll_path = fs::absolute(L"output/rime.dll");
  HMODULE dll = LoadLibraryW(dll_path.c_str());
  assert(dll);
  auto get_api = reinterpret_cast<RimeApi* (*)()>(GetProcAddress(dll, "rime_get_api"));
  assert(get_api);
  RimeApi* api = get_api();
  assert(RIME_API_AVAILABLE(api, get_initial_schema));
  const auto dir = root.u8string(), staged = build.u8string();
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = dir.c_str();
  traits.user_data_dir = dir.c_str();
  traits.prebuilt_data_dir = staged.c_str();
  traits.staging_dir = staged.c_str();
  traits.log_dir = "";
  traits.app_name = "rime.wanxiang-deployment-test";
  api->setup(&traits);
  api->initialize(&traits);
  char initial[512]{};
  assert(api->get_initial_schema(initial, sizeof(initial)) && std::string(initial) == bad);
  RimeConfig pin{};
  assert(FilterPartialSchemas(api, *restored, pin, false) && !pin.ptr);
  assert(api->get_initial_schema(initial, sizeof(initial)) && std::string(initial) == bad);
  auto unusable = *restored;
  unusable.successful.erase(good);
  unusable.failed.insert(good);
  assert(!FilterPartialSchemas(api, unusable, pin, false));
  assert(FilterPartialSchemas(api, *restored, pin));
  assert(api->get_initial_schema(initial, sizeof(initial)) && std::string(initial) == good);
  RimeConfig defaults{};
  assert(api->config_open("default", &defaults));
  assert(api->config_list_size(&defaults, "schema_list") == 2);
  assert(api->config_list_size(&defaults, "schema_list/@0/case") == 1);
  api->config_close(&defaults);
  api->config_close(&pin);
  // The ordinary read-only loader drops its weak cache when the last
  // handle closes. A later activation without the override sees the full list.
  assert(api->get_initial_schema(initial, sizeof(initial)) && std::string(initial) == bad);
  api->finalize();
  FreeLibrary(dll);
  std::ifstream input(build / L"default.yaml", std::ios::binary);
  assert(std::string(std::istreambuf_iterator<char>(input), {}) == original);
  input.close();
  write(build / L"default.yaml", original + "# new generation\n");
  assert(!ReadPartialDeployment(build));
  assert(WritePartialDeployment(build, std::nullopt));
  assert(ReadPartialDeployment(build) && !ReadPartialDeployment(build)->degraded());
  fs::remove_all(root);
  std::cout << "Deployment lifecycle and native initial schema verified.\n";
}
