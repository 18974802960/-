// Local English voice. The Flite notices are packaged in assets/Flite-COPYING.txt.
#include <jni.h>
#include <flite.h>

extern cst_voice *register_cmu_us_slt(const char *);
JNIEXPORT jshortArray JNICALL
Java_studio_jianliu_create_English_synthesize(JNIEnv *env,jclass cl,jstring input) {
    static cst_voice *voice = NULL;
    if (!voice) {
        flite_init();
        voice = register_cmu_us_slt(NULL);
    }
    if (!voice || !input) return NULL;
    const char *text = (*env)->GetStringUTFChars(env,input,NULL);
    if (!text) return NULL;
    cst_wave *wav = flite_text_to_wave(text,voice);
    (*env)->ReleaseStringUTFChars(env,input,text);
    if (!wav) return NULL;
    jshortArray result = NULL;
    if (wav->sample_rate == 16000 && wav->num_channels == 1 && wav->num_samples > 0 && wav->num_samples <= 16000*120) {
        result = (*env)->NewShortArray(env,wav->num_samples);
        if (result) (*env)->SetShortArrayRegion(env,result,0,wav->num_samples,wav->samples);
    }
    delete_wave(wav);
    return result;
}
