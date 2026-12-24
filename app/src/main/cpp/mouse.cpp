#include <jni.h>
#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <linux/input.h>
#include <linux/uinput.h>

static bool has(int fd, int type, int code) {
    unsigned char bits[KEY_MAX / 8 + 1] = {0};
    ioctl(fd, EVIOCGBIT(type, sizeof(bits)), bits);
    return bits[code / 8] & (1 << (code % 8));
}

extern "C" JNIEXPORT jint JNICALL Java_com_mapeador_ShellService_openMouse(JNIEnv *, jobject) {
    char path[32];
    for (int i = 0; i < 32; i++) {
        snprintf(path, sizeof(path), "/dev/input/event%d", i);
        int fd = open(path, O_RDONLY);
        if (fd < 0) continue;
        if (has(fd, EV_REL, REL_X) && has(fd, EV_KEY, BTN_LEFT)) return fd;
        close(fd);
    }
    return -1;
}

extern "C" JNIEXPORT void JNICALL Java_com_mapeador_ShellService_grab(JNIEnv *, jobject, jint fd, jboolean on) {
    ioctl(fd, EVIOCGRAB, on ? 1 : 0);
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_mapeador_ShellService_readEvent(JNIEnv *env, jobject, jint fd, jintArray out) {
    input_event ev;
    if (read(fd, &ev, sizeof(ev)) != sizeof(ev)) { close(fd); return false; }
    jint v[3] = {ev.type, ev.code, ev.value};
    env->SetIntArrayRegion(out, 0, 3, v);
    return true;
}

// Tela de toque virtual, usada só para o Android esconder a seta.
static void emit(int fd, int type, int code, int value) {
    input_event ev;
    memset(&ev, 0, sizeof(ev));
    ev.type = type;
    ev.code = code;
    ev.value = value;
    write(fd, &ev, sizeof(ev));
}

static void axis(int fd, int code, int max) {
    uinput_abs_setup a;
    memset(&a, 0, sizeof(a));
    a.code = code;
    a.absinfo.maximum = max;
    ioctl(fd, UI_ABS_SETUP, &a);
}

extern "C" JNIEXPORT jint JNICALL Java_com_mapeador_ShellService_openTouch(JNIEnv *, jobject) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) return -1;
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH);
    ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT);
    axis(fd, ABS_MT_SLOT, 0);
    axis(fd, ABS_MT_TRACKING_ID, 65535);
    axis(fd, ABS_MT_POSITION_X, 32767);
    axis(fd, ABS_MT_POSITION_Y, 32767);
    uinput_setup s;
    memset(&s, 0, sizeof(s));
    s.id.bustype = BUS_VIRTUAL;
    strcpy(s.name, "cold-mapeador-toque");
    if (ioctl(fd, UI_DEV_SETUP, &s) < 0 || ioctl(fd, UI_DEV_CREATE) < 0) { close(fd); return -1; }
    return fd;
}

extern "C" JNIEXPORT void JNICALL Java_com_mapeador_ShellService_tapTouch(JNIEnv *, jobject, jint fd) {
    emit(fd, EV_ABS, ABS_MT_SLOT, 0);
    emit(fd, EV_ABS, ABS_MT_TRACKING_ID, 1);
    emit(fd, EV_ABS, ABS_MT_POSITION_X, 32767);
    emit(fd, EV_ABS, ABS_MT_POSITION_Y, 32767);
    emit(fd, EV_KEY, BTN_TOUCH, 1);
    emit(fd, EV_SYN, SYN_REPORT, 0);
    usleep(20000);
    emit(fd, EV_ABS, ABS_MT_TRACKING_ID, -1);
    emit(fd, EV_KEY, BTN_TOUCH, 0);
    emit(fd, EV_SYN, SYN_REPORT, 0);
}
