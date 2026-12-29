#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#include "tinyasr.h"

/* Standard UTF-8 bytes; NewStringUTF only accepts modified UTF-8. */
static jbyteArray utf8_bytes(JNIEnv *env, const char *s) {
    if (s == NULL) return NULL;
    jsize len = (jsize)strlen(s);
    jbyteArray out = (*env)->NewByteArray(env, len);
    if (out != NULL) (*env)->SetByteArrayRegion(env, out, 0, len, (const jbyte *)s);
    return out;
}

static void set_err(JNIEnv *env, jobjectArray errOut, const char *msg) {
    if (env == NULL || errOut == NULL) return;
    if ((*env)->GetArrayLength(env, errOut) < 1) return;
    const char *m = msg != NULL ? msg : "unknown";
    jstring s = (*env)->NewStringUTF(env, m);
    if (s != NULL) {
        (*env)->SetObjectArrayElement(env, errOut, 0, s);
    }
}

JNIEXPORT jint JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeLoadFile(
        JNIEnv *env, jclass clazz, jstring asrPath, jstring vadPath, jobjectArray errOut) {
    (void)clazz;
    char err[512];
    err[0] = '\0';
    if (asrPath == NULL || vadPath == NULL) {
        set_err(env, errOut, "asr/vad path is null");
        return 0;
    }
    const char *asr = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *vad = (*env)->GetStringUTFChars(env, vadPath, NULL);
    if (asr == NULL || vad == NULL) {
        if (asr) (*env)->ReleaseStringUTFChars(env, asrPath, asr);
        if (vad) (*env)->ReleaseStringUTFChars(env, vadPath, vad);
        set_err(env, errOut, "failed to read paths");
        return 0;
    }
    tinyasr_models *m = tinyasr_load_file(asr, vad, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, asrPath, asr);
    (*env)->ReleaseStringUTFChars(env, vadPath, vad);
    if (m == NULL) {
        set_err(env, errOut, err[0] ? err : "tinyasr_load_file failed");
        return 0;
    }
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeFreeModels(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env; (void)clazz;
    tinyasr_free((tinyasr_models *)(intptr_t)handle);
}

JNIEXPORT void JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeSetThreads(
        JNIEnv *env, jclass clazz, jlong handle, jint threads) {
    (void)env; (void)clazz;
    tinyasr_set_threads((tinyasr_models *)(intptr_t)handle, (uint32_t)threads);
}

JNIEXPORT jlong JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeSessionNew(
        JNIEnv *env, jclass clazz, jlong models, jstring lang, jint beam, jint lowCpu,
        jobjectArray errOut) {
    (void)clazz;
    char err[512];
    err[0] = '\0';
    if (models == 0) {
        set_err(env, errOut, "models handle is null");
        return 0;
    }
    const char *lang_c = NULL;
    if (lang != NULL) {
        lang_c = (*env)->GetStringUTFChars(env, lang, NULL);
        if (lang_c == NULL) return 0;
    }
    tinyasr_session *s = tinyasr_session_new(
            (const tinyasr_models *)(intptr_t)models,
            lang_c,
            NULL,
            (uint32_t)beam,
            (int)lowCpu,
            err,
            sizeof err);
    if (lang_c != NULL) {
        (*env)->ReleaseStringUTFChars(env, lang, lang_c);
    }
    if (s == NULL) {
        set_err(env, errOut, err[0] ? err : "tinyasr_session_new failed");
        return 0;
    }
    return (jlong)(intptr_t)s;
}

JNIEXPORT jbyteArray JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeSessionPush(
        JNIEnv *env, jclass clazz, jlong session, jfloatArray pcm, jint count) {
    (void)clazz;
    if (session == 0 || pcm == NULL || count < 0) return NULL;
    if (count > (*env)->GetArrayLength(env, pcm)) return NULL;
    jfloat *body = (*env)->GetFloatArrayElements(env, pcm, NULL);
    if (body == NULL) return NULL;
    const char *json = tinyasr_session_push((tinyasr_session *)(intptr_t)session, body, (size_t)count);
    (*env)->ReleaseFloatArrayElements(env, pcm, body, JNI_ABORT);
    return utf8_bytes(env, json);
}

JNIEXPORT jbyteArray JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeSessionFinish(
        JNIEnv *env, jclass clazz, jlong session) {
    (void)clazz;
    if (session == 0) return NULL;
    const char *json = tinyasr_session_finish((tinyasr_session *)(intptr_t)session);
    return utf8_bytes(env, json);
}

JNIEXPORT void JNICALL
Java_ru_vox_core_audio_tinyasr_TinyAsrNative_nativeSessionFree(
        JNIEnv *env, jclass clazz, jlong session) {
    (void)env; (void)clazz;
    tinyasr_session_free((tinyasr_session *)(intptr_t)session);
}
