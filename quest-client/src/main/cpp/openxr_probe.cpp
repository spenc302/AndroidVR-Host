#include <jni.h>
#define XR_USE_PLATFORM_ANDROID
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>

#include <sstream>
#include <string>
#include <vector>

namespace {

std::string xrError(const char* stage, XrResult result) {
    std::ostringstream out;
    out << stage << " failed (XrResult " << static_cast<int>(result) << ").";
    return out.str();
}

bool hasExtension(const std::vector<XrExtensionProperties>& extensions,
                  const char* name) {
    for (const auto& extension : extensions) {
        if (std::string(extension.extensionName) == name) return true;
    }
    return false;
}

} // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_com_androidvrhost_questclient_OpenXrProbe_probe(
        JNIEnv* env, jobject /* receiver */, jobject context) {
    JavaVM* vm = nullptr;
    if (env->GetJavaVM(&vm) != JNI_OK || vm == nullptr || context == nullptr) {
        return env->NewStringUTF("OpenXR: Android VM/context unavailable.");
    }

    PFN_xrInitializeLoaderKHR initializeLoader = nullptr;
    XrResult result = xrGetInstanceProcAddr(
        XR_NULL_HANDLE, "xrInitializeLoaderKHR",
        reinterpret_cast<PFN_xrVoidFunction*>(&initializeLoader));
    if (XR_FAILED(result) || initializeLoader == nullptr) {
        return env->NewStringUTF("OpenXR loader initialization entry point unavailable.");
    }

    XrLoaderInitInfoAndroidKHR loaderInfo{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};
    loaderInfo.applicationVM = vm;
    loaderInfo.applicationContext = context;
    result = initializeLoader(
        reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&loaderInfo));
    if (XR_FAILED(result)) {
        const auto message = xrError("Android loader initialization", result);
        return env->NewStringUTF(message.c_str());
    }

    uint32_t extensionCount = 0;
    result = xrEnumerateInstanceExtensionProperties(nullptr, 0, &extensionCount, nullptr);
    if (XR_FAILED(result)) {
        const auto message = xrError("Extension count query", result);
        return env->NewStringUTF(message.c_str());
    }

    std::vector<XrExtensionProperties> extensions(extensionCount);
    for (auto& extension : extensions) {
        extension = {XR_TYPE_EXTENSION_PROPERTIES};
    }
    if (extensionCount > 0) {
        result = xrEnumerateInstanceExtensionProperties(
            nullptr, extensionCount, &extensionCount, extensions.data());
        if (XR_FAILED(result)) {
            const auto message = xrError("Extension enumeration", result);
            return env->NewStringUTF(message.c_str());
        }
    }

    const bool androidCreate =
        hasExtension(extensions, XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);
    const bool handTracking =
        hasExtension(extensions, XR_EXT_HAND_TRACKING_EXTENSION_NAME);
    if (!androidCreate) {
        return env->NewStringUTF(
            "Loader initialized, but runtime does not advertise "
            "XR_KHR_android_create_instance. No instance created.");
    }

    std::vector<const char*> enabledExtensions;
    enabledExtensions.push_back(XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME);
    if (handTracking) {
        enabledExtensions.push_back(XR_EXT_HAND_TRACKING_EXTENSION_NAME);
    }

    XrInstanceCreateInfoAndroidKHR androidCreateInfo{
        XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};
    androidCreateInfo.applicationVM = vm;
    androidCreateInfo.applicationActivity = context;

    XrInstanceCreateInfo createInfo{XR_TYPE_INSTANCE_CREATE_INFO};
    createInfo.next = &androidCreateInfo;
    createInfo.applicationInfo.applicationName = "AndroidVR Host Client";
    createInfo.applicationInfo.applicationVersion = 3;
    createInfo.applicationInfo.engineName = "AndroidVR Host";
    createInfo.applicationInfo.engineVersion = 1;
    createInfo.applicationInfo.apiVersion = XR_CURRENT_API_VERSION;
    createInfo.enabledExtensionCount =
        static_cast<uint32_t>(enabledExtensions.size());
    createInfo.enabledExtensionNames = enabledExtensions.data();

    XrInstance instance = XR_NULL_HANDLE;
    result = xrCreateInstance(&createInfo, &instance);
    if (XR_FAILED(result)) {
        const auto message = xrError("xrCreateInstance", result);
        return env->NewStringUTF(message.c_str());
    }

    XrSystemGetInfo systemInfo{XR_TYPE_SYSTEM_GET_INFO};
    systemInfo.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
    XrSystemId systemId = XR_NULL_SYSTEM_ID;
    result = xrGetSystem(instance, &systemInfo, &systemId);
    if (XR_FAILED(result)) {
        xrDestroyInstance(instance);
        const auto message = xrError("xrGetSystem(HMD)", result);
        return env->NewStringUTF(message.c_str());
    }

    XrSystemProperties properties{XR_TYPE_SYSTEM_PROPERTIES};
    result = xrGetSystemProperties(instance, systemId, &properties);
    if (XR_FAILED(result)) {
        xrDestroyInstance(instance);
        const auto message = xrError("xrGetSystemProperties", result);
        return env->NewStringUTF(message.c_str());
    }

    uint32_t viewCount = 0;
    result = xrEnumerateViewConfigurations(
        instance, systemId, 0, &viewCount, nullptr);
    if (XR_FAILED(result)) {
        xrDestroyInstance(instance);
        const auto message = xrError("View configuration query", result);
        return env->NewStringUTF(message.c_str());
    }

    std::vector<XrViewConfigurationType> viewTypes(viewCount);
    if (viewCount > 0) {
        result = xrEnumerateViewConfigurations(
            instance, systemId, viewCount, &viewCount, viewTypes.data());
        if (XR_FAILED(result)) {
            xrDestroyInstance(instance);
            const auto message = xrError("View configuration enumeration", result);
            return env->NewStringUTF(message.c_str());
        }
    }

    std::ostringstream out;
    out << "OpenXR runtime instance created and destroyed successfully. "
        << "System: " << properties.systemName
        << ". View configurations: " << viewCount
        << ". Hand tracking extension: "
        << (handTracking ? "advertised and enabled" : "not advertised")
        << ". XR session and stereo swapchains are the next milestone.";
    xrDestroyInstance(instance);
    return env->NewStringUTF(out.str().c_str());
}
