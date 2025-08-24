#include <jni.h>
#include <string>
#include <android/log.h>

#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, "FT8-Decoder", __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_ft4ft8byphone_ft8decoder_Ft8Decoder_getVersion(JNIEnv *env, jobject /* this */) {
    std::string version = "FT8-Decoder v1.0.0";
    return env->NewStringUTF(version.c_str());
}

// Placeholder for FT8 decoding functions
extern "C" JNIEXPORT jint JNICALL
Java_com_ft4ft8byphone_ft8decoder_Ft8Decoder_decode(JNIEnv *env, jobject /* this */,
                                                     jfloatArray audioData, jint length) {
    LOGD("Decoding FT8 signal with %d samples", length);
    // TODO: Implement actual FT8 decoding
    return 0;
}
