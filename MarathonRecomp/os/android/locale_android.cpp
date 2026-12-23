#include <os/locale.h>

#include <SDL3/SDL.h>
#include <jni.h>

// Android port: bionic's iconv only knows the Unicode encodings, so Java's charsets do the conversion.
std::string os::locale::ConvertToUTF8(Encoding in_encoding, const std::string& in_rStr)
{
    const char* charset = nullptr;
    switch (in_encoding)
    {
        case Encoding::ShiftJIS:
            charset = "windows-31j";
            break;
    }

    // Plain ASCII is the same in every supported encoding.
    if (std::all_of(in_rStr.begin(), in_rStr.end(), [](char c) { return uint8_t(c) < 0x80 && c != '\\' && c != '~'; }))
        return in_rStr;

    auto* env = static_cast<JNIEnv*>(SDL_GetAndroidJNIEnv());
    if (!env || !charset || env->PushLocalFrame(8) != 0)
        return "";

    std::string result;
    jclass stringClass = env->FindClass("java/lang/String");
    jmethodID fromBytes = env->GetMethodID(stringClass, "<init>", "([BLjava/lang/String;)V");
    jmethodID getBytes = env->GetMethodID(stringClass, "getBytes", "(Ljava/lang/String;)[B");
    jbyteArray input = env->NewByteArray(jsize(in_rStr.size()));

    if (input)
    {
        env->SetByteArrayRegion(input, 0, jsize(in_rStr.size()), reinterpret_cast<const jbyte*>(in_rStr.data()));

        // (GetStringUTFChars would return Java's modified UTF-8.)
        auto text = env->NewObject(stringClass, fromBytes, input, env->NewStringUTF(charset));
        auto output = env->ExceptionCheck() ? nullptr
            : static_cast<jbyteArray>(env->CallObjectMethod(text, getBytes, env->NewStringUTF("UTF-8")));

        if (output && !env->ExceptionCheck())
        {
            result.resize(size_t(env->GetArrayLength(output)));
            env->GetByteArrayRegion(output, 0, jsize(result.size()), reinterpret_cast<jbyte*>(result.data()));
        }
    }

    if (env->ExceptionCheck())
        env->ExceptionClear();

    env->PopLocalFrame(nullptr);
    return result;
}
