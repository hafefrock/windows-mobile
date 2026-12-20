/*
 * native-pty (Phase 2): PTY sungguhan untuk terminal interaktif Windows Mobile.
 *
 * Dibuka lewat posix_openpt() + fork() manual (bukan forkpty()) supaya urutan di proses anak
 * eksplisit: setsid -> buka slave -> TIOCSCTTY -> dup2 -> chdir -> exec.
 * Semua alokasi (argv/envp) dilakukan SEBELUM fork(); proses anak hanya memanggil fungsi
 * yang aman dipakai setelah fork di proses multithread (JVM).
 *
 * Kelas Kotlin pasangannya: com.example.data.PtyNative / PtySession.
 */
#include <jni.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <termios.h>
#include <unistd.h>

extern char **environ;

static void set_winsize(int fd, int rows, int cols) {
    struct winsize ws;
    memset(&ws, 0, sizeof(ws));
    ws.ws_row = (unsigned short) rows;
    ws.ws_col = (unsigned short) cols;
    ioctl(fd, TIOCSWINSZ, &ws);
}

/* Salin jobjectArray<String> menjadi char*[] ber-terminator NULL. Panggil free_cstr_array() setelahnya. */
static char **to_cstr_array(JNIEnv *env, jobjectArray arr, int extra) {
    jsize n = arr ? (*env)->GetArrayLength(env, arr) : 0;
    char **out = (char **) calloc((size_t) n + (size_t) extra + 1, sizeof(char *));
    if (!out) return NULL;
    for (jsize i = 0; i < n; i++) {
        jstring s = (jstring) (*env)->GetObjectArrayElement(env, arr, i);
        const char *u = s ? (*env)->GetStringUTFChars(env, s, NULL) : NULL;
        out[i] = strdup(u ? u : "");
        if (u) (*env)->ReleaseStringUTFChars(env, s, u);
        if (s) (*env)->DeleteLocalRef(env, s);
    }
    return out;
}

static void free_cstr_array(char **a) {
    if (!a) return;
    for (char **p = a; *p; p++) free(*p);
    free(a);
}

/* Hasil: int[2] = { masterFd, pid }, atau null bila gagal. argv[0] = args[0] (sudah termasuk nama perintah). */
JNIEXPORT jintArray JNICALL
Java_com_example_data_PtyNative_nativeOpen(JNIEnv *env, jclass clazz, jstring jcmd,
                                           jobjectArray jargs, jobjectArray jenv, jstring jcwd,
                                           jint rows, jint cols) {
    (void) clazz;
    const char *cmd_u = (*env)->GetStringUTFChars(env, jcmd, NULL);
    if (!cmd_u) return NULL;
    char *cmd = strdup(cmd_u);
    (*env)->ReleaseStringUTFChars(env, jcmd, cmd_u);

    char *cwd = NULL;
    if (jcwd) {
        const char *c = (*env)->GetStringUTFChars(env, jcwd, NULL);
        if (c) {
            cwd = strdup(c);
            (*env)->ReleaseStringUTFChars(env, jcwd, c);
        }
    }

    char **argv = to_cstr_array(env, jargs, 0);
    char **envp = jenv ? to_cstr_array(env, jenv, 0) : NULL;
    if (!cmd || !argv) goto fail;

    int master = posix_openpt(O_RDWR | O_NOCTTY | O_CLOEXEC);
    if (master < 0) goto fail;
    if (grantpt(master) != 0 || unlockpt(master) != 0) {
        close(master);
        goto fail;
    }
    char slave_name[128];
    if (ptsname_r(master, slave_name, sizeof(slave_name)) != 0) {
        close(master);
        goto fail;
    }

    struct termios tio;
    if (tcgetattr(master, &tio) == 0) {
        tio.c_iflag |= IUTF8;
        tcsetattr(master, TCSANOW, &tio);
    }
    set_winsize(master, rows, cols);

    pid_t pid = fork();
    if (pid < 0) {
        close(master);
        goto fail;
    }
    if (pid == 0) {
        /* ---- proses anak ---- */
        setsid();
        int slave = open(slave_name, O_RDWR);
        if (slave < 0) _exit(127);
        ioctl(slave, TIOCSCTTY, 0);
        dup2(slave, 0);
        dup2(slave, 1);
        dup2(slave, 2);
        if (slave > 2) close(slave);
        if (cwd && chdir(cwd) != 0) {
            /* lanjut saja di direktori saat ini */
        }
        sigset_t none;
        sigemptyset(&none);
        sigprocmask(SIG_SETMASK, &none, NULL);
        signal(SIGHUP, SIG_DFL);
        signal(SIGINT, SIG_DFL);
        signal(SIGQUIT, SIG_DFL);
        signal(SIGPIPE, SIG_DFL);
        signal(SIGCHLD, SIG_DFL);
        if (envp) environ = envp;
        execvp(cmd, argv);
        _exit(127);
    }

    /* ---- proses induk ---- */
    free(cmd);
    free(cwd);
    free_cstr_array(argv);
    free_cstr_array(envp);
    jintArray result = (*env)->NewIntArray(env, 2);
    if (!result) return NULL;
    jint vals[2] = { master, (jint) pid };
    (*env)->SetIntArrayRegion(env, result, 0, 2, vals);
    return result;

fail:
    free(cmd);
    free(cwd);
    free_cstr_array(argv);
    free_cstr_array(envp);
    return NULL;
}

