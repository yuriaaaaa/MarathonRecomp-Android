#include <stdafx.h>
#ifdef __x86_64__
#include <cpuid.h>
#endif
#include <cpu/guest_thread.h>
#include <gpu/imgui/imgui_snapshot.h>
#include <gpu/video.h>
#include <kernel/function.h>
#include <kernel/memory.h>
#include <kernel/xam.h>
#include <file.h>
#include <vector>
#include <image.h>
#include <apu/audio.h>
#include <hid/hid.h>
#include <user/config.h>
#include <user/paths.h>
#include <kernel/xdbf.h>
#include <install/installer.h>
#include <install/update_checker.h>
#include <os/logger.h>
#include <os/process.h>
#include <os/registry.h>
#include <ui/game_window.h>
#include <ui/installer_wizard.h>
#include <mod/mod_loader.h>
#ifndef _WIN32
#include <sys/mman.h>
#endif
#ifdef __ANDROID__
#include <os/android/android_paths.h>
extern uintptr_t g_androidGuestBase; // os/android/logger_android.cpp (crash reports)
#endif

// The launchers (Android app, windows/launcher) keep mods in this folder.
static std::filesystem::path GetModsPath()
{
#ifdef __ANDROID__
    return std::filesystem::path(MARATHON_ANDROID_ROOT) / "mods";
#else
    return GetUserPath() / "mods";
#endif
}

// Sonic '06 Mod Manager patches that write into default.xex's data sections.
// The launcher lists them in mods/.marathon/xex_patches.txt ("# Title", then "ADDRESS HEXBYTES"
// lines); they're written into the loaded image before the game starts. Code can't be patched
// this way (it is recompiled ahead of time), so code ranges are refused here as well.
static void ApplyXexPatches()
{
    std::ifstream file(GetModsPath() / ".marathon" / "xex_patches.txt");
    if (!file)
        return;

    constexpr uint32_t imageBegin = 0x82000000, imageEnd = 0x82D98000;
    constexpr uint32_t codeBegin = 0x82160000, codeEnd = 0x82B0ABB8;

    std::string line;
    size_t writes = 0;
    while (std::getline(file, line))
    {
        if (!line.empty() && line.back() == '\r')
            line.pop_back();
        if (line.empty())
            continue;
        if (line[0] == '#')
        {
            LOGFN("Patch: {}", line.size() > 2 ? line.substr(2) : line);
            continue;
        }

        size_t space = line.find(' ');
        if (space == std::string::npos)
            continue;
        uint32_t address = uint32_t(strtoul(line.substr(0, space).c_str(), nullptr, 16));
        std::string hex = line.substr(space + 1);
        size_t size = hex.size() / 2;
        if (address < imageBegin || uint64_t(address) + size > imageEnd || (address < codeEnd && address + size > codeBegin))
        {
            LOGFN_ERROR("Patch write at {:08X} ({} bytes) refused", address, size);
            continue;
        }

        auto* destination = static_cast<uint8_t*>(g_memory.Translate(address));
        for (size_t i = 0; i < size; i++)
            destination[i] = uint8_t(strtoul(hex.substr(i * 2, 2).c_str(), nullptr, 16));
        writes++;
    }
    LOGFN("Patches: {} data writes applied to default.xex", writes);
}

// Big '06 mods are made on Xenia and some ask for protect_zero=false there (Legacy of
// Solaris does): reads of guest address 0 must not fault. Only page 0 is protected here
// (Xenia protects 64 KiB), so open it up while mods are active.
static void UnprotectGuestPageZero()
{
#ifdef _WIN32
    DWORD oldProtect;
    bool success = VirtualProtect(g_memory.base, 4096, PAGE_READWRITE, &oldProtect);
#else
    bool success = mprotect(g_memory.base, 4096, PROT_READ | PROT_WRITE) == 0;
#endif
    if (success)
        LOGN("Mods active: guest page 0 is readable (like Xenia's protect_zero=false)");
}
#include <preload_executable.h>
#include <app.h>

#ifdef _WIN32
#include <timeapi.h>
#endif

#if defined(_WIN32) && defined(MARATHON_RECOMP_D3D12)
static std::array<std::string_view, 3> g_D3D12RequiredModules =
{
    "D3D12/D3D12Core.dll",
    "dxcompiler.dll",
    "dxil.dll"
};
#endif

const size_t XMAIOBegin = 0x7FEA0000;
const size_t XMAIOEnd = XMAIOBegin + 0x0000FFFF;

Memory g_memory;
XDBFWrapper g_xdbfWrapper;
std::unordered_map<uint16_t, GuestTexture*> g_xdbfTextureCache;

void HostStartup()
{
#ifdef _WIN32
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
#endif

    HID::GetManager()->Init();
}

