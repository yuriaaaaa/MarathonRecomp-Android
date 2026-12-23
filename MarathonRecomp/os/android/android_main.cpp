// Android port: SDLActivity runs SDL_main from libmain.so on a Java thread
// with a ~1 MiB stack. The game's main() (compiled as MarathonMain, see
// CMakeLists.txt) runs the first guest thread on the calling thread, so give it
// the 8+ MiB stack it gets on desktop Linux.

#include <SDL3/SDL.h>
#include <SDL3/SDL_main.h>

#include <jni.h>
#include <pthread.h>

#include <cstdint>
#include <cstdio>
#include <cstdlib>

int MarathonMain(int argc, char* argv[]);

// The thread the game runs on (app.cpp and achievement_overlay.cpp compare against it; on
// desktop they capture it in a static initialiser, which here would be the Java UI thread).
uint32_t g_androidMainThreadId;

namespace
{
    struct MainArgs
    {
        int argc;
        char** argv;
        int result;
    };

    void* MainThread(void* data)
    {
        auto* args = static_cast<MainArgs*>(data);
        // Everything SDL must do on its "main thread" happens on the thread that initialises it.
        SDL_SetMainReady();
        g_androidMainThreadId = uint32_t(SDL_GetCurrentThreadID());
        args->result = MarathonMain(args->argc, args->argv);
        return nullptr;
    }
}

extern "C" __attribute__((visibility("default"))) int SDL_main(int argc, char* argv[])
{
    // The game is designed for a landscape TV; never let SDL rotate to portrait.
    SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
    // Touches act as mouse clicks so the installer can be tapped (main.cpp turns this off for the game).
    SDL_SetHint(SDL_HINT_TOUCH_MOUSE_EVENTS, "1");
    // Pause the event loop while the app is in the background.
    SDL_SetHint(SDL_HINT_ANDROID_BLOCK_ON_PAUSE, "1");
    // The back gesture must not close the game mid-play.
    SDL_SetHint(SDL_HINT_ANDROID_TRAP_BACK_BUTTON, "1");

    MainArgs args{ argc, argv, 0 };
    pthread_attr_t attr;
    pthread_attr_init(&attr);
    pthread_attr_setstacksize(&attr, 64 * 1024 * 1024);
    pthread_t thread;
    if (pthread_create(&thread, &attr, MainThread, &args) != 0)
    {
        SDL_SetMainReady();
        g_androidMainThreadId = uint32_t(SDL_GetCurrentThreadID());
        return MarathonMain(argc, argv);
    }

    pthread_attr_destroy(&attr);
    pthread_join(thread, nullptr);

    // Quitting returns from main() once the current frame is done. End the process like a desktop
    // program would: it holds the game's globals, so it can't run the game a second time.
    fflush(stdout);
    std::_Exit(args.result);
}

// The launcher's exit confirmation (back button): quit the way the PC version does when its
// window is closed. Marathon's window event watch handles SDL_EVENT_QUIT by saving its settings and
// ending the process (AppMarathonRecomp::Exit), unless the game is saving, in which case Java asks again.
extern "C" JNIEXPORT void JNICALL Java_com_marathonrecomp_android_GameActivity_nativeRequestExit(JNIEnv*, jclass)
{
    SDL_Event event{};
    event.type = SDL_EVENT_QUIT;
    SDL_PushEvent(&event);
}
