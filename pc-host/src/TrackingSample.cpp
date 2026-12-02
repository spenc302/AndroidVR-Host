#include "TrackingSample.h"

#include <cmath>
#include <cstdlib>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace androidvr {
namespace {
struct JsonValue {
    enum class Type { Null, Boolean, Number, String, Array, Object } type = Type::Null;
    bool boolean = false;
    double number = 0.0;
    std::string string;
    std::vector<JsonValue> array;
    std::map<std::string, JsonValue> object;
};

class Parser {
public:
    explicit Parser(const std::string& input) : input_(input) {}

    bool parse(JsonValue& value) {
        skip();
        if (!parseValue(value, 0)) return false;
        skip();
        return position_ == input_.size();
    }

private:
    void skip() {
        while (position_ < input_.size() &&
               (input_[position_] == ' ' || input_[position_] == '\n' ||
                input_[position_] == '\r' || input_[position_] == '\t')) ++position_;
    }

    bool parseString(std::string& output) {
        if (position_ >= input_.size() || input_[position_++] != '"') return false;
        output.clear();
        while (position_ < input_.size()) {
            const char ch = input_[position_++];
            if (ch == '"') return true;
            if (static_cast<unsigned char>(ch) < 0x20) return false;
            if (ch != '\\') {
                output.push_back(ch);
                continue;
            }
            if (position_ >= input_.size()) return false;
            const char escaped = input_[position_++];
            switch (escaped) {
                case '"': output.push_back('"'); break;
                case '\\': output.push_back('\\'); break;
                case '/': output.push_back('/'); break;
                case 'b': output.push_back('\b'); break;
                case 'f': output.push_back('\f'); break;
                case 'n': output.push_back('\n'); break;
                case 'r': output.push_back('\r'); break;
                case 't': output.push_back('\t'); break;
                case 'u':
                    // Tracking field names and values are ASCII. Reject escaped
                    // Unicode rather than silently corrupting a protocol key.
                    return false;
                default: return false;
            }
        }
        return false;
    }

    bool parseValue(JsonValue& value, unsigned depth) {
        if (depth > 24) return false;
        skip();
        if (position_ >= input_.size()) return false;
        const char ch = input_[position_];
        if (ch == '{') {
            ++position_;
            value.type = JsonValue::Type::Object;
            skip();
            if (position_ < input_.size() && input_[position_] == '}') {
                ++position_;
                return true;
            }
            for (;;) {
                skip();
                std::string key;
                if (!parseString(key)) return false;
                skip();
                if (position_ >= input_.size() || input_[position_++] != ':') return false;
                JsonValue child;
                if (!parseValue(child, depth + 1)) return false;
                value.object.emplace(std::move(key), std::move(child));
                skip();
                if (position_ >= input_.size()) return false;
                const char separator = input_[position_++];
                if (separator == '}') return true;
                if (separator != ',') return false;
            }
        }
        if (ch == '[') {
            ++position_;
            value.type = JsonValue::Type::Array;
            skip();
            if (position_ < input_.size() && input_[position_] == ']') {
                ++position_;
                return true;
            }
            for (;;) {
                JsonValue child;
                if (!parseValue(child, depth + 1)) return false;
                value.array.push_back(std::move(child));
                skip();
                if (position_ >= input_.size()) return false;
                const char separator = input_[position_++];
                if (separator == ']') return true;
                if (separator != ',') return false;
            }
        }
        if (ch == '"') {
            value.type = JsonValue::Type::String;
            return parseString(value.string);
        }
        if (input_.compare(position_, 4, "true") == 0) {
            position_ += 4; value.type = JsonValue::Type::Boolean; value.boolean = true; return true;
        }
        if (input_.compare(position_, 5, "false") == 0) {
            position_ += 5; value.type = JsonValue::Type::Boolean; value.boolean = false; return true;
        }
        if (input_.compare(position_, 4, "null") == 0) {
            position_ += 4; value.type = JsonValue::Type::Null; return true;
        }
        const char* begin = input_.c_str() + position_;
        char* end = nullptr;
        const double number = std::strtod(begin, &end);
        if (end == begin || !std::isfinite(number)) return false;
        position_ += static_cast<std::size_t>(end - begin);
        value.type = JsonValue::Type::Number;
        value.number = number;
        return true;
    }