/* Baca (blocking) dari master PTY. Dipanggil dari thread pembaca khusus. -1 = EOF/error (anak keluar). */
JNIEXPORT jint JNICALL
Java_com_example_data_PtyNative_nativeRead(JNIEnv *env, jclass clazz, jint fd, jbyteArray buf,
                                           jint len) {
    (void) clazz;
    unsigned char tmp[8192];
    size_t want = (size_t) len;
    if (want > sizeof(tmp)) want = sizeof(tmp);
    ssize_t n;
    do {
        n = read(fd, tmp, want);
    } while (n < 0 && errno == EINTR);
    if (n <= 0) return -1;
    (*env)->SetByteArrayRegion(env, buf, 0, (jsize) n, (const jbyte *) tmp);
    return (jint) n;
}

/* Tulis seluruh data ke master PTY. Mengembalikan jumlah byte tertulis, atau -1 bila error. */
JNIEXPORT jint JNICALL
Java_com_example_data_PtyNative_nativeWrite(JNIEnv *env, jclass clazz, jint fd, jbyteArray buf,
                                            jint off, jint len) {
    (void) clazz;
    jbyte *p = (*env)->GetByteArrayElements(env, buf, NULL);
    if (!p) return -1;
    jint done = 0;
    while (done < len) {
        ssize_t n = write(fd, p + off + done, (size_t) (len - done));
        if (n < 0) {
            if (errno == EINTR) continue;
            done = -1;
            break;
        }
        done += (jint) n;
    }
    (*env)->ReleaseByteArrayElements(env, buf, p, JNI_ABORT);
    return done;
}

/* Ubah ukuran jendela terminal (kernel mengirim SIGWINCH ke proses foreground). */
JNIEXPORT void JNICALL
Java_com_example_data_PtyNative_nativeResize(JNIEnv *env, jclass clazz, jint fd, jint rows,
                                             jint cols) {
    (void) env;
    (void) clazz;
    set_winsize(fd, rows, cols);
}

/* Kirim sinyal ke seluruh process group sesi (anak memanggil setsid, jadi pgid == pid). */
JNIEXPORT void JNICALL
Java_com_example_data_PtyNative_nativeKill(JNIEnv *env, jclass clazz, jint pid, jint sig) {
    (void) env;
    (void) clazz;
    if (pid <= 0) return;
    if (kill(-pid, sig) != 0) kill(pid, sig);
}

/* Tunggu anak selesai. Mengembalikan exit code, atau 128 + nomor sinyal bila dihentikan sinyal. */
JNIEXPORT jint JNICALL
Java_com_example_data_PtyNative_nativeWaitFor(JNIEnv *env, jclass clazz, jint pid) {
    (void) env;
    (void) clazz;
    int status = 0;
    pid_t r;
    do {
        r = waitpid((pid_t) pid, &status, 0);
    } while (r < 0 && errno == EINTR);
    if (r < 0) return -1;
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return -1;
}

JNIEXPORT void JNICALL
Java_com_example_data_PtyNative_nativeClose(JNIEnv *env, jclass clazz, jint fd) {
    (void) env;
    (void) clazz;
    if (fd >= 0) close(fd);
}
