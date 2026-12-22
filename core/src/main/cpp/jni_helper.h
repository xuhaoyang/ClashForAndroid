#pragma once

#include <jni.h>
#include <stdlib.h>

#ifdef __cplusplus
extern "C" {
#endif

void initialize_jni(JavaVM *vm, JNIEnv *env);

bool jni_ready();

JavaVM *global_java_vm();

char *jni_get_string(JNIEnv *env, jstring str);

jstring jni_new_string(JNIEnv *env, const char *str);

int jni_catch_exception(JNIEnv *env);

typedef struct {
    JNIEnv *env;
    int require_release;
} scoped_jni;

void jni_attach_thread(scoped_jni *jni);

void jni_detach_thread(const scoped_jni *jni);

void release_string(char **str);

#define ATTACH_JNI() scoped_jni _jni; jni_attach_thread(&_jni);
#define DETACH_JNI() jni_detach_thread(&_jni);

#define find_class(name) env->FindClass(name)
#define new_global(obj) env->NewGlobalRef(obj)
#define del_global(obj) env->DeleteGlobalRef(obj)
#define find_method(clazz, name, sig) env->GetMethodID(clazz, name, sig)

#define get_string(str) jni_get_string(env, str)
#define new_string(str) jni_new_string(env, str)

#ifdef __cplusplus
}
#endif