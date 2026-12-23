#include <os/logger.h>
#include <os/process.h>
#include <user/paths.h>

#define FOREGROUND_WHITE  (FOREGROUND_RED | FOREGROUND_GREEN | FOREGROUND_BLUE)
#define FOREGROUND_YELLOW (FOREGROUND_RED | FOREGROUND_GREEN)

static HANDLE g_hStandardOutput;

// Every session is also written to logs/marathon.log next to the save folder (the one before it
// is kept as marathon-previous.log), so there is something to look at when a mod breaks the game.
static FILE* g_logFile;

static LONG WINAPI LogUnhandledException(EXCEPTION_POINTERS* info)
{
    auto address = reinterpret_cast<uintptr_t>(info->ExceptionRecord->ExceptionAddress);

    HMODULE module = nullptr;
    char path[MAX_PATH]{};
    if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT, reinterpret_cast<LPCSTR>(address), &module))
        GetModuleFileNameA(module, path, sizeof(path));

    fprintf(g_logFile, "*** Crash: exception %08lX at %s+0x%llX", info->ExceptionRecord->ExceptionCode, path, static_cast<unsigned long long>(address - reinterpret_cast<uintptr_t>(module)));
    if (info->ExceptionRecord->ExceptionCode == EXCEPTION_ACCESS_VIOLATION)
        fprintf(g_logFile, ", accessing %016llX", static_cast<unsigned long long>(info->ExceptionRecord->ExceptionInformation[1]));
    fprintf(g_logFile, " ***\n");
    fflush(g_logFile);

    return EXCEPTION_CONTINUE_SEARCH;
}

void os::logger::Init()
{
    g_hStandardOutput = GetStdHandle(STD_OUTPUT_HANDLE);

    std::error_code ec;
    auto folder = GetUserPath() / "logs";
    std::filesystem::create_directories(folder, ec);
    std::filesystem::rename(folder / "marathon.log", folder / "marathon-previous.log", ec);

    // Shared reading, so the log can be opened while the game runs.
    g_logFile = _wfsopen((folder / "marathon.log").c_str(), L"w", _SH_DENYWR);
    if (g_logFile)
        SetUnhandledExceptionFilter(LogUnhandledException);
}

void os::logger::Log(const std::string_view str, ELogType type, const char* func)
{
    if (g_logFile)
    {
        if (func)
            fmt::println(g_logFile, "[{}] {}", func, str);
        else
            fmt::println(g_logFile, "{}", str);

        // Warnings and errors reach the disk even if the game crashes right after.
        if (type == ELogType::Warning || type == ELogType::Error)
            fflush(g_logFile);
    }

    if (!os::process::g_consoleVisible)
        return;

    switch (type)
    {
        case ELogType::Utility:
            SetConsoleTextAttribute(g_hStandardOutput, FOREGROUND_GREEN | FOREGROUND_INTENSITY);
            break;

        case ELogType::Warning:
            SetConsoleTextAttribute(g_hStandardOutput, FOREGROUND_YELLOW | FOREGROUND_INTENSITY);
            break;

        case ELogType::Error:
            SetConsoleTextAttribute(g_hStandardOutput, FOREGROUND_RED | FOREGROUND_INTENSITY);
            break;

        default:
            SetConsoleTextAttribute(g_hStandardOutput, FOREGROUND_WHITE);
            break;
    }

    if (func)
    {
        fmt::println("[{}] {}", func, str);
    }
    else
    {
        fmt::println("{}", str);
    }

    SetConsoleTextAttribute(g_hStandardOutput, FOREGROUND_WHITE);
}
