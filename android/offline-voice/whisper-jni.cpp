#include <jni.h>
#include <cstdint>
#include <algorithm>
#include <string>
#include <vector>
#include "whisper.h"

namespace {
void discard_log(enum ggml_log_level, const char *, void *) {}
whisper_context * as_context(jlong handle) {
    return reinterpret_cast<whisper_context *>(static_cast<intptr_t>(handle));
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_id_tamanbermain_app_VoiceAnswerRecognizer_nativeInit(JNIEnv *env,jclass,jstring path) {
    if (!path) return 0;
    const char *filename=env->GetStringUTFChars(path,nullptr);
    if (!filename) return 0;
    whisper_log_set(discard_log,nullptr);
    whisper_context_params cfg=whisper_context_default_params();
    cfg.use_gpu=false;
    whisper_context *ctx=whisper_init_from_file_with_params(filename,cfg);
    env->ReleaseStringUTFChars(path,filename);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(ctx));
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_id_tamanbermain_app_VoiceAnswerRecognizer_nativeRecognize(JNIEnv *env,jclass,jlong handle,jshortArray samples,jint threads) {
    whisper_context *ctx=as_context(handle);
    if(!ctx||!samples)return nullptr;
    jsize n=env->GetArrayLength(samples);
    if(n<1600||n>112000)return nullptr;
    std::vector<jshort> pcm(static_cast<size_t>(n));
    env->GetShortArrayRegion(samples,0,n,pcm.data());
    if(env->ExceptionCheck())return nullptr;
    std::vector<float> audio(static_cast<size_t>(n));
    for(jsize i=0;i<n;++i)audio[i]=static_cast<float>(pcm[i])/32768.0f;
    std::fill(pcm.begin(),pcm.end(),0);
    whisper_full_params p=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    p.language="id";
    p.detect_language=false;
    p.translate=false;
    p.no_context=true;
    p.no_timestamps=true;
    p.single_segment=true;
    p.print_special=false;p.print_progress=false;p.print_realtime=false;p.print_timestamps=false;
    p.n_threads=threads>0?threads:1;
    p.max_tokens=32;
    p.temperature=0.0f;p.temperature_inc=0.0f;
    p.no_speech_thold=0.65f;
    p.suppress_blank=true;
    const int rc=whisper_full(ctx,p,audio.data(),n);
    std::fill(audio.begin(),audio.end(),0.0f);
    if(rc!=0)return nullptr;
    std::string text;
    const int count=whisper_full_n_segments(ctx);
    for(int i=0;i<count;++i){
        if(whisper_full_get_segment_no_speech_prob(ctx,i)>0.65f)continue;
        if(const char *segment=whisper_full_get_segment_text(ctx,i))text+=segment;
    }
    jbyteArray result=env->NewByteArray(static_cast<jsize>(text.size()));
    if(result&&!text.empty())env->SetByteArrayRegion(result,0,static_cast<jsize>(text.size()),reinterpret_cast<const jbyte *>(text.data()));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_id_tamanbermain_app_VoiceAnswerRecognizer_nativeFree(JNIEnv *,jclass,jlong handle) {
    if(auto *ctx=as_context(handle))whisper_free(ctx);
}
