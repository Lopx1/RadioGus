// Puente JNI fino entre el Túnel (TunelProjectM.kt) y libprojectM.
// Todo se llama desde el hilo de GL de la vista, con el contexto EGL actual.
// Los presets llegan ya leídos de assets (texto); la rotación entre ellos se hace acá,
// sin la biblioteca de playlist de projectM.

#include <jni.h>
#include <android/log.h>
#include <projectM-4/projectM.h>
#include <GLES3/gl3.h>
#include <chrono>
#include <cmath>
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
    int ancho = 1;
    int alto = 1;
    // Paseo de la imagen entera (ver más abajo): la textura donde se copia lo dibujado y lo que la vuelve a dibujar corrida
    GLuint tex = 0;
    GLuint prog = 0;
    GLuint vao = 0;
    int texAncho = 0;
    int texAlto = 0;
    GLint uPaseo = -1;
    bool sinPaseo = false;
    // Limitador de destellos: brillo medio "permitido" del cuadro, guardado en dos texturas de 1x1 que se turnan
    GLuint progLum = 0;
    GLuint lumTex[2] = {0, 0};
    GLuint lumFbo = 0;
    int lumActual = 0;
    GLint uLumSube = -1;
    GLint uLumTop = -1;
    GLint uLumTope = -1;
    GLint uLimitar = -1;
    bool sinLimite = false;
    // Golpes de graves, medidos acá con lo que llega de pcm(): el dibujo "respira" con cada golpe
    float graveSuave = 0.0f;
    float bajoRapido = 0.0f;
    float bajoLento = 0.0f;
    float pulso = 0.0f;
    std::chrono::steady_clock::time_point inicio = std::chrono::steady_clock::now();
};

/*
 * El punto de fuga de un túnel (el centro de donde sale todo) y cualquier cosa fija que el preset dibuje en
 * el medio quedarían clavados en el mismo lugar de la tele para siempre, y la queman. Para que nunca pase,
 * en cada cuadro se copia lo que dibujó projectM y se vuelve a dibujar ampliado (PASEO_ESCALA) y corrido
 * despacio en una curva tipo Lissajous (períodos de 2 a 3 minutos): el centro recorre +-15 % de
 * la pantalla en cada eje (escala 1,30: sobra justo eso de cada lado, así no aparecen bordes). Sirve para
 * cualquier preset, tenga o no shaders propios. Si algo falla en la GPU, se deja la imagen como la dejó projectM.
 *
 * En el mismo paso va un limitador de destellos (es para un señor mayor, en un auto, de noche): se mide el brillo
 * medio del cuadro (el último nivel de los mipmaps) y se deja subir como mucho LIMITE_SUBE por cuadro; si un golpe
 * de música lo quiere subir de golpe, todo el cuadro se oscurece lo justo para que suba despacio. Bajar es libre.
 * Además el brillo medio nunca pasa de LIMITE_MAXIMO (un cuadro todo blanco encandila de noche).
 */
constexpr float PASEO_ESCALA = 1.30f;
constexpr float LIMITE_SUBE = 0.015f;
constexpr float LIMITE_MAXIMO = 0.42f;
// Con cada golpe de graves la imagen se acerca hasta un PULSO_ALCANCE más (un tirón hacia adelante, sin cambiar el brillo)
constexpr float PULSO_ALCANCE = 0.07f;
constexpr float PASEO_VEL_X = 0.042f;
constexpr float PASEO_VEL_Y = 0.031f;

GLuint compilar(GLenum tipo, const char* fuente) {
    GLuint sh = glCreateShader(tipo);
    glShaderSource(sh, 1, &fuente, nullptr);
    glCompileShader(sh);
    GLint ok = 0;
    glGetShaderiv(sh, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[256] = {0};
        glGetShaderInfoLog(sh, sizeof(log) - 1, nullptr, log);
        LOGW("Shader del paseo: %s", log);
        glDeleteShader(sh);
        return 0;
    }
    return sh;
}

