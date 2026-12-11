/*
 * Thin JNI bridge to a NEXIQ RP1210 driver library (loaded at run time with dlopen).
 * The function signatures follow the public TMC RP1210 API. Nothing here sends on its own:
 * Kotlin decides what to send, and the app's rules gate it.
 */
#include <jni.h>
#include <dlfcn.h>
#include <string.h>
#include <stdlib.h>
#include <android/log.h>
#include <stdio.h>

#define TAG "nexiqbridge"
#define IOCTL_SET_DATA_PATH 0x102
#define IOCTL_SELECT_DEVICE 0x103

typedef struct { unsigned char *p; } STR_ARG;

typedef short (*ConnectFn)(unsigned int, short, char *, long, long, short);
typedef short (*DisconnectFn)(short);
typedef short (*ReadFn)(short, char *, short, short);
typedef short (*SendFn)(short, char *, short, short, short);
typedef short (*CommandFn)(short, short, char *, short);
typedef short (*DetailedVersionFn)(short, char *, char *, char *);
typedef short (*ErrorMsgFn)(short, char *);
typedef short (*HwStatusFn)(short, char *, short, short);
typedef short (*IoctlFn)(short, unsigned long, void *, void *);

static ConnectFn pConnect; static DisconnectFn pDisconnect; static ReadFn pRead; static SendFn pSend;
static CommandFn pCommand; static DetailedVersionFn pVersion; static ErrorMsgFn pErrorMsg;
static HwStatusFn pHwStatus; static IoctlFn pIoctl;

JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_load(JNIEnv *env, jobject thiz, jstring jlib) {
    const char *lib = (*env)->GetStringUTFChars(env, jlib, NULL);
    void *h = dlopen(lib, RTLD_GLOBAL | RTLD_NOW);
    (*env)->ReleaseStringUTFChars(env, jlib, lib);
    if (!h) { __android_log_print(ANDROID_LOG_ERROR, TAG, "dlopen failed: %s", dlerror()); return -1; }
    pConnect = (ConnectFn) dlsym(h, "RP1210_ClientConnect");
    pDisconnect = (DisconnectFn) dlsym(h, "RP1210_ClientDisconnect");
    pRead = (ReadFn) dlsym(h, "RP1210_ReadMessage");
    pSend = (SendFn) dlsym(h, "RP1210_SendMessage");
    pCommand = (CommandFn) dlsym(h, "RP1210_SendCommand");
    pVersion = (DetailedVersionFn) dlsym(h, "RP1210_ReadDetailedVersion");
    pErrorMsg = (ErrorMsgFn) dlsym(h, "RP1210_GetErrorMsg");
    pHwStatus = (HwStatusFn) dlsym(h, "RP1210_GetHardwareStatus");
    pIoctl = (IoctlFn) dlsym(h, "RP1210_Ioctl");
    if (!pConnect || !pDisconnect || !pRead || !pSend || !pCommand || !pVersion || !pErrorMsg || !pHwStatus || !pIoctl) return -2;
    return 0;
}

static jint strIoctl(JNIEnv *env, unsigned long id, jstring js) {
    if (!pIoctl) return -1;
    const char *s = (*env)->GetStringUTFChars(env, js, NULL);
    /* The driver may keep the pointer, so each ioctl keeps one static copy that is replaced, not leaked. */
    static char *kept[2];
    int slot = id == IOCTL_SET_DATA_PATH ? 0 : 1;
    char *copy = strdup(s);
    (*env)->ReleaseStringUTFChars(env, js, s);
    if (!copy) return -4;
    STR_ARG a = { (unsigned char *) copy };
    short r = pIoctl(0, id, &a, NULL);
    free(kept[slot]);
    kept[slot] = copy;
    return r;
}

JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_setDataPath(JNIEnv *env, jobject thiz, jstring path) {
    return strIoctl(env, IOCTL_SET_DATA_PATH, path);
}

JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_connect(JNIEnv *env, jobject thiz, jstring mac, jstring protocol) {
    if (!pConnect) return -1;
    strIoctl(env, IOCTL_SELECT_DEVICE, mac);
    const char *p = (*env)->GetStringUTFChars(env, protocol, NULL);
    char proto[64]; strncpy(proto, p, sizeof proto - 1); proto[sizeof proto - 1] = 0;
    (*env)->ReleaseStringUTFChars(env, protocol, p);
    return pConnect(0, 2, proto, 1024 * 1024, 1024 * 1024, 0);
}

JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_command(JNIEnv *env, jobject thiz, jint cmd, jint client, jbyteArray data) {
    if (!pCommand) return -1;
    jsize n = data ? (*env)->GetArrayLength(env, data) : 0;
    char buf[64] = {0};
    if (n > (jsize) sizeof buf) return -3;
    if (n) (*env)->GetByteArrayRegion(env, data, 0, n, (jbyte *) buf);
    return pCommand((short) cmd, (short) client, buf, (short) n);
}

/*
 * Reads messages without blocking until none are left or [out] is nearly full.
 * Each is written as a 2-byte little-endian length then the RP1210 message.
 * Returns the bytes written, or the driver's (negative) error code when the first read fails.
 */
JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_readBatch(JNIEnv *env, jobject thiz, jint client, jbyteArray out) {
    if (!pRead) return -1;
    jsize cap = (*env)->GetArrayLength(env, out);
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    if (!dst) return -4;
    char msg[2048];
    jint used = 0, err = 0;
    while (used + 2 + (jint) sizeof msg <= cap) {
        short n = pRead((short) client, msg, (short) sizeof msg, 0);
        if (n < 0) { if (used == 0) err = n; break; }
        if (n == 0) break;
        dst[used] = (jbyte) (n & 0xFF); dst[used + 1] = (jbyte) ((n >> 8) & 0xFF);
        memcpy(dst + used + 2, msg, n);
        used += 2 + n;
    }
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return err ? err : used;
}

JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_send(JNIEnv *env, jobject thiz, jint client, jbyteArray msg) {
    if (!pSend) return -1;
    jsize n = (*env)->GetArrayLength(env, msg);
    char buf[2048];
    if (n > (jsize) sizeof buf) return -3;
    (*env)->GetByteArrayRegion(env, msg, 0, n, (jbyte *) buf);
    return pSend((short) client, buf, (short) n, 0, 0);
}

JNIEXPORT jbyteArray JNICALL Java_com_j1939monitor_adapter_Rp1210Native_hardwareStatus(JNIEnv *env, jobject thiz, jint client) {
    if (!pHwStatus) return NULL;
    char buf[64] = {0};
    short r = pHwStatus((short) client, buf, sizeof buf, 0);
    if (r != 0) return NULL;
    jbyteArray a = (*env)->NewByteArray(env, sizeof buf);
    (*env)->SetByteArrayRegion(env, a, 0, sizeof buf, (jbyte *) buf);
    return a;
}

JNIEXPORT jstring JNICALL Java_com_j1939monitor_adapter_Rp1210Native_versions(JNIEnv *env, jobject thiz, jint client) {
    if (!pVersion) return NULL;
    char api[64] = {0}, dll[64] = {0}, fw[64] = {0};
    if (pVersion((short) client, api, dll, fw) != 0) return NULL;
    char out[200];
    snprintf(out, sizeof out, "%s;%s;%s", api, dll, fw);
    return (*env)->NewStringUTF(env, out);
}

JNIEXPORT jstring JNICALL Java_com_j1939monitor_adapter_Rp1210Native_errorText(JNIEnv *env, jobject thiz, jint code) {
    char buf[256] = {0};
    if (!pErrorMsg || pErrorMsg((short) code, buf) != 0) snprintf(buf, sizeof buf, "error %d", code);
    return (*env)->NewStringUTF(env, buf);
}

JNIEXPORT jint JNICALL Java_com_j1939monitor_adapter_Rp1210Native_disconnect(JNIEnv *env, jobject thiz, jint client) {
    return pDisconnect ? pDisconnect((short) client) : -1;
}
