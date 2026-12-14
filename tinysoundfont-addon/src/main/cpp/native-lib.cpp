#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <new>
#define TSF_IMPLEMENTATION
#include "third_party/tsf.h"
#define TML_IMPLEMENTATION
#include "third_party/tml.h"

namespace {
void throwError(JNIEnv* env,const char* message) {
    jclass cls=env->FindClass("java/lang/IllegalArgumentException");
    if(cls) env->ThrowNew(cls,message);
}
int byteValue(char value) { return static_cast<unsigned char>(value); }
struct Playback {
    tsf* font=nullptr;
    tml_message* first=nullptr;
    tml_message* next=nullptr;
    int rate=44100;
    uint64_t frames=0,tailStart=0;
    bool tailStarted=false,finished=false;
    ~Playback(){ if(first) tml_free(first); if(font) tsf_close(font); }

    bool init(const char* sf2,const char* midi,int sampleRate) {
        rate=sampleRate;
        font=tsf_load_filename(sf2);
        if(!font) return false;
        first=tml_load_filename(midi);
        if(!first) return false;
        next=first;
        tsf_set_output(font,TSF_STEREO_INTERLEAVED,rate,-8.0f);
        if(!tsf_set_max_voices(font,128)) return false;
        for(int ch=0;ch<16;++ch) {
            tsf_channel_set_presetnumber(font,ch,0,ch==9?1:0);
            tsf_channel_set_volume(font,ch,1.0f);
            tsf_channel_set_pan(font,ch,0.5f);
            tsf_channel_set_pitchwheel(font,ch,8192);
        }
        return true;
    }
    void event(const tml_message* m) {
        const int ch=m->channel;
        if(ch>15) return;
        switch(m->type) {
            case TML_NOTE_ON: {
                int vel=byteValue(m->velocity),key=byteValue(m->key);
                if(vel==0) tsf_channel_note_off(font,ch,key);
                else tsf_channel_note_on(font,ch,key,vel/127.0f);
                break;
            }
            case TML_NOTE_OFF: tsf_channel_note_off(font,ch,byteValue(m->key)); break;
            case TML_PROGRAM_CHANGE:
                tsf_channel_set_presetnumber(font,ch,byteValue(m->program),ch==9?1:0); break;
            case TML_CONTROL_CHANGE:
                tsf_channel_midi_control(font,ch,byteValue(m->control),byteValue(m->control_value)); break;
            case TML_PITCH_BEND:
                tsf_channel_set_pitchwheel(font,ch,static_cast<int>(m->pitch_bend)); break;
            default: break;
        }
    }
    int render(short* out,int requested) {
        if(finished || requested<=0) return 0;
        int written=0;
        while(written<requested) {
            while(next && static_cast<uint64_t>(next->time)*rate/1000ULL<=frames) {
                const tml_message* current=next; next=next->next; event(current);
            }
            if(!next && !tailStarted) {
                tailStarted=true; tailStart=frames;
                for(int ch=0;ch<16;++ch) {
                    tsf_channel_set_sustain(font,ch,0);
                    tsf_channel_note_off_all(font,ch);
                }
            }
            if(!next && tsf_active_voice_count(font)==0) { finished=true; break; }
            if(!next && frames-tailStart>static_cast<uint64_t>(rate)*10ULL) {
                for(int ch=0;ch<16;++ch) tsf_channel_sounds_off_all(font,ch);
                finished=true; break;
            }
            int amount=requested-written;
            if(next) {
                uint64_t when=static_cast<uint64_t>(next->time)*rate/1000ULL;
                if(when>frames) amount=static_cast<int>(std::min<uint64_t>(amount,when-frames));
                else continue;
            }
            if(amount<=0) continue;
            tsf_render_short(font,out+written*2,amount,0);
            frames+=static_cast<uint64_t>(amount); written+=amount;
        }
        return written;
    }
};
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lumpforge_addon_tinysoundfont_TinySoundFontPlayer_nativeCreate(
    JNIEnv* env,jobject,jstring sf2Path,jstring midiPath,jint rate) {
    if(!sf2Path||!midiPath||rate<8000||rate>192000) {
        throwError(env,"Parámetros inválidos para TinySoundFont."); return 0;
    }
    const char* sf2=env->GetStringUTFChars(sf2Path,nullptr);
    const char* midi=env->GetStringUTFChars(midiPath,nullptr);
    if(!sf2||!midi) {
        if(sf2) env->ReleaseStringUTFChars(sf2Path,sf2);
        if(midi) env->ReleaseStringUTFChars(midiPath,midi);
        throwError(env,"No se pudieron leer las rutas de los archivos."); return 0;
    }
    Playback* p=new(std::nothrow) Playback();
    bool okay=p && p->init(sf2,midi,rate);
    env->ReleaseStringUTFChars(sf2Path,sf2); env->ReleaseStringUTFChars(midiPath,midi);
    if(!okay) { delete p; throwError(env,"No se pudo cargar el .sf2 o el archivo MIDI."); return 0; }
    return reinterpret_cast<jlong>(p);
}
extern "C" JNIEXPORT jint JNICALL
Java_com_lumpforge_addon_tinysoundfont_TinySoundFontPlayer_nativeRender(
    JNIEnv* env,jobject,jlong handle,jshortArray output) {
    auto* p=reinterpret_cast<Playback*>(handle);
    if(!p||!output) return 0;
    jsize len=env->GetArrayLength(output);
    if(len<2) return 0;
    jshort* data=env->GetShortArrayElements(output,nullptr);
    if(!data) return 0;
    int count=p->render(reinterpret_cast<short*>(data),static_cast<int>(len/2));
    env->ReleaseShortArrayElements(output,data,0);
    return count;
}
extern "C" JNIEXPORT void JNICALL
Java_com_lumpforge_addon_tinysoundfont_TinySoundFontPlayer_nativeDestroy(
    JNIEnv*,jobject,jlong handle) {
    delete reinterpret_cast<Playback*>(handle);
}
