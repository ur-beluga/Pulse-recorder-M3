#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>

#ifdef PULSE_HAS_TINYASR
#include "tinyasr.h"
#endif

#define LOG_TAG "PulseTinyASR"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

typedef struct {
    char *data;
    size_t len;
    size_t cap;
} StrBuf;

static int sb_init(StrBuf *sb, size_t initial_cap) {
    sb->data = (char *)malloc(initial_cap);
    if (!sb->data) return 0;
    sb->len = 0;
    sb->cap = initial_cap;
    sb->data[0] = '\0';
    return 1;
}

static int sb_append_n(StrBuf *sb, const char *s, size_t n) {
    if (sb->len + n + 1 > sb->cap) {
        size_t new_cap = sb->cap * 2;
        while (new_cap < sb->len + n + 1) new_cap *= 2;
        char *grown = (char *)realloc(sb->data, new_cap);
        if (!grown) return 0;
        sb->data = grown;
        sb->cap = new_cap;
    }
    memcpy(sb->data + sb->len, s, n);
    sb->len += n;
    sb->data[sb->len] = '\0';
    return 1;
}

static int sb_append(StrBuf *sb, const char *s) {
    return sb_append_n(sb, s, strlen(s));
}

static void sb_free(StrBuf *sb) {
    free(sb->data);
    sb->data = NULL;
    sb->len = 0;
    sb->cap = 0;
}

static void set_error(JNIEnv *env, jobjectArray errOut, const char *msg) {
    if (!errOut || !msg) return;
    if ((*env)->GetArrayLength(env, errOut) > 0) {
        jstring js = (*env)->NewStringUTF(env, msg);
        (*env)->SetObjectArrayElement(env, errOut, 0, js);
        (*env)->DeleteLocalRef(env, js);
    }
}

