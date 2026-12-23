// "Sonic 06 Launcher.exe": starts launcher\launcher.jar with the Java runtime next to it.
#include <windows.h>
#include <stdio.h>

int WINAPI wWinMain(HINSTANCE instance, HINSTANCE previous, PWSTR arguments, int show)
{
    static WCHAR root[MAX_PATH], java[MAX_PATH + 64], command[4 * MAX_PATH + 512];
    DWORD length = GetModuleFileNameW(NULL, root, MAX_PATH);
    if (length == 0 || length >= MAX_PATH)
        return 1;
    *wcsrchr(root, L'\\') = 0;

    swprintf(java, MAX_PATH + 64, L"%ls\\launcher\\runtime\\bin\\javaw.exe", root);
    swprintf(command, 4 * MAX_PATH + 512,
        L"\"%ls\" -Xmx1g -Dfile.encoding=UTF-8 \"-Dmarathon.root=%ls\" \"-Dmarathon.native=%ls\\launcher\\launcher_native.dll\" "
        L"-jar \"%ls\\launcher\\launcher.jar\"", java, root, root, root);

    // Java options meant for other programs shouldn't change this one.
    SetEnvironmentVariableW(L"_JAVA_OPTIONS", NULL);
    SetEnvironmentVariableW(L"JAVA_TOOL_OPTIONS", NULL);

    STARTUPINFOW startup = { .cb = sizeof(startup) };
    PROCESS_INFORMATION process;
    if (!CreateProcessW(java, command, NULL, NULL, FALSE, 0, NULL, root, &startup, &process))
    {
        MessageBoxW(NULL, L"The launcher's files are missing (the \"launcher\" folder).\n\n"
            L"You can still play with MarathonRecomp.exe.", L"Sonic 06 Launcher", MB_ICONERROR);
        return 1;
    }
    AllowSetForegroundWindow(process.dwProcessId);
    CloseHandle(process.hThread);
    CloseHandle(process.hProcess);
    return 0;
}