bool prepararPaseo(Tunel* t) {
    const char* vs =
        "#version 300 es\n"
        "out vec2 v;\n"
        "void main(){ vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));"
        " v = p; gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0); }\n";
    const char* fs =
        "#version 300 es\n"
        "precision highp float;\n"
        "in vec2 v; uniform sampler2D t; uniform sampler2D l; uniform vec3 d; uniform float k; out vec4 c;\n"
        "void main(){ vec2 uv = vec2(0.5) + (v - vec2(0.5)) / d.x + d.yz; vec3 rgb = texture(t, uv).rgb;\n"
        " vec2 m = texture(l, vec2(0.5)).rg; float f = (k > 0.5 && m.g > m.r) ? m.r / max(m.g, 0.004) : 1.0;\n"
        " c = vec4(rgb * f, 1.0); }\n";
    // Paso del limitador: brillo medio de este cuadro y brillo permitido (el anterior más lo que se deja subir)
    const char* fl =
        "#version 300 es\n"
        "precision highp float;\n"
        "in vec2 v; uniform sampler2D t; uniform sampler2D p; uniform float top; uniform float sube; uniform float tope; out vec4 c;\n"
        "void main(){ vec3 m = textureLod(t, vec2(0.5), top).rgb; float a = dot(m, vec3(0.299, 0.587, 0.114));\n"
        " float q = texture(p, vec2(0.5)).r; float n = min(q + min(a - q, sube), tope); c = vec4(max(n, 0.0), a, 0.0, 1.0); }\n";
    GLuint a = compilar(GL_VERTEX_SHADER, vs);
    GLuint b = compilar(GL_FRAGMENT_SHADER, fs);
    GLuint e = compilar(GL_FRAGMENT_SHADER, fl);
    if (a == 0 || b == 0) return false;
    t->prog = glCreateProgram();
    glAttachShader(t->prog, a);
    glAttachShader(t->prog, b);
    glLinkProgram(t->prog);
    glDeleteShader(b);
    GLint ok = 0;
    glGetProgramiv(t->prog, GL_LINK_STATUS, &ok);
    if (!ok) return false;
    t->uPaseo = glGetUniformLocation(t->prog, "d");
    t->uLimitar = glGetUniformLocation(t->prog, "k");
    glUseProgram(t->prog);
    glUniform1i(glGetUniformLocation(t->prog, "t"), 0);
    glUniform1i(glGetUniformLocation(t->prog, "l"), 1);
    glGenVertexArrays(1, &t->vao);
    glGenTextures(1, &t->tex);
    // El limitador es aparte: si no anda, el paseo sigue igual
    t->sinLimite = true;
    if (e != 0) {
        t->progLum = glCreateProgram();
        glAttachShader(t->progLum, a);
        glAttachShader(t->progLum, e);
        glLinkProgram(t->progLum);
        GLint okL = 0;
        glGetProgramiv(t->progLum, GL_LINK_STATUS, &okL);
        if (okL) {
            t->uLumSube = glGetUniformLocation(t->progLum, "sube");
            t->uLumTop = glGetUniformLocation(t->progLum, "top");
            t->uLumTope = glGetUniformLocation(t->progLum, "tope");
            glUseProgram(t->progLum);
            glUniform1i(glGetUniformLocation(t->progLum, "t"), 0);
            glUniform1i(glGetUniformLocation(t->progLum, "p"), 1);
            glGenTextures(2, t->lumTex);
            glGenFramebuffers(1, &t->lumFbo);
            const unsigned char cero[4] = {0, 0, 0, 255};
            for (int i = 0; i < 2; i++) {
                glBindTexture(GL_TEXTURE_2D, t->lumTex[i]);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, cero);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
            }
            t->sinLimite = glGetError() != GL_NO_ERROR;
        }
    }
    glDeleteShader(a);
    glDeleteShader(e);
    if (t->sinLimite) LOGW("Sin limitador de destellos");
    return glGetError() == GL_NO_ERROR;
}

/** Copia lo recién dibujado y lo vuelve a dibujar ampliado y corrido. Devuelve false si la GPU no pudo. */
bool pasear(Tunel* t) {
    if (t->prog == 0 && !prepararPaseo(t)) return false;
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, t->tex);
    glBindFramebuffer(GL_READ_FRAMEBUFFER, 0);
    if (t->texAncho != t->ancho || t->texAlto != t->alto) {
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB, t->ancho, t->alto, 0, GL_RGB, GL_UNSIGNED_BYTE, nullptr);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR_MIPMAP_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_MIRRORED_REPEAT);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_MIRRORED_REPEAT);
        t->texAncho = t->ancho;
        t->texAlto = t->alto;
    }
    glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, t->ancho, t->alto);
    float seg = std::chrono::duration<float>(std::chrono::steady_clock::now() - t->inicio).count();
    // Lo que se ve del dibujo es 1/escala de su ancho; el centro puede correrse hasta lo que sobra de cada lado
    float sobra = 0.5f - 0.5f / PASEO_ESCALA;
    float ox = sobra * std::sin(seg * PASEO_VEL_X);
    float oy = sobra * std::sin(seg * PASEO_VEL_Y + 1.3f);
    glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
    glViewport(0, 0, t->ancho, t->alto);
    glDisable(GL_BLEND);
    glDisable(GL_DEPTH_TEST);
    glDisable(GL_CULL_FACE);
    glDisable(GL_SCISSOR_TEST);
    glDisable(GL_STENCIL_TEST);
    glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
    glBindVertexArray(t->vao);
    bool limitar = !t->sinLimite;
    if (limitar) {
        // Brillo medio de este cuadro: el último nivel (1x1) de los mipmaps de la imagen
        glGenerateMipmap(GL_TEXTURE_2D);
        int ultimo = 0;
        for (int m = t->ancho > t->alto ? t->ancho : t->alto; m > 1; m >>= 1) ultimo++;
        int antes = t->lumActual;
        int ahora = 1 - antes;
        glBindFramebuffer(GL_FRAMEBUFFER, t->lumFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t->lumTex[ahora], 0);
        glViewport(0, 0, 1, 1);
        glUseProgram(t->progLum);
        glUniform1f(t->uLumSube, LIMITE_SUBE);
        glUniform1f(t->uLumTope, LIMITE_MAXIMO);
        glUniform1f(t->uLumTop, static_cast<float>(ultimo));
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, t->lumTex[antes]);
        glActiveTexture(GL_TEXTURE0);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, t->ancho, t->alto);
        t->lumActual = ahora;
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, t->lumTex[ahora]);
        glActiveTexture(GL_TEXTURE0);
    }
    glUseProgram(t->prog);
    glUniform3f(t->uPaseo, PASEO_ESCALA * (1.0f + PULSO_ALCANCE * t->pulso), ox, oy);
    glUniform1f(t->uLimitar, limitar ? 1.0f : 0.0f);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    glBindVertexArray(0);
    glUseProgram(0);
    if (limitar && glGetError() != GL_NO_ERROR) {
        // Sin limitador pero con paseo
        LOGW("El limitador de destellos no anda: sigue solo el paseo");
        t->sinLimite = true;
        return true;
    }
    return glGetError() == GL_NO_ERROR;
}