// Name inspired from nt's entry point
void KiSystemStartup()
{
    if (g_memory.base == nullptr)
    {
        SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, GameWindow::GetTitle(), Localise("System_MemoryAllocationFailed").c_str(), GameWindow::s_pWindow);
        std::_Exit(1);
    }

    const auto gameContent = XamMakeContent(XCONTENTTYPE_RESERVED, "Game");
    const std::string gamePath = (const char*)(GetGamePath() / "game").u8string().c_str();

    BuildPathCache(gamePath);

    XamRegisterContent(gameContent, gamePath);

    const auto saveFilePath = GetSaveFilePath(true);
    bool saveFileExists = std::filesystem::exists(saveFilePath);

    if (!saveFileExists)
    {
        // Copy base save data to modded save as fallback.
        std::error_code ec;
        std::filesystem::create_directories(saveFilePath.parent_path(), ec);

        if (!ec)
        {
            std::filesystem::copy_file(GetSaveFilePath(false), saveFilePath, ec);
            saveFileExists = !ec;
        }
    }

    if (saveFileExists)
    {
        std::u8string savePathU8 = saveFilePath.parent_path().u8string();
        XamRegisterContent(XamMakeContent(XCONTENTTYPE_SAVEDATA, "SonicNextSaveData.bin"), (const char*)(savePathU8.c_str()));
    }

    // Mount game
    XamContentCreateEx(0, "game", &gameContent, OPEN_EXISTING, nullptr, nullptr, 0, 0, nullptr);

    // OS mounts game data to D:
    XamContentCreateEx(0, "D", &gameContent, OPEN_EXISTING, nullptr, nullptr, 0, 0, nullptr);

    std::error_code ec;
    for (auto& file : std::filesystem::directory_iterator(GetGamePath() / "dlc", ec))
    {
        if (file.is_directory())
        {
            // Only include directories with valid DLC content, otherwise the game will try to load it and error.
            const auto arcFile = file.path() / "download.arc";
            if (std::filesystem::exists(arcFile))
            {
                std::u8string fileNameU8 = file.path().filename().u8string();
                std::u8string filePathU8 = file.path().u8string();
                XamRegisterContent(XamMakeContent(XCONTENTTYPE_DLC, (const char*)(fileNameU8.c_str())), (const char*)(filePathU8.c_str()));
            }
        }
    }

    XAudioInitializeSystem();
}

uint32_t LdrLoadModule(const std::filesystem::path &path)
{
    const auto loadResult = LoadFile(path);
    if (loadResult.empty())
    {
        assert("Failed to load module" && false);
        return 0;
    }

    DecryptedExecutableHeader header{};
    memcpy(&header, loadResult.data(), std::min(sizeof(header), loadResult.size()));
    if (header.magic == DECRYPTED_EXECUTABLE_MAGIC) {
        LOG_UTILITY("Loading pre-decrypted executable");
        memcpy(g_memory.Translate(header.base), loadResult.data() + sizeof(DecryptedExecutableHeader),
               loadResult.size() - sizeof(DecryptedExecutableHeader));
        g_xdbfWrapper = XDBFWrapper(static_cast<uint8_t*>(g_memory.Translate(header.resource_offset)), header.resource_size);

        return header.entry_point;
    } else {
        LOG_UTILITY("Loading XEX executable");
        const auto image = Image::ParseImage(loadResult.data(), loadResult.size());

        memcpy(g_memory.Translate(image.base), image.data.get(), image.size);
        g_xdbfWrapper = XDBFWrapper(static_cast<uint8_t*>(g_memory.Translate(image.resource_offset)), image.resource_size);

        return image.entry_point;
    }
}

#ifdef __x86_64__
__attribute__((constructor(101), target("no-avx,no-avx2"), noinline))
void init()
{
    uint32_t eax, ebx, ecx, edx;

    // Execute CPUID for processor info and feature bits.
    __get_cpuid(1, &eax, &ebx, &ecx, &edx);

    // Check for AVX support.
    if ((ecx & (1 << 28)) == 0)
    {
        printf("[*] CPU does not support the AVX instruction set.\n");

#ifdef _WIN32
        MessageBoxA(nullptr, "Your CPU does not meet the minimum system requirements.", "Marathon Recompiled", MB_ICONERROR);
#endif

        std::_Exit(1);
    }
}
#endif

