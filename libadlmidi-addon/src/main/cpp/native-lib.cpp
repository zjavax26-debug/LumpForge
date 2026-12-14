#include <jni.h>
#include <algorithm>
#include <new>
#include <string>
#include "adlmidi.h"

namespace {
struct PlayerHandle {
    ADL_MIDIPlayer* device = nullptr;
    ~PlayerHandle() {
        if (device) { adl_close(device); device = nullptr; }
    }
};

void throwJava(JNIEnv* env, const char* message) {
    jclass exceptionClass = env->FindClass("java/lang/IllegalStateException");
    if (exceptionClass) {
        env->ThrowNew(exceptionClass, message ? message : "Native libADLMIDI error.");
    }
}

std::string deviceError(ADL_MIDIPlayer* device) {
    const char* detail = device ? adl_errorInfo(device) : adl_errorString();
    if (detail && detail[0] != '\0') return std::string(detail);
    return "libADLMIDI could not initialize the device or open the MIDI file.";
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_lumpforge_addon_libadlmidi_LibAdlMidiPlayer_nativeCreate(
    JNIEnv* env, jobject, jstring midiPath, jint sampleRate) {
    if (!midiPath || sampleRate < 8000 || sampleRate > 96000) {
        throwJava(env, "The MIDI path or sample rate is invalid.");
        return 0;
    }
    const char* pathChars = env->GetStringUTFChars(midiPath, nullptr);
    if (!pathChars) {
        throwJava(env, "Could not read the MIDI file path.");
        return 0;
    }
    const std::string path(pathChars);
    env->ReleaseStringUTFChars(midiPath, pathChars);

    PlayerHandle* handle = new (std::nothrow) PlayerHandle();
    if (!handle) {
        throwJava(env, "Not enough memory to create libADLMIDI.");
        return 0;
    }
    handle->device = adl_init(static_cast<long>(sampleRate));
    if (!handle->device) {
        const std::string detail = deviceError(nullptr);
        delete handle;
        throwJava(env, detail.c_str());
        return 0;
    }
    if (adl_switchEmulator(handle->device, ADLMIDI_EMU_DOSBOX) < 0 ||
        adl_setNumChips(handle->device, 1) < 0 ||
        adl_setBank(handle->device, 0) < 0 ||
        adl_openFile(handle->device, path.c_str()) < 0) {
        const std::string detail = deviceError(handle->device);
        delete handle;
        throwJava(env, detail.c_str());
        return 0;
    }
    return reinterpret_cast<jlong>(handle);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lumpforge_addon_libadlmidi_LibAdlMidiPlayer_nativeRender(
    JNIEnv* env, jobject, jlong nativeHandle, jshortArray output) {
    auto* handle = reinterpret_cast<PlayerHandle*>(nativeHandle);
    if (!handle || !handle->device || !output) return 0;
    const jsize length = env->GetArrayLength(output);
    const int requestedSamples = static_cast<int>(length - (length % 2));
    if (requestedSamples <= 0) return 0;
    jshort* samples = env->GetShortArrayElements(output, nullptr);
    if (!samples) return 0;

    const int rendered = adl_play(
        handle->device, requestedSamples, reinterpret_cast<short*>(samples));
    env->ReleaseShortArrayElements(output, samples, 0);
    if (rendered < 0) {
        const std::string detail = deviceError(handle->device);
        throwJava(env, detail.c_str());
        return 0;
    }
    // ADLMIDI counts interleaved samples, not stereo frames.
    return static_cast<jint>(std::min(rendered, requestedSamples));
}

extern "C" JNIEXPORT void JNICALL
Java_com_lumpforge_addon_libadlmidi_LibAdlMidiPlayer_nativeDestroy(
    JNIEnv*, jobject, jlong nativeHandle) {
    delete reinterpret_cast<PlayerHandle*>(nativeHandle);
}
