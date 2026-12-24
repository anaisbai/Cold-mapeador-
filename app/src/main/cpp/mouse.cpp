#include <jni.h>
#include <fcntl.h>
#include <stdio.h>
#include <unistd.h>
#include <sys/ioctl.h>
#include <linux/input.h>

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