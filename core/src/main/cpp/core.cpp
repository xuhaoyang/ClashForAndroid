#include <jni.h>
#include <string.h>
#include <sys/mman.h>

#ifdef LIBCLASH

#include "jni_helper.h"
#include "bride.h"
#include "libclash.h"

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_startTun(JNIEnv *env, jobject thiz, jint fd, jobject cb,
                                             jstring stack, jstring address, jstring dns) {
    if (cb == nullptr || jni_catch_exception(env)) {
        return;
    }
    const auto interface = new_global(cb);
    if (interface == nullptr || jni_catch_exception(env)) {
        return;
    }
    char *stackStr = get_string(stack);
    char *addressStr = get_string(address);
    char *dnsStr = get_string(dns);
    startTUN(interface, fd, stackStr, addressStr, dnsStr);
    free(stackStr);
    free(addressStr);
    free(dnsStr);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_stopTun(JNIEnv *env, jobject thiz) {
    stopTun();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_forceGC(JNIEnv *env, jobject thiz) {
    forceGC();
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_updateDNS(JNIEnv *env, jobject thiz, jstring dns) {
    char *value = get_string(dns);
    updateDns(value);
    free(value);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_invokeAction(JNIEnv *env, jobject thiz, jstring data) {
    char *value = get_string(data);
    invokeAction(nullptr, value);
    free(value);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_setEventListener(JNIEnv *env, jobject thiz, jobject cb) {
    if (cb != nullptr) {
        const auto interface = new_global(cb);
        if (interface != nullptr && !jni_catch_exception(env)) {
            setEventListener(interface);
        }
    } else {
        setEventListener(nullptr);
    }
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_github_kr328_clash_core_Core_getTraffic(JNIEnv *env, jobject thiz,
                                               const jboolean only_statistics_proxy) {
    char *result = static_cast<char*>(getTraffic(only_statistics_proxy));
    if (result == nullptr) {
        return nullptr;
    }
    jstring jResult = new_string(result);
    free_string(result);
    return jResult;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_github_kr328_clash_core_Core_getTotalTraffic(JNIEnv *env, jobject thiz,
                                                    const jboolean only_statistics_proxy) {
    char *result = static_cast<char*>(getTotalTraffic(only_statistics_proxy));
    if (result == nullptr) {
        return nullptr;
    }
    jstring jResult = new_string(result);
    free_string(result);
    return jResult;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_suspended(JNIEnv *env, jobject thiz, jboolean suspended) {
    suspend(suspended);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_quickSetup(JNIEnv *env, jobject thiz, jstring init_params_string,
                                               jstring setup_params_string) {
    char *initParams = get_string(init_params_string);
    char *setupParams = get_string(setup_params_string);
    quickSetup(nullptr, initParams, setupParams);
    free(initParams);
    free(setupParams);
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_github_kr328_clash_core_Core_pollResults(JNIEnv *env, jobject thiz) {
    char *result = static_cast<char*>(pollResults());
    if (result == nullptr) {
        return nullptr;
    }
    jstring jResult = new_string(result);
    free_string(result);
    return jResult;
}


static jmethodID m_tun_interface_protect;
static jmethodID m_tun_interface_resolve_process;
static jmethodID m_invoke_interface_result;


static void release_jni_object_impl(void *obj) {
    if (obj == nullptr) return;
    ATTACH_JNI();
    JNIEnv *env = _jni.env;
    if (env != nullptr) {
        env->DeleteGlobalRef(static_cast<jobject>(obj));
        jni_catch_exception(env);
    }
    DETACH_JNI();
}

static void free_string_impl(char *str) {
    if (str) {
        size_t len = strlen(str) + 1;
        munmap(str, len);
    }
}

static void call_tun_interface_protect_impl(void *tun_interface, const int fd) {
    if (tun_interface == nullptr || m_tun_interface_protect == nullptr) return;
    ATTACH_JNI();
    JNIEnv *env = _jni.env;
    if (env != nullptr) {
        env->CallVoidMethod(static_cast<jobject>(tun_interface),
                            m_tun_interface_protect,
                            fd);
        // A pending Java exception returning into CGO makes ART abort the
        // whole :clash process.
        jni_catch_exception(env);
    }
    DETACH_JNI();
}

static char *
call_tun_interface_resolve_process_impl(void *tun_interface, const int protocol,
                                        const char *source,
                                        const char *target,
                                        const int uid) {
    if (tun_interface == nullptr || m_tun_interface_resolve_process == nullptr ||
        source == nullptr || target == nullptr) {
        return nullptr;
    }
    ATTACH_JNI();
    JNIEnv *env = _jni.env;
    char *packageName = nullptr;
    if (env != nullptr) {
        jstring jSource = new_string(source);
        jstring jTarget = new_string(target);
        if (jSource != nullptr && jTarget != nullptr) {
            auto result = reinterpret_cast<jstring>(env->CallObjectMethod(
                    static_cast<jobject>(tun_interface),
                    m_tun_interface_resolve_process,
                    protocol,
                    jSource,
                    jTarget,
                    uid));
            if (!jni_catch_exception(env) && result != nullptr) {
                packageName = get_string(result);
                env->DeleteLocalRef(result);
            }
        }
        // Local references created in an attached native thread are never
        // freed automatically until it detaches; release them explicitly.
        if (jSource != nullptr) env->DeleteLocalRef(jSource);
        if (jTarget != nullptr) env->DeleteLocalRef(jTarget);
        jni_catch_exception(env);
    }
    DETACH_JNI();
    return packageName;
}

static void call_invoke_interface_result_impl(void *invoke_interface, const char *data) {
    if (invoke_interface == nullptr || m_invoke_interface_result == nullptr || data == nullptr) return;
    ATTACH_JNI();
    JNIEnv *env = _jni.env;
    if (env != nullptr) {
        jstring jData = new_string(data);
        if (jData != nullptr) {
            env->CallVoidMethod(static_cast<jobject>(invoke_interface),
                                m_invoke_interface_result,
                                jData);
            env->DeleteLocalRef(jData);
        }
        jni_catch_exception(env);
    }
    DETACH_JNI();
}

extern "C"
JNIEXPORT jint JNICALL
JNI_OnLoad(JavaVM *vm, void *) {
    JNIEnv *env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void **>(&env), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }

    initialize_jni(vm, env);
    if (!jni_ready()) {
        jni_catch_exception(env);
        return JNI_ERR;
    }

    const auto c_tun_interface = find_class("com/github/kr328/clash/core/TunInterface");
    const auto c_invoke_interface = find_class("com/github/kr328/clash/core/InvokeInterface");
    if (c_tun_interface == nullptr || c_invoke_interface == nullptr) {
        jni_catch_exception(env);
        return JNI_ERR;
    }

    m_tun_interface_protect = find_method(c_tun_interface, "protect", "(I)V");
    m_tun_interface_resolve_process = find_method(c_tun_interface, "resolverProcess",
                                                  "(ILjava/lang/String;Ljava/lang/String;I)Ljava/lang/String;");
    m_invoke_interface_result = find_method(c_invoke_interface, "onResult",
                                            "(Ljava/lang/String;)V");
    if (m_tun_interface_protect == nullptr ||
        m_tun_interface_resolve_process == nullptr ||
        m_invoke_interface_result == nullptr) {
        jni_catch_exception(env);
        return JNI_ERR;
    }

    protect_func = &call_tun_interface_protect_impl;
    resolve_process_func = &call_tun_interface_resolve_process_impl;
    result_func = &call_invoke_interface_result_impl;
    release_object_func = &release_jni_object_impl;
    free_string_func = &free_string_impl;

    registerCallbacks(
        reinterpret_cast<void*>(protect),
        reinterpret_cast<void*>(resolve_process),
        reinterpret_cast<void*>(release_object)
    );

    return JNI_VERSION_1_6;
}
#else
extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_startTun(JNIEnv *env, jobject thiz, jint fd, jobject cb,
                                             jstring stack, jstring address, jstring dns) {
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_stopTun(JNIEnv *env, jobject thiz) {
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_invokeAction(JNIEnv *env, jobject thiz, jstring data, jobject cb) {
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_forceGC(JNIEnv *env, jobject thiz) {
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_updateDNS(JNIEnv *env, jobject thiz, jstring dns) {
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_setEventListener(JNIEnv *env, jobject thiz, jobject cb) {
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_github_kr328_clash_core_Core_getTraffic(JNIEnv *env, jobject thiz,
                                               const jboolean only_statistics_proxy) {
    return nullptr;
}
extern "C"
JNIEXPORT jstring JNICALL
Java_com_github_kr328_clash_core_Core_getTotalTraffic(JNIEnv *env, jobject thiz,
                                                    const jboolean only_statistics_proxy) {
    return nullptr;
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_suspended(JNIEnv *env, jobject thiz, jboolean suspended) {
}

extern "C"
JNIEXPORT void JNICALL
Java_com_github_kr328_clash_core_Core_quickSetup(JNIEnv *env, jobject thiz, jstring init_params_string,
                                               jstring setup_params_string, jobject cb) {
}
#endif