int main(int argc, char *argv[])
{
#ifdef _WIN32
    timeBeginPeriod(1);
#endif

    os::process::CheckConsole();

    if (!os::registry::Init())
        LOGN_WARNING("OS does not support registry.");

    os::logger::Init();

    PreloadContext preloadContext;
    preloadContext.PreloadExecutable();

    bool forceInstaller = false;
    bool forceDLCInstaller = false;
    bool useDefaultWorkingDirectory = false;
    bool forceInstallationCheck = false;
    bool graphicsApiRetry = false;
    const char *sdlVideoDriver = nullptr;

    for (uint32_t i = 1; i < argc; i++)
    {
        forceInstaller = forceInstaller || (strcmp(argv[i], "--install") == 0);
        forceDLCInstaller = forceDLCInstaller || (strcmp(argv[i], "--install-dlc") == 0);
        useDefaultWorkingDirectory = useDefaultWorkingDirectory || (strcmp(argv[i], "--use-cwd") == 0);
        forceInstallationCheck = forceInstallationCheck || (strcmp(argv[i], "--install-check") == 0);
        graphicsApiRetry = graphicsApiRetry || (strcmp(argv[i], "--graphics-api-retry") == 0);
        AppMarathonRecomp::ms_BootDirectlyToTitle = AppMarathonRecomp::ms_BootDirectlyToTitle || (strcmp(argv[i], "--skip-logos") == 0);

        if (strcmp(argv[i], "--sdl-video-driver") == 0)
        {
            if ((i + 1) < argc)
                sdlVideoDriver = argv[++i];
            else
                LOGN_WARNING("No argument was specified for --sdl-video-driver. Option will be ignored.");
        }
    }

    if (!useDefaultWorkingDirectory)
    {
        // Set the current working directory to the executable's path.
        std::error_code ec;
        std::filesystem::current_path(os::process::GetExecutablePath().parent_path(), ec);
    }

    Config::Load();

    // TODO: Remove this when FPS change is supported.
    Config::FPS = 60;

    if (forceInstallationCheck)
    {
        // Create the console to show progress to the user, otherwise it will seem as if the game didn't boot at all.
        os::process::ShowConsole();
        AppMarathonRecomp::CheckIntegrity(IntegrityCheckType::UserRequest);
    }

#if defined(_WIN32) && defined(MARATHON_RECOMP_D3D12)
    for (auto& dll : g_D3D12RequiredModules)
    {
        if (!std::filesystem::exists(g_executableRoot / dll))
        {
            char text[512];
            snprintf(text, sizeof(text), Localise("System_Win32_MissingDLLs").c_str(), dll.data());
            SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, GameWindow::GetTitle(), text, GameWindow::s_pWindow);
            std::_Exit(1);
        }
    }
#endif

    // Check the time since the last time an update was checked. Store the new time if the difference is more than six hours.
    constexpr double TimeBetweenUpdateChecksInSeconds = 6 * 60 * 60;
    time_t timeNow = std::time(nullptr);
    double timeDifferenceSeconds = difftime(timeNow, Config::LastChecked);
    if (timeDifferenceSeconds > TimeBetweenUpdateChecksInSeconds)
    {
        UpdateChecker::initialize();
        UpdateChecker::start();
        Config::LastChecked = timeNow;
        Config::Save();
    }

    if (Config::ShowConsole)
        os::process::ShowConsole();
    LOGN_WARNING("Host Startup");
    HostStartup();

    std::filesystem::path modulePath;
    bool isGameInstalled = Installer::checkGameInstall(GetGamePath(), modulePath);
    bool runInstallerWizard = forceInstaller || forceDLCInstaller || !isGameInstalled;
    if (runInstallerWizard)
    {
        if (!Video::CreateHostDevice(sdlVideoDriver, graphicsApiRetry))
        {
            SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, GameWindow::GetTitle(), Localise("Video_BackendError").c_str(), GameWindow::s_pWindow);
            std::_Exit(1);
        }

        ImFontAtlasSnapshot::Init(true);

        if (!InstallerWizard::Run(GetGamePath(), isGameInstalled && forceDLCInstaller))
            std::_Exit(0);
    }

#ifdef __ANDROID__
    // Touches only act as a mouse for the installer. In the game a tap would count as a left
    // click, which is bound to a button.
    SDL_SetHint(SDL_HINT_TOUCH_MOUSE_EVENTS, "0");

    g_androidGuestBase = uintptr_t(g_memory.base);
#endif

    // The launcher's Mods screen writes cpkredir.ini and ModsDB.ini. Does nothing without them.
    ModLoader::Init();

    if (ModLoader::GetIncludeDirectories(0) != nullptr)
        UnprotectGuestPageZero();

    KiSystemStartup();

    uint32_t entry = LdrLoadModule(modulePath);

    ApplyXexPatches();

    if (!runInstallerWizard)
    {
        if (!Video::CreateHostDevice(sdlVideoDriver, graphicsApiRetry))
        {
            SDL_ShowSimpleMessageBox(SDL_MESSAGEBOX_ERROR, GameWindow::GetTitle(), Localise("Video_BackendError").c_str(), GameWindow::s_pWindow);
            std::_Exit(1);
        }
    }

    LOGN_WARNING("Start Guest Thread");
    LOGN_WARNING(modulePath.string());

    GuestThread::Start({ entry, 0, 0 });

    return 0;
}
