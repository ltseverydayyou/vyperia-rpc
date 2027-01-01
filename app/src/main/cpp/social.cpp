#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"

#include <chrono>
#include <cstdint>
#include <jni.h>
#include <memory>
#include <optional>
#include <string>
#include <utility>

namespace {
std::unique_ptr<discordpp::Client> client;
std::string access, refresh;
uint64_t appId = 0, generation = 0, authGeneration = 0;
int auth = 0, connection = 0, result = 0;
bool wanted = false, refreshing = false, sessionChanged = false;
std::string message = "Discord account unlinked";
std::chrono::steady_clock::time_point expireAt;

std::string fromBytes(JNIEnv* env, jbyteArray value) {
    if (!value) return {};
    std::string text(env->GetArrayLength(value), '\0');
    if (!text.empty()) env->GetByteArrayRegion(value, 0, text.size(), reinterpret_cast<jbyte*>(text.data()));
    return text;
}

std::string fromString(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return {};
    std::string text(chars);
    env->ReleaseStringUTFChars(value, chars);
    return text;
}

void refreshToken(bool connect);

void configure(uint64_t id) {
    if (client && appId == id) return;
    ++generation;
    const auto account = ++authGeneration;
    if (client) client->Disconnect();
    client = std::make_unique<discordpp::Client>();
    appId = id;
    access.clear();
    refresh.clear();
    auth = connection = result = 0;
    wanted = refreshing = false;
    client->SetApplicationId(id);
    client->SetStatusChangedCallback([account](auto status, auto error, int32_t) {
        if (!wanted || account != authGeneration) return;
        if (status == discordpp::Client::Status::Ready) {
            connection = 2;
            message = "Connected with Discord Social SDK";
        } else if (status == discordpp::Client::Status::Disconnected) {
            connection = 3;
            message = "Discord disconnected";
        } else {
            connection = 1;
            message = error == discordpp::Client::Error::None ? "Connecting to Discord" : "Discord connection interrupted";
        }
    });
    client->SetTokenExpirationCallback([] {
        if (wanted) refreshToken(connection != 2);
    });
}

void applyToken(uint64_t gen, bool connect) {
    if (!client || access.empty()) return;
    client->UpdateToken(discordpp::AuthorizationTokenType::Bearer, access, [gen, connect](discordpp::ClientResult reply) {
        if (gen != generation || !wanted) return;
        if (!reply.Successful()) {
            connection = 3;
            if (!reply.Retryable()) {
                auth = 3;
                access.clear();
                refresh.clear();
                sessionChanged = true;
            }
            message = reply.Retryable() ? "Discord session update interrupted" : "Discord authorization expired · link again";
        } else if (connect) client->Connect();
    });
}

void refreshToken(bool connect) {
    if (!client || refresh.empty() || refreshing) return;
    refreshing = true;
    const auto account = authGeneration;
    client->RefreshToken(appId, refresh, [account, connect](discordpp::ClientResult reply, std::string a, std::string b,
        discordpp::AuthorizationTokenType type, int32_t expiry, std::string) {
        if (account != authGeneration) return;
        refreshing = false;
        if (!reply.Successful() || type != discordpp::AuthorizationTokenType::Bearer) {
            connection = 3;
            if (!reply.Retryable()) {
                auth = 3;
                access.clear();
                refresh.clear();
                sessionChanged = true;
            }
            message = reply.Retryable() ? "Discord token refresh interrupted" : "Discord authorization expired · link again";
            return;
        }
        access = std::move(a);
        if (!b.empty()) refresh = std::move(b);
        expireAt = std::chrono::steady_clock::now() + std::chrono::seconds(expiry);
        auth = 2;
        sessionChanged = true;
        if (wanted) applyToken(generation, connect || connection != 2);
    });
}
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_pump(JNIEnv*, jclass) { discordpp::RunCallbacks(); }

extern "C" JNIEXPORT jboolean JNICALL Java_com_vyperia_rpc_SocialNative_needsPump(JNIEnv*, jclass) {
    return auth == 1 || refreshing || (wanted && connection != 3)
        || (client && client->GetStatus() != discordpp::Client::Status::Disconnected);
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_authorize(JNIEnv*, jclass, jlong id) {
    if (auth == 1 || wanted) return;
    if (client) {
        client->Disconnect();
        client.reset();
    }
    configure(static_cast<uint64_t>(id));
    auth = 1;
    sessionChanged = true;
    message = "Waiting for Discord authorization";
    const auto account = authGeneration;
    auto verifier = client->CreateAuthorizationCodeVerifier();
    discordpp::AuthorizationArgs args{};
    args.SetClientId(appId);
    args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());
    args.SetCodeChallenge(verifier.Challenge());
    client->Authorize(args, [account, verifier](discordpp::ClientResult reply, std::string code, std::string redirect) {
        if (account != authGeneration) return;
        if (!reply.Successful()) {
            auth = 3;
            sessionChanged = true;
            message = "Discord authorization canceled or failed";
            return;
        }
        client->GetToken(appId, code, verifier.Verifier(), redirect, [account](discordpp::ClientResult reply, std::string a, std::string b,
            discordpp::AuthorizationTokenType type, int32_t expiry, std::string) {
            if (account != authGeneration) return;
            if (!reply.Successful() || type != discordpp::AuthorizationTokenType::Bearer) {
                auth = 3;
                sessionChanged = true;
                message = "Discord could not complete authorization";
                return;
            }
            access = std::move(a);
            refresh = std::move(b);
            expireAt = std::chrono::steady_clock::now() + std::chrono::seconds(expiry);
            auth = 2;
            sessionChanged = true;
            message = "Discord account linked";
        });
    });
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_restore(JNIEnv* env, jclass, jlong id, jstring token) {
    if (auth != 0 || !token) return;
    configure(static_cast<uint64_t>(id));
    refresh = fromString(env, token);
    if (refresh.empty()) return;
    auth = 2;
    message = "Discord account saved on this phone";
}

extern "C" JNIEXPORT jstring JNICALL Java_com_vyperia_rpc_SocialNative_refreshKey(JNIEnv* env, jclass) {
    return refresh.empty() ? nullptr : env->NewStringUTF(refresh.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_vyperia_rpc_SocialNative_takeSessionChanged(JNIEnv*, jclass) {
    bool changed = sessionChanged;
    sessionChanged = false;
    return changed;
}

extern "C" JNIEXPORT jint JNICALL Java_com_vyperia_rpc_SocialNative_authState(JNIEnv*, jclass) { return auth; }

extern "C" JNIEXPORT jint JNICALL Java_com_vyperia_rpc_SocialNative_connectionState(JNIEnv*, jclass) { return connection; }

extern "C" JNIEXPORT jstring JNICALL Java_com_vyperia_rpc_SocialNative_status(JNIEnv* env, jclass) {
    return env->NewStringUTF(message.c_str());
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_connect(JNIEnv*, jclass, jlong id) {
    if (!client || appId != static_cast<uint64_t>(id) || auth != 2 || (access.empty() && refresh.empty())) {
        connection = 3;
        message = "Link Discord in Connection";
        return;
    }
    wanted = true;
    connection = 1;
    result = 0;
    message = "Connecting to Discord";
    ++generation;
    if (!refresh.empty() && (access.empty() || expireAt <= std::chrono::steady_clock::now() + std::chrono::seconds(30))) {
        refreshToken(true);
    } else applyToken(generation, true);
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_vyperia_rpc_SocialNative_publishNative(JNIEnv* env, jclass, jbyteArray name,
    jbyteArray details, jbyteArray state, jlong start, jbyteArray image, jint type, jlong end, jbyteArray largeText, jbyteArray smallImage, jbyteArray smallText) {
    if (!client || !wanted || connection != 2) return JNI_FALSE;
    result = 0;
    if (!name) {
        client->ClearRichPresence();
        return JNI_TRUE;
    }
    discordpp::Activity activity;
    auto style = discordpp::ActivityTypes::Playing;
    if (type == 2) style = discordpp::ActivityTypes::Listening;
    if (type == 3) style = discordpp::ActivityTypes::Watching;
    if (type == 5) style = discordpp::ActivityTypes::Competing;
    activity.SetType(style);
    // Discord Social SDK supports an explicit displayed activity name.
    // Keep the registered Discord application identity, but use the actual tracked app label.
    auto activityName = fromBytes(env, name);
    if (!activityName.empty()) activity.SetName(activityName);
    activity.SetStatusDisplayType(discordpp::StatusDisplayTypes::Name);
    auto title = fromBytes(env, details), caption = fromBytes(env, state);
    if (!title.empty()) activity.SetDetails(title);
    if (!caption.empty()) activity.SetState(caption);
    if (start > 0 || end > 0) {
        discordpp::ActivityTimestamps times;
        if(start>0) times.SetStart(static_cast<uint64_t>(start) * 1000);
        if(end>0) times.SetEnd(static_cast<uint64_t>(end) * 1000);
        activity.SetTimestamps(times);
    }
    auto url = fromBytes(env, image);
    auto small = fromBytes(env, smallImage);
    if (!url.empty() || !small.empty()) {
        discordpp::ActivityAssets assets;
        if(!url.empty()){assets.SetLargeImage(url);assets.SetLargeText(fromBytes(env,largeText));}
        if(!small.empty()){assets.SetSmallImage(small);assets.SetSmallText(fromBytes(env,smallText));}
        activity.SetAssets(assets);
    }
    const auto gen = generation;
    client->UpdateRichPresence(activity, [gen](discordpp::ClientResult reply) {
        if (gen != generation || !wanted) return;
        result = reply.Successful() ? 1 : -1;
        message = reply.Successful() ? "Connected with Discord Social SDK"
            : reply.Retryable() ? "Discord asked to retry the activity" : "Discord rejected this activity";
    });
    return JNI_TRUE;
}

extern "C" JNIEXPORT jint JNICALL Java_com_vyperia_rpc_SocialNative_takeResult(JNIEnv*, jclass) {
    int value = result;
    result = 0;
    return value;
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_onlineStatus(JNIEnv*, jclass, jint value) {
    if (!client || !wanted || connection != 2) return;
    auto status = discordpp::StatusType::Online;
    if (value == 1) status = discordpp::StatusType::Idle;
    else if (value == 2) status = discordpp::StatusType::Dnd;
    else if (value == 3) status = discordpp::StatusType::Invisible;
    client->SetOnlineStatus(status, [](discordpp::ClientResult reply) {
        if (!reply.Successful()) message = "Discord rejected the selected online status";
    });
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_disconnect(JNIEnv*, jclass) {
    ++generation;
    wanted = false;
    connection = result = 0;
    if (client) client->Disconnect();
    message = auth == 2 ? "Discord account linked" : "Discord account unlinked";
}

extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_forget(JNIEnv*, jclass) {
    ++generation;
    ++authGeneration;
    wanted = refreshing = false;
    connection = auth = result = 0;
    if (client) { client->AbortAuthorize(); client->Disconnect(); }
    client.reset();
    access.clear();
    refresh.clear();
    appId = 0;
    sessionChanged = true;
    message = "Discord account unlinked";
}