    const std::string& input_;
    std::size_t position_ = 0;
};

const JsonValue* member(const JsonValue& value, const char* key) {
    if (value.type != JsonValue::Type::Object) return nullptr;
    const auto found = value.object.find(key);
    return found == value.object.end() ? nullptr : &found->second;
}

bool number(const JsonValue* value, float& output) {
    if (!value || value->type != JsonValue::Type::Number ||
        !std::isfinite(value->number) || std::abs(value->number) > 100000.0)
        return false;
    output = static_cast<float>(value->number);
    return true;
}

bool boolean(const JsonValue* value, bool& output) {
    if (!value || value->type != JsonValue::Type::Boolean) return false;
    output = value->boolean;
    return true;
}

bool vector3(const JsonValue* value, float output[3]) {
    if (!value || value->type != JsonValue::Type::Array || value->array.size() != 3)
        return false;
    for (int i = 0; i < 3; ++i) if (!number(&value->array[i], output[i])) return false;
    return true;
}

bool quaternion(const JsonValue* value, float output[4]) {
    if (!value || value->type != JsonValue::Type::Array || value->array.size() != 4)
        return false;
    float lengthSquared = 0.0f;
    for (int i = 0; i < 4; ++i) {
        if (!number(&value->array[i], output[i])) return false;
        lengthSquared += output[i] * output[i];
    }
    if (lengthSquared < 0.25f || lengthSquared > 2.25f) return false;
    const float inverseLength = 1.0f / std::sqrt(lengthSquared);
    for (int i = 0; i < 4; ++i) output[i] *= inverseLength;
    return true;
}

bool pose(const JsonValue* value, bool validRequired, TrackedPose& output,
          const char* validKey) {
    if (!value || value->type != JsonValue::Type::Object) return false;
    bool valid = false;
    if (!boolean(member(*value, validKey), valid)) return false;
    output.valid = valid;
    if (!vector3(member(*value, "position"), output.position)) return false;
    if (!quaternion(member(*value, "orientation"), output.orientation)) {
        if (valid) return false;
        output.orientation[0] = output.orientation[1] = output.orientation[2] = 0.0f;
        output.orientation[3] = 1.0f;
    }
    return !validRequired || valid;
}

bool controller(const JsonValue* value, TrackedController& output) {
    if (!value || value->type != JsonValue::Type::Object) return false;
    if (!pose(value, false, output.pose, "pose_valid")) return false;
    if (!number(member(*value, "trigger"), output.trigger) ||
        !number(member(*value, "squeeze"), output.squeeze)) return false;
    const auto* stick = member(*value, "stick");
    if (!stick || stick->type != JsonValue::Type::Array || stick->array.size() != 2 ||
        !number(&stick->array[0], output.stickX) ||
        !number(&stick->array[1], output.stickY)) return false;
    if (!boolean(member(*value, "primary"), output.primary) ||
        !boolean(member(*value, "secondary"), output.secondary) ||
        !boolean(member(*value, "menu"), output.menu) ||
        !boolean(member(*value, "stick_click"), output.stickClick)) return false;
    output.trigger = output.trigger < 0 ? 0 : (output.trigger > 1 ? 1 : output.trigger);
    output.squeeze = output.squeeze < 0 ? 0 : (output.squeeze > 1 ? 1 : output.squeeze);
    output.stickX = output.stickX < -1 ? -1 : (output.stickX > 1 ? 1 : output.stickX);
    output.stickY = output.stickY < -1 ? -1 : (output.stickY > 1 ? 1 : output.stickY);
    return true;
}
} // namespace

bool parseTrackingSample(const std::string& json, TrackingSample& sample) {
    if (json.empty() || json.size() > 32 * 1024) return false;
    JsonValue root;
    if (!Parser(json).parse(root) || root.type != JsonValue::Type::Object) return false;
    const auto* type = member(root, "type");
    if (!type || type->type != JsonValue::Type::String ||
        type->string != "tracking_sample") return false;

    TrackingSample parsed;
    const auto* time = member(root, "time_ns");
    if (!time || time->type != JsonValue::Type::Number ||
        time->number < 0 || time->number > 9.0e18) return false;
    parsed.timeNs = static_cast<std::uint64_t>(time->number);

    const auto* head = member(root, "head");
    if (!pose(head, false, parsed.head, "valid")) return false;
    const auto* controllers = member(root, "controllers");
    if (!controllers ||
        !controller(member(*controllers, "left"), parsed.left) ||
        !controller(member(*controllers, "right"), parsed.right)) return false;

    sample = parsed;
    return true;
}

} // namespace androidvr
