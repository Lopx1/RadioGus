// Puente JNI fino entre el Túnel (TunelProjectM.kt) y libprojectM.
// Todo se llama desde el hilo de GL de la vista, con el contexto EGL actual.
// Los presets llegan ya leídos de assets (texto); la rotación entre ellos se hace acá,
// sin la biblioteca de playlist de projectM.

#include <jni.h>
#include <android/log.h>
#include <projectM-4/projectM.h>
#include <string>
#include <vector>

#define LOG_TAG "MiRadioTunel"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace {

struct Tunel {
    projectm_handle pm = nullptr;
    std::vector<std::string> nombres;
    std::vector<std::string> datos;
    int actual = -1;
    bool pideCambio = false;
    int fallas = 0;
};

void alPedirCambio(bool /*corteSeco*/, void* usuario) {
    static_cast<Tunel*>(usuario)->pideCambio = true;
}

void alFallar(const char* /*archivo*/, const char* mensaje, void* usuario) {
    auto* t = static_cast<Tunel*>(usuario);
    LOGW("Preset falló (%s): %s", t->actual >= 0 ? t->nombres[t->actual].c_str() : "?", mensaje ? mensaje : "");
    t->fallas++;
    t->pideCambio = true;
}

void cargarSiguiente(Tunel* t, bool suave) {
    if (t->datos.empty()) return;
    t->actual = (t->actual + 1) % static_cast<int>(t->datos.size());
    LOGI("Preset: %s", t->nombres[t->actual].c_str());
    projectm_load_preset_data(t->pm, t->datos[t->actual].c_str(), suave);
}

std::string texto(JNIEnv* env, jstring s) {
    if (s == nullptr) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string r(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return r;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_crear(JNIEnv* env, jclass, jint ancho, jint alto, jstring texturas,
                                            jint mallaAncho, jint mallaAlto, jint fps, jint segundosPorPreset,
                                            jint segundosTransicion) {
    projectm_handle pm = projectm_create();
    if (pm == nullptr) {
        LOGW("projectm_create devolvió null");
        return 0;
    }
    auto* t = new Tunel();
    t->pm = pm;
    std::string ruta = texto(env, texturas);
    const char* rutas[] = {ruta.c_str()};
    if (!ruta.empty()) projectm_set_texture_search_paths(pm, rutas, 1);
    projectm_set_window_size(pm, ancho, alto);
    projectm_set_mesh_size(pm, mallaAncho, mallaAlto);
    projectm_set_fps(pm, fps);
    projectm_set_aspect_correction(pm, true);
    // Nada de cortes secos con los golpes: solo transiciones suaves y largas
    projectm_set_hard_cut_enabled(pm, false);
    projectm_set_preset_duration(pm, segundosPorPreset);
    projectm_set_soft_cut_duration(pm, segundosTransicion);
    projectm_set_preset_switch_requested_event_callback(pm, alPedirCambio, t);
    projectm_set_preset_switch_failed_event_callback(pm, alFallar, t);
    int ma = 0, mi = 0, pa = 0;
    projectm_get_version_components(&ma, &mi, &pa);
    LOGI("projectM %d.%d.%d listo (%dx%d, malla %dx%d)", ma, mi, pa, ancho, alto, mallaAncho, mallaAlto);
    return reinterpret_cast<jlong>(t);
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_agregarPreset(JNIEnv* env, jclass, jlong h, jstring nombre, jstring datos) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr) return;
    t->nombres.push_back(texto(env, nombre));
    t->datos.push_back(texto(env, datos));
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_empezar(JNIEnv*, jclass, jlong h, jint primero) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr || t->datos.empty()) return;
    t->actual = (primero - 1 + static_cast<int>(t->datos.size())) % static_cast<int>(t->datos.size());
    cargarSiguiente(t, false);
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_tamano(JNIEnv*, jclass, jlong h, jint ancho, jint alto) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t != nullptr) projectm_set_window_size(t->pm, ancho, alto);
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_pcm(JNIEnv* env, jclass, jlong h, jfloatArray muestras, jint cuantas) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr || cuantas <= 0) return;
    jfloat* m = env->GetFloatArrayElements(muestras, nullptr);
    if (m == nullptr) return;
    projectm_pcm_add_float(t->pm, m, static_cast<unsigned int>(cuantas), PROJECTM_MONO);
    env->ReleaseFloatArrayElements(muestras, m, JNI_ABORT);
}

/** Dibuja un cuadro. Devuelve cuántos presets fallaron hasta ahora (para que Kotlin decida si rendirse). */
JNIEXPORT jint JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_cuadro(JNIEnv*, jclass, jlong h) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr) return -1;
    projectm_opengl_render_frame(t->pm);
    // Cambiar de preset fuera del render (el pedido llega desde adentro de render_frame)
    int vueltas = 0;
    while (t->pideCambio && vueltas++ < 3) {
        t->pideCambio = false;
        cargarSiguiente(t, true);
    }
    return t->fallas;
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_siguiente(JNIEnv*, jclass, jlong h, jboolean suave) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t != nullptr) cargarSiguiente(t, suave);
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_destruir(JNIEnv*, jclass, jlong h) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr) return;
    projectm_destroy(t->pm);
    delete t;
}

} // extern "C"
