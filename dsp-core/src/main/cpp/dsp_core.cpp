#include <jni.h>
#include <string>
#include <android/log.h>

#define LOGD(...) __android_log_print(ANDROID_LOG_DEBUG, "DSP-Core", __VA_ARGS__)

extern "C" JNIEXPORT jstring JNICALL
Java_com_ft4ft8byphone_dsp_DspCore_getVersion(JNIEnv *env, jobject /* this */) {
    std::string version = "DSP-Core v1.0.0";
    return env->NewStringUTF(version.c_str());
}

// Placeholder for DSP processing functions
extern "C" JNIEXPORT jint JNICALL
Java_com_ft4ft8byphone_dsp_DspCore_processAudio(JNIEnv *env, jobject /* this */,
                                                 jfloatArray input, jint length) {
    LOGD("Processing audio with %d samples", length);
    // TODO: Implement actual DSP processing
    return 0;
}
