// Decode the exact native candidate wire format, not a UI text approximation.
#include <windows.h>
#include <boost/archive/text_wiarchive.hpp>
#include <WeaselIPCData.h>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <iterator>
#include <sstream>
#include <stdexcept>

int wmain(int argc, wchar_t** argv) {
  if (argc != 4) return 2;
  try {
    std::ifstream input(std::filesystem::path(argv[1]), std::ios::binary);
    if (!input) throw std::runtime_error("Cannot read native candidate archive");
    const std::string bytes((std::istreambuf_iterator<char>(input)), {});
    if (bytes.empty() || bytes.size() % sizeof(wchar_t))
      throw std::runtime_error("Invalid UTF-16 candidate archive");
    std::wstring text(bytes.size() / sizeof(wchar_t), L'\0');
    std::memcpy(text.data(), bytes.data(), bytes.size());
    std::wistringstream stream(text);
    boost::archive::text_wiarchive archive(stream);
    weasel::CandidateInfo candidates;
    archive >> candidates;
    const auto expected = static_cast<size_t>(std::stoi(argv[2]));
    if (candidates.candies.size() != expected || candidates.labels.size() != expected ||
        candidates.currentPage != std::stoi(argv[3]))
      throw std::runtime_error("Unexpected candidate count or page number");
    std::cout << "Native candidate page: " << candidates.candies.size()
              << " entries, page " << candidates.currentPage << '\n';
    return 0;
  } catch (const std::exception& e) {
    std::cerr << e.what() << '\n';
    return 1;
  }
}
