#pragma once

#include <cstddef>
#include <string>
#include <utility>
#include <vector>

namespace weasel {

// Bounded NUL-delimited UTF-16 fields: schema, group, then exactly count values.
// Count is carried separately in the existing message header; no separators in
// labels/values are interpreted as protocol syntax.
constexpr std::size_t kMaxSettingsWireChars = 8192;
constexpr std::size_t kMaxSettingsWireValues = 1024;

struct RuntimeSettingsRequest {
  std::wstring schema;
  std::wstring group;
  std::vector<std::wstring> values;
};

inline bool EncodeRuntimeSettings(const RuntimeSettingsRequest& request,
                                  std::wstring* output) {
  if (!output || request.schema.empty() || request.group.empty() ||
      request.values.size() > kMaxSettingsWireValues)
    return false;
  std::wstring result;
  auto append = [&](const std::wstring& field) {
    if (field.find(L'\0') != std::wstring::npos ||
        field.size() >= kMaxSettingsWireChars - result.size())
      return false;
    result.append(field);
    result.push_back(L'\0');
    return true;
  };
  if (!append(request.schema) || !append(request.group))
    return false;
  for (const auto& value : request.values)
    if (!append(value))
      return false;
  *output = std::move(result);
  return true;
}

inline bool DecodeRuntimeSettings(const wchar_t* data, std::size_t length,
                                  std::size_t count,
                                  RuntimeSettingsRequest* output) {
  if (!data || !output || !length || length > kMaxSettingsWireChars ||
      count > kMaxSettingsWireValues)
    return false;
  RuntimeSettingsRequest result;
  std::size_t position = 0;
  auto read = [&](std::wstring* field) {
    const std::size_t start = position;
    while (position < length && data[position] != L'\0')
      ++position;
    if (position == length)
      return false;
    field->assign(data + start, position - start);
    ++position;
    return true;
  };
  if (!read(&result.schema) || !read(&result.group) ||
      result.schema.empty() || result.group.empty())
    return false;
  result.values.resize(count);
  for (auto& value : result.values)
    if (!read(&value))
      return false;
  if (position != length)
    return false;
  *output = std::move(result);
  return true;
}

}  // namespace weasel
