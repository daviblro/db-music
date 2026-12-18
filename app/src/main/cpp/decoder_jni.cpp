// JNI bridge for the custom decoder (decoder.h). Class: app.musicplayer.playback.decoder.NativeDecoder

#include <jni.h>
#include "decoder.h"

namespace {
Decoder *handle(jlong h) { return reinterpret_cast<Decoder *>(h); }
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_app_musicplayer_playback_decoder_NativeDecoder_nativeOpen(JNIEnv *, jclass, jint fd) {
    return reinterpret_cast<jlong>(decoderOpen(fd));
}

JNIEXPORT jlongArray JNICALL
Java_app_musicplayer_playback_decoder_NativeDecoder_nativeInfo(JNIEnv *env, jclass, jlong h) {
    DecoderInfo i = decoderInfo(handle(h));
    jlong v[4] = {i.sampleRate, i.channels, i.totalFrames, i.kind};
    jlongArray arr = env->NewLongArray(4);
    env->SetLongArrayRegion(arr, 0, 4, v);
    return arr;
}

JNIEXPORT jint JNICALL
Java_app_musicplayer_playback_decoder_NativeDecoder_nativeRead(JNIEnv *env, jclass, jlong h, jobject buffer, jint maxFrames) {
    Decoder *d = handle(h);
    auto *out = static_cast<float *>(env->GetDirectBufferAddress(buffer));
    jlong cap = env->GetDirectBufferCapacity(buffer);
    int channels = decoderInfo(d).channels;
    if (!out || channels <= 0) return -1;
    int frames = maxFrames;
    if ((jlong) frames * channels * 4 > cap) frames = (int) (cap / (channels * 4));
    return decoderRead(d, out, frames);
}

JNIEXPORT jboolean JNICALL
Java_app_musicplayer_playback_decoder_NativeDecoder_nativeSeek(JNIEnv *, jclass, jlong h, jlong frame) {
    return decoderSeek(handle(h), frame) ? JNI_TRUE : JNI_FALSE;
}

/** UTF-8 bytes, decoded on the Kotlin side (NewStringUTF rejects 4-byte sequences). */
JNIEXPORT jobjectArray JNICALL
Java_app_musicplayer_playback_decoder_NativeDecoder_nativeTags(JNIEnv *env, jclass, jlong h) {
    std::vector<std::string> tags = decoderTags(handle(h));
    jobjectArray arr = env->NewObjectArray((jsize) tags.size(), env->FindClass("[B"), nullptr);
    for (size_t i = 0; i < tags.size(); i++) {
        const std::string &v = tags[i];
        jbyteArray b = env->NewByteArray((jsize) v.size());
        env->SetByteArrayRegion(b, 0, (jsize) v.size(), reinterpret_cast<const jbyte *>(v.data()));
        env->SetObjectArrayElement(arr, (jsize) i, b);
        env->DeleteLocalRef(b);
    }
    return arr;
}

JNIEXPORT void JNICALL
Java_app_musicplayer_playback_decoder_NativeDecoder_nativeClose(JNIEnv *, jclass, jlong h) {
    decoderClose(handle(h));
}

} // extern "C"