void soltarPaseo(Tunel* t) {
    if (t->tex) glDeleteTextures(1, &t->tex);
    if (t->vao) glDeleteVertexArrays(1, &t->vao);
    if (t->prog) glDeleteProgram(t->prog);
    if (t->progLum) glDeleteProgram(t->progLum);
    if (t->lumTex[0]) glDeleteTextures(2, t->lumTex);
    if (t->lumFbo) glDeleteFramebuffers(1, &t->lumFbo);
    t->tex = t->vao = t->prog = t->progLum = t->lumFbo = 0;
    t->lumTex[0] = t->lumTex[1] = 0;
}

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
    t->ancho = ancho;
    t->alto = alto;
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
    if (t == nullptr) return;
    t->ancho = ancho;
    t->alto = alto;
    projectm_set_window_size(t->pm, ancho, alto);
}

JNIEXPORT void JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_pcm(JNIEnv* env, jclass, jlong h, jfloatArray muestras, jint cuantas) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr || cuantas <= 0) return;
    jfloat* m = env->GetFloatArrayElements(muestras, nullptr);
    if (m == nullptr) return;
    projectm_pcm_add_float(t->pm, m, static_cast<unsigned int>(cuantas), PROJECTM_MONO);
    // Graves: filtro pasabajos simple (unos 200 Hz) y su energía, rápida contra lenta; el golpe es lo que sobresale
    double suma = 0.0;
    float g = t->graveSuave;
    for (int i = 0; i < cuantas; i++) {
        g += 0.03f * (m[i] - g);
        suma += static_cast<double>(g) * g;
    }
    t->graveSuave = g;
    float rms = static_cast<float>(std::sqrt(suma / cuantas));
    t->bajoRapido += 0.35f * (rms - t->bajoRapido);
    t->bajoLento += 0.02f * (rms - t->bajoLento);
    float golpe = 0.0f;
    if (t->bajoLento > 0.004f) golpe = (t->bajoRapido - t->bajoLento * 1.02f) / (t->bajoLento * 0.25f);
    golpe = golpe < 0.0f ? 0.0f : (golpe > 1.0f ? 1.0f : golpe);
    if (golpe > t->pulso) t->pulso += (golpe - t->pulso) * 0.5f;
    env->ReleaseFloatArrayElements(muestras, m, JNI_ABORT);
}

/** Dibuja un cuadro. Devuelve cuántos presets fallaron hasta ahora (para que Kotlin decida si rendirse). */
JNIEXPORT jint JNICALL
Java_uy_adrian_miradio_ui_TunelNativo_cuadro(JNIEnv*, jclass, jlong h) {
    auto* t = reinterpret_cast<Tunel*>(h);
    if (t == nullptr) return -1;
    projectm_opengl_render_frame(t->pm);
    t->pulso *= 0.88f; // vuelve despacio a su lugar entre golpe y golpe
    if (!t->sinPaseo && !pasear(t)) {
        // Sin paseo, el túnel se ve igual (solo que el centro queda fijo): no se insiste
        LOGW("El paseo de la imagen no anda: sigue sin paseo");
        t->sinPaseo = true;
    }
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
    soltarPaseo(t);
    projectm_destroy(t->pm);
    delete t;
}

} // extern "C"
