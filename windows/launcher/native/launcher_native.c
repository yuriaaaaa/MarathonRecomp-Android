// Reads the controller for the launcher (JNI, class Gamepad).
#include <jni.h>
#include <windows.h>
#include <xinput.h>

JNIEXPORT jlong JNICALL Java_com_marathonrecomp_android_Gamepad_poll(JNIEnv *env, jclass type)
{
    static DWORD retry[XUSER_MAX_COUNT];
    DWORD now = GetTickCount();

    for (DWORD i = 0; i < XUSER_MAX_COUNT; i++)
    {
        // Asking for a controller that isn't there is slow, so only do that every 2 seconds.
        if (retry[i] != 0 && (LONG)(now - retry[i]) < 0)
            continue;

        XINPUT_STATE state;
        if (XInputGetState(i, &state) == ERROR_SUCCESS)
        {
            retry[i] = 0;
            return (jlong)state.Gamepad.wButtons
                | (jlong)(WORD)state.Gamepad.sThumbLY << 16
                | (jlong)(WORD)state.Gamepad.sThumbLX << 32;
        }
        retry[i] = now + 2000;
    }
    return -1;
}
