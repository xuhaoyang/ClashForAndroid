#include "jni_helper.h"

#include <cstdlib>
#include <malloc.h>
#include <cstring>

static JavaVM *global_vm;

static jclass c_string;
static jmethodID m_new_string;
static jmethodID m_get_bytes;

void initialize_jni(JavaVM *vm, JNIEnv *env) {
    global_vm = vm;

    c_string = reinterpret_cast<jclass>(new_global(find_class("java/lang/String")));
    m_new_string = c_string ? find_method(c_string, "<init>", "([B)V") : nullptr;
    m_get_bytes = c_string ? find_method(c_string, "getBytes", "()[B") : nullptr;
}

bool jni_ready() {
    return global_vm != nullptr && c_string != nullptr && m_new_string != nullptr && m_get_bytes != nullptr;
}

JavaVM *global_java_vm() {
    return global_vm;
}

char *jni_get_string(JNIEnv *env, jstring str) {
    if (env == nullptr || str == nullptr || !jni_ready()) {
        return nullptr;
    }
    const auto array = reinterpret_cast<jbyteArray>(env->CallObjectMethod(str, m_get_bytes));
    if (jni_catch_exception(env) || array == nullptr) {
        return nullptr;
    }
    const jsize length = env->GetArrayLength(array);
    if (jni_catch_exception(env)) {
        env->DeleteLocalRef(array);
        return nullptr;
    }
    const auto content = static_cast<char *>(malloc(static_cast<size_t>(length) + 1));
    if (content == nullptr) {
        env->DeleteLocalRef(array);
        return nullptr;
    }
    env->GetByteArrayRegion(array, 0, length, reinterpret_cast<jbyte *>(content));
    env->DeleteLocalRef(array);
    if (jni_catch_exception(env)) {
        free(content);
        return nullptr;
    }
    content[length] = 0;
    return content;
}

jstring jni_new_string(JNIEnv *env, const char *str) {
    if (env == nullptr || str == nullptr || !jni_ready()) {
        return nullptr;
    }
    const auto length = static_cast<jsize>(strlen(str));
    const auto array = env->NewByteArray(length);
    if (jni_catch_exception(env) || array == nullptr) {
        return nullptr;
    }
    env->SetByteArrayRegion(array, 0, length, reinterpret_cast<const jbyte *>(str));
    if (jni_catch_exception(env)) {
        env->DeleteLocalRef(array);
        return nullptr;
    }
    auto result = reinterpret_cast<jstring>(env->NewObject(c_string, m_new_string, array));
    env->DeleteLocalRef(array);
    if (jni_catch_exception(env)) {
        return nullptr;
    }
    return result;
}

int jni_catch_exception(JNIEnv *env) {
    if (env == nullptr) {
        return 0;
    }
    const int result = env->ExceptionCheck();
    if (result) {
        env->ExceptionDescribe();
        env->ExceptionClear();
    }
    return result;
}

void jni_attach_thread(scoped_jni *jni) {
    jni->env = nullptr;
    jni->require_release = 0;

    JavaVM *vm = global_java_vm();
    if (vm == nullptr) {
        return;
    }
    if (vm->GetEnv(reinterpret_cast<void **>(&jni->env), JNI_VERSION_1_6) == JNI_OK) {
        jni->require_release = 0;
        return;
    }
    if (vm->AttachCurrentThread(reinterpret_cast<void **>(&jni->env), nullptr) != JNI_OK) {
        jni->env = nullptr;
        return;
    }
    jni->require_release = 1;
}

void jni_detach_thread(const scoped_jni *jni) {
    JavaVM *vm = global_java_vm();
    if (vm != nullptr && jni->require_release) {
        vm->DetachCurrentThread();
    }
}

void release_string(char **str) {
    if (str && *str) {
        free(*str);
        *str = nullptr;
    }
}