JNIEXPORT jboolean JNICALL
Java_com_pulse_recorder_asr_TinyAsrNative_nativeIsAvailable(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
#ifdef PULSE_HAS_TINYASR
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jint JNICALL
Java_com_pulse_recorder_asr_TinyAsrNative_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
#ifdef PULSE_HAS_TINYASR
    return (jint)tinyasr_version();
#else
    return 10;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_pulse_recorder_asr_TinyAsrNative_nativeLoadModels(
    JNIEnv *env,
    jclass clazz,
    jstring asrPath,
    jstring vadPath,
    jstring paraPath,
    jint threads,
    jobjectArray errOut
) {
    (void)clazz;
#ifndef PULSE_HAS_TINYASR
    (void)asrPath;
    (void)vadPath;
    (void)paraPath;
    (void)threads;
    set_error(env, errOut, "TinyASR native library was not compiled into this APK.");
    return 0;
#else
    if (!asrPath || !vadPath) {
        set_error(env, errOut, "Missing ASR or VAD model path.");
        return 0;
    }
    const char *cAsr = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *cVad = (*env)->GetStringUTFChars(env, vadPath, NULL);
    if (!cAsr || !cVad) {
        if (cAsr) (*env)->ReleaseStringUTFChars(env, asrPath, cAsr);
        if (cVad) (*env)->ReleaseStringUTFChars(env, vadPath, cVad);
        set_error(env, errOut, "Failed to read model path strings.");
        return 0;
    }

    char err[512];
    err[0] = '\0';
    tinyasr_models *m = tinyasr_load_file(cAsr, cVad, err, sizeof(err));

    (*env)->ReleaseStringUTFChars(env, asrPath, cAsr);
    (*env)->ReleaseStringUTFChars(env, vadPath, cVad);

    if (!m) {
        LOGE("tinyasr_load_file failed: %s", err);
        set_error(env, errOut, err[0] ? err : "Failed to load TinyASR model file.");
        return 0;
    }

    if (paraPath) {
        const char *cPara = (*env)->GetStringUTFChars(env, paraPath, NULL);
        if (cPara) {
            char paraErr[256];
            paraErr[0] = '\0';
            (void)tinyasr_set_para_file(m, cPara, paraErr, sizeof(paraErr));
            if (paraErr[0] != '\0') {
                LOGE("tinyasr_set_para_file warning: %s", paraErr);
            }
            (*env)->ReleaseStringUTFChars(env, paraPath, cPara);
        }
    }

    uint32_t t = (threads > 0 && threads <= 8) ? (uint32_t)threads : 2u;
    tinyasr_set_threads(m, t);

    return (jlong)(intptr_t)m;
#endif
}

JNIEXPORT void JNICALL
Java_com_pulse_recorder_asr_TinyAsrNative_nativeFreeModels(
    JNIEnv *env,
    jclass clazz,
    jlong handle
) {
    (void)env;
    (void)clazz;
#ifdef PULSE_HAS_TINYASR
    if (handle != 0) {
        tinyasr_free((tinyasr_models *)(intptr_t)handle);
    }
#else
    (void)handle;
#endif
}

JNIEXPORT jbyteArray JNICALL
Java_com_pulse_recorder_asr_TinyAsrNative_nativeTranscribeFile(
    JNIEnv *env,
    jclass clazz,
    jlong handle,
    jstring lang,
    jfloatArray pcm16k,
    jint beam,
    jobjectArray errOut
) {
    (void)clazz;
#ifndef PULSE_HAS_TINYASR
    (void)handle;
    (void)lang;
    (void)pcm16k;
    (void)beam;
    set_error(env, errOut, "TinyASR native library is unavailable in this build.");
    return NULL;
#else
    if (handle == 0 || !lang || !pcm16k) {
        set_error(env, errOut, "Invalid transcription arguments.");
        return NULL;
    }

    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    const char *cLang = (*env)->GetStringUTFChars(env, lang, NULL);
    if (!cLang) {
        set_error(env, errOut, "Failed to read language code.");
        return NULL;
    }

    char err[512];
    err[0] = '\0';
    uint32_t b = (beam > 0) ? (uint32_t)beam : 0u;
    tinyasr_file *f = tinyasr_file_new(m, cLang, b, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, lang, cLang);

    if (!f) {
        LOGE("tinyasr_file_new failed: %s", err);
        set_error(env, errOut, err[0] ? err : "Could not create TinyASR transcription session.");
        return NULL;
    }

    jsize totalSamples = (*env)->GetArrayLength(env, pcm16k);
    jfloat *samples = (*env)->GetFloatArrayElements(env, pcm16k, NULL);
    if (!samples) {
        tinyasr_file_free(f);
        set_error(env, errOut, "Out of memory reading audio buffer.");
        return NULL;
    }

    StrBuf out;
    if (!sb_init(&out, 4096) || !sb_append(&out, "[")) {
        (*env)->ReleaseFloatArrayElements(env, pcm16k, samples, JNI_ABORT);
        tinyasr_file_free(f);
        sb_free(&out);
        set_error(env, errOut, "Out of memory allocating transcript buffer.");
        return NULL;
    }

    int pieceCount = 0;
    const jsize chunkSize = 16000; // 1.0s at 16 kHz
    for (jsize offset = 0; offset < totalSamples; offset += chunkSize) {
        jsize n = totalSamples - offset;
        if (n > chunkSize) n = chunkSize;
        tinyasr_file_push(f, (const float *)(samples + offset), (size_t)n);

        const char *jsonPiece = NULL;
        while ((jsonPiece = tinyasr_file_next(f)) != NULL) {
            if (pieceCount > 0 && !sb_append(&out, ",")) {
                goto oom;
            }
            if (!sb_append(&out, jsonPiece)) {
                goto oom;
            }
            pieceCount++;
        }
    }

    tinyasr_file_finish(f);
    const char *tailPiece = NULL;
    while ((tailPiece = tinyasr_file_next(f)) != NULL) {
        if (pieceCount > 0 && !sb_append(&out, ",")) {
            goto oom;
        }
        if (!sb_append(&out, tailPiece)) {
            goto oom;
        }
        pieceCount++;
    }

    if (!sb_append(&out, "]")) {
        goto oom;
    }

    (*env)->ReleaseFloatArrayElements(env, pcm16k, samples, JNI_ABORT);
    tinyasr_file_free(f);

    jbyteArray result = (*env)->NewByteArray(env, (jsize)out.len);
    if (result != NULL && out.len > 0) {
        (*env)->SetByteArrayRegion(env, result, 0, (jsize)out.len, (const jbyte *)out.data);
    }
    sb_free(&out);
    return result;

oom:
    (*env)->ReleaseFloatArrayElements(env, pcm16k, samples, JNI_ABORT);
    tinyasr_file_free(f);
    sb_free(&out);
    set_error(env, errOut, "Out of memory collecting transcript output.");
    return NULL;
#endif
}
