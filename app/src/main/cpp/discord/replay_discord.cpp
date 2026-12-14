// replay_discord.cpp
// ETC Labs: REPLAY's bridge to Discord's Social SDK (1.10+) for Rich Presence through the Discord app, without
// authentication. Built only when the SDK is present (CMake option DISCORD_SOCIAL_SDK, set by the Gradle build when
// third_party/discord_social_sdk/discord_partner_sdk.aar exists). Written against the calls Discord documents for
// presence without Connect(): Client::SetApplicationId, Activity, ActivityAssets, ActivityTimestamps,
// Client::UpdateRichPresence, Client::ClearRichPresence and discordpp::RunCallbacks.
//
// Every function here is called from one Kotlin thread (SocialSdkPresence), and the SDK runs its callbacks inside
// RunCallbacks on that same thread, so the JNIEnv of the RunCallbacks call is the one the callbacks use.

#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

#include <jni.h>
#include <android/log.h>
#include <memory>
#include <optional>
#include <string>

namespace {

std::shared_ptr<discordpp::Client> client;
JNIEnv *callbackEnv = nullptr;
jclass bridgeClass = nullptr;
jmethodID onResult = nullptr;

std::optional<std::string> text(JNIEnv *env, jstring value) {
    if (value == nullptr) return std::nullopt;
    const char *chars = env->GetStringUTFChars(value, nullptr);
    std::string out(chars ? chars : "");
    env->ReleaseStringUTFChars(value, chars);
    if (out.empty()) return std::nullopt;
    return out;
}

// the answer to a call, back to Kotlin (SocialSdkPresence.onResult); only ever inside RunCallbacks
void report(const discordpp::ClientResult &result) {
    if (callbackEnv == nullptr || bridgeClass == nullptr || onResult == nullptr) return;
    jstring message = result.Successful() ? nullptr : callbackEnv->NewStringUTF(result.Error().c_str());
    callbackEnv->CallStaticVoidMethod(bridgeClass, onResult, static_cast<jboolean>(result.Successful()), message);
    if (message != nullptr) callbackEnv->DeleteLocalRef(message);
}

discordpp::ActivityTypes typeOf(jint type) {
    switch (type) {
        case 2: return discordpp::ActivityTypes::Listening;
        case 3: return discordpp::ActivityTypes::Watching;
        case 5: return discordpp::ActivityTypes::Competing;
        default: return discordpp::ActivityTypes::Playing;
    }
}

}  // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_discord_SocialSdkPresence_nativeStart(JNIEnv *env, jobject /*self*/, jlong applicationId) {
    if (client) return;
    jclass local = env->FindClass("com/mochyy/mochymusic/discord/SocialSdkPresence");
    if (local != nullptr) {
        bridgeClass = static_cast<jclass>(env->NewGlobalRef(local));
        onResult = env->GetStaticMethodID(bridgeClass, "onResult", "(ZLjava/lang/String;)V");
        env->DeleteLocalRef(local);
    }
    client = std::make_shared<discordpp::Client>();
    // presence over RPC needs only the application ID: no Connect(), no OAuth
    client->SetApplicationId(static_cast<uint64_t>(applicationId));
}

JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_discord_SocialSdkPresence_nativeUpdate(
    JNIEnv *env, jobject /*self*/, jint type, jstring name, jstring details, jstring detailsUrl, jstring state,
    jstring largeImage, jstring largeText, jstring smallImage, jstring smallText, jlong startSeconds, jlong endSeconds) {
    if (!client) return;
    discordpp::Activity activity;
    activity.SetType(typeOf(type));
    if (auto v = text(env, name)) activity.SetName(*v);
    if (auto v = text(env, details)) activity.SetDetails(*v);
    if (auto v = text(env, detailsUrl)) activity.SetDetailsUrl(*v);
    if (auto v = text(env, state)) activity.SetState(*v);

    // the cover as an external https address (Discord fetches it; it supports up to 1024 x 1024), REPLAY's logo otherwise
    discordpp::ActivityAssets assets;
    bool hasAssets = false;
    if (auto v = text(env, largeImage)) { assets.SetLargeImage(*v); hasAssets = true; }
    if (auto v = text(env, largeText)) assets.SetLargeText(*v);
    if (auto v = text(env, smallImage)) { assets.SetSmallImage(*v); hasAssets = true; }
    if (auto v = text(env, smallText)) assets.SetSmallText(*v);
    if (hasAssets) activity.SetAssets(assets);

    // epoch seconds: a start counts up, an end as well makes Discord draw the song's progress
    if (startSeconds > 0) {
        discordpp::ActivityTimestamps timestamps;
        timestamps.SetStart(static_cast<uint64_t>(startSeconds));
        if (endSeconds > startSeconds) timestamps.SetEnd(static_cast<uint64_t>(endSeconds));
        activity.SetTimestamps(timestamps);
    }

    client->UpdateRichPresence(activity, [](const discordpp::ClientResult &result) { report(result); });
}

JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_discord_SocialSdkPresence_nativeClear(JNIEnv * /*env*/, jobject /*self*/) {
    if (!client) return;
    // takes no callback; the Kotlin side pumps callbacks a little longer after it so the SDK can finish
    client->ClearRichPresence();
}

JNIEXPORT void JNICALL
Java_com_mochyy_mochymusic_discord_SocialSdkPresence_nativeRunCallbacks(JNIEnv *env, jobject /*self*/) {
    callbackEnv = env;
    discordpp::RunCallbacks();
    callbackEnv = nullptr;
}

}  // extern "C"
