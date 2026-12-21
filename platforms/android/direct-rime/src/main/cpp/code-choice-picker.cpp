#include "engine.h"

#ifdef RIME_EVO_CODE_CHOICE_GRAPH
#include <algorithm>
#include <iterator>
#include <memory>
#include <string_view>

namespace direct_rime {
namespace {
bool boundary(std::string_view input, size_t pos) {
    return pos <= input.size() && (pos == input.size() ||
        (static_cast<unsigned char>(input[pos]) & 0xc0) != 0x80);
}

std::vector<Tab> primaryTabs(const RimeCodeChoiceGraph& graph, std::string_view raw,
                             size_t from, size_t caret) {
    if (!graph.nodes || (graph.num_relations && !graph.relations)) return {};
    std::vector<Tab> nodes(graph.num_nodes);
    std::u16string decoded;
    auto alias = [&](const char* value, const std::string& label) {
        std::string text = value ? value : "";
        return text != label && utf16(text, decoded) ? text : std::string();
    };
    for (size_t i = 0; i < graph.num_nodes; ++i) {
        const auto& detail = graph.nodes[i].detail;
        const auto& c = detail.choice;
        if (!c.label || !*c.label || !c.replacement || !*c.replacement ||
            c.start < from || c.start >= c.end || c.end > caret ||
            !boundary(raw, c.start) || !boundary(raw, c.end) ||
            !utf16(c.label, decoded) || !utf16(c.replacement, decoded)) continue;
        nodes[i] = {c.label, c.replacement, c.start, c.end, alias(detail.display_code, c.label)};
    }
    std::vector<Tab> result;
    if (!graph.num_relations) {
        for (size_t i = 0; i < nodes.size(); ++i)
            if (graph.nodes[i].primary && !nodes[i].label.empty()) result.push_back(std::move(nodes[i]));
        return result;
    }
    std::vector<std::vector<const RimeCodeChoiceRelation*>> children(nodes.size());
    for (size_t i = 0; i < graph.num_relations; ++i) {
        const auto& edge = graph.relations[i];
        if (edge.parent >= nodes.size() || edge.child >= nodes.size() || edge.parent == edge.child) continue;
        const auto& parent = nodes[edge.parent];
        const auto& child = nodes[edge.child];
        if (!parent.label.empty() && !child.label.empty() &&
            parent.start == child.start && parent.end == child.end)
            children[edge.parent].push_back(&edge);
    }
    // The Android picker has two levels. Keep full spellings reachable on the
    // second tap even if the Prism has additional intermediate abbreviations.
    std::vector<size_t> visited(nodes.size(), nodes.size()), pending;
    for (size_t root = 0; root < nodes.size(); ++root) {
        if (!graph.nodes[root].primary || nodes[root].label.empty()) continue;
        result.push_back(nodes[root]);
        if (children[root].empty()) continue;
        auto& refinements = result.back().refinements;
        pending.assign(1, root);
        visited[root] = root;
        for (size_t k = 0; k < pending.size(); ++k) {
            for (const auto* edge : children[pending[k]]) {
                const auto target = edge->child;
                if (visited[target] == root) continue;
                visited[target] = root;
                pending.push_back(target);
                const auto& child = nodes[target];
                refinements.push_back({child.label, child.replacement, child.start, child.end,
                    k == 0 ? alias(edge->display_code, child.label) : child.alias});
            }
        }
    }
    return result;
}
}  // namespace

bool hasCodeChoiceGraph(RimeApi* api) {
    return RIME_API_AVAILABLE(api, get_code_choice_graph) && RIME_API_AVAILABLE(api, free_code_choice_graph) &&
           RIME_API_AVAILABLE(api, set_input_with_caret) && RIME_API_AVAILABLE(api, get_input) &&
           RIME_API_AVAILABLE(api, get_caret_pos);
}

std::vector<Tab> Engine::positionedTabs(ChoiceRefresh refresh) {
    const bool readOnly = refresh == ChoiceRefresh::Display;
    const auto options = optionsRevision_.load();
    if (options != picker_.optionsRevision) picker_ = {};
    RimeCodeChoiceGraph graph{};
    std::unique_ptr<RimeCodeChoiceGraph, decltype(api_->free_code_choice_graph)> owner(&graph, api_->free_code_choice_graph);
    // Most layouts have no code choices. Avoid copying the raw input for them.
    const bool initial = picker_.selected.empty() && (!readOnly || picker_.input.empty());
    if (initial && (!api_->get_code_choice_graph(session_, 0, &graph) || !graph.num_nodes)) {
        picker_ = {};
        return {};
    }
    const size_t caret = api_->get_caret_pos(session_);
    const char* input = api_->get_input(session_);
    const std::string_view raw = input ? input : "";
    if (raw.empty() || !boundary(raw, caret)) {
        picker_ = {};
        return {};
    }
    const bool reuse = readOnly && options == picker_.optionsRevision &&
                       raw == picker_.input && caret == picker_.caret;
    if (!picker_.selected.empty() && !reuse) {
        const auto& last = picker_.selected.back();
        const auto limit = std::min({raw.size(), picker_.input.size(), last.end + size_t(last.usesFollowingByte)});
        const auto same = std::mismatch(raw.begin(), raw.begin() + limit, picker_.input.begin()).first;
        const auto unchanged = static_cast<size_t>(same - raw.begin());
        const auto changed = std::find_if(picker_.selected.begin(), picker_.selected.end(),
            [unchanged](const PickedCode& step) {
                return step.end > unchanged || (step.usesFollowingByte && step.end == unchanged);
            });
        picker_.selected.erase(changed, picker_.selected.end());
    }
    const auto after = std::upper_bound(picker_.selected.begin(), picker_.selected.end(), caret,
        [](size_t pos, const PickedCode& step) { return pos < step.end; });
    const size_t from = after == picker_.selected.begin() ? 0 : std::prev(after)->end;
    if (!reuse) {
        picker_.input.assign(raw);
        picker_.caret = caret;
        picker_.optionsRevision = options;
        picker_.primary.clear();
        // After our own edit at the caret there is no suffix to query. On an
        // engine event also check whether a Chinese candidate confirmed a prefix.
        if (initial || from < caret || refresh == ChoiceRefresh::Context) {
            if (!initial && !api_->get_code_choice_graph(session_, from, &graph)) {
                picker_ = {};
                return {};
            }
            const auto editable = std::find_if(picker_.selected.begin(), picker_.selected.end(),
                [&](const PickedCode& step) { return step.start >= graph.editable_start; });
            picker_.selected.erase(picker_.selected.begin(), editable);
            picker_.primary = primaryTabs(graph, picker_.input, from, caret);
        }
    }
    auto visible = picker_.primary;
    if (codeChoiceSecondLayer_) {
        const auto last = std::find_if(picker_.selected.rbegin(), picker_.selected.rend(),
            [caret](const PickedCode& step) { return step.end <= caret; });
        if (last != picker_.selected.rend())
            visible.insert(visible.end(), last->refinements.begin(), last->refinements.end());
    }
    return visible;
}

bool Engine::applyCodeChoice(const Tab& choice) {
    const auto caret = api_->get_caret_pos(session_);
    const char* input = api_->get_input(session_);
    if (!input || picker_.input != input || caret != picker_.caret ||
        optionsRevision_.load() != picker_.optionsRevision || choice.start >= choice.end ||
        choice.end > caret) return false;
    std::string finalInput(input);
    finalInput.replace(choice.start, choice.end - choice.start, choice.replacement);
    if (finalInput == input) return false;
    const size_t end = choice.start + choice.replacement.size();
    const size_t newCaret = caret - choice.end + end;
    auto setRange = [](PickedCode& step, size_t start, size_t stop) {
        step.start = start;
        step.end = stop;
        for (auto& child : step.refinements) {
            child.start = start;
            child.end = stop;
        }
    };
    // A script choice immediately before a typed separator leaves that byte
    // outside its range. If the user deletes it, the old replacements expire.
    const bool usesFollowingByte = choice.end < picker_.input.size() &&
            choice.replacement.size() >= choice.label.size() &&
            choice.replacement.compare(choice.replacement.size() - choice.label.size(),
                                       choice.label.size(), choice.label) == 0;
    PickedCode step{choice.start, end, usesFollowingByte, choice.refinements};
    setRange(step, choice.start, end);
    auto& selected = picker_.selected;
    if (selected.size() == selected.capacity()) selected.reserve(2 * selected.size() + 1);
    if (!api_->set_input_with_caret(session_, finalInput.c_str(), newCaret)) return false;
    const auto first = std::find_if(selected.begin(), selected.end(),
        [&](const PickedCode& item) { return item.end > choice.start; });
    const auto after = std::find_if(first, selected.end(),
        [&](const PickedCode& item) { return item.start >= choice.end; });
    const auto insert = selected.erase(first, after);
    for (auto it = insert; it != selected.end(); ++it)
        setRange(*it, it->start - choice.end + end, it->end - choice.end + end);
    selected.insert(insert, std::move(step));
    picker_.input = std::move(finalInput);
    picker_.caret = newCaret;
    return true;
}
}  // namespace direct_rime
#endif
