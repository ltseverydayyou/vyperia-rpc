#define DISCORDPP_IMPLEMENTATION
#include "discordpp.h"
#include <jni.h>
#include <cstdint>
#include <memory>
#include <optional>
#include <string>
#include <utility>

namespace {
std::unique_ptr<discordpp::Client> client;
std::string access, refresh;
uint64_t appId=0, generation=0, authGeneration=0;
int auth=0, connection=0, result=0;
bool wanted=false, refreshing=false;
std::string message="Not linked";
std::string str(JNIEnv* env,jstring value){
    if(!value)return {};
    const char* p=env->GetStringUTFChars(value,nullptr);
    if(!p)return {};
    std::string s(p);env->ReleaseStringUTFChars(value,p);return s;
}
void configure(uint64_t id){
    if(client&&appId==id)return;
    ++generation;++authGeneration;
    if(client)client->Disconnect();
    client.reset();access.clear();refresh.clear();auth=0;connection=0;result=0;wanted=false;refreshing=false;
    appId=id;client=std::make_unique<discordpp::Client>();client->SetApplicationId(id);
    client->SetStatusChangedCallback([](auto status,auto error,int32_t detail){
        if(!wanted)return;
        if(status==discordpp::Client::Status::Ready){connection=2;message="Standalone Discord connected";}
        else if(status==discordpp::Client::Status::Disconnected){connection=3;message="Discord disconnected; waiting to retry";}
        else if(error!=discordpp::Client::Error::None){connection=1;message="Discord connection interrupted";}
        else {connection=1;message="Connecting to Discord";}
    });
}
void applyToken(uint64_t gen,bool connect){
    if(!client||access.empty())return;
    client->UpdateToken(discordpp::AuthorizationTokenType::Bearer,access,[gen,connect](discordpp::ClientResult r){
        if(gen!=generation||!wanted)return;
        if(!r.Successful()){connection=3;message="Discord rejected OAuth session; relink account";return;}
        if(connect)client->Connect();
    });
}
void refreshToken(bool connect){
    if(!client||refresh.empty()||refreshing)return;
    refreshing=true;auto gen=generation;auto ag=authGeneration;
    client->RefreshToken(appId,refresh,[gen,ag,connect](discordpp::ClientResult r,std::string a,std::string b,discordpp::AuthorizationTokenType type,int32_t expiry,std::string scope){
        if(ag!=authGeneration)return;
        refreshing=false;
        if(!r.Successful()||type!=discordpp::AuthorizationTokenType::Bearer){auth=3;connection=3;access.clear();refresh.clear();message="Discord authorization expired; relink account";return;}
        access=std::move(a);refresh=std::move(b);auth=2;
        if(wanted)applyToken(generation,connect||gen!=generation||connection!=2);
    });
}
}
extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_pump(JNIEnv*,jclass){discordpp::RunCallbacks();}
extern "C" JNIEXPORT jboolean JNICALL Java_com_vyperia_rpc_SocialNative_needsPump(JNIEnv*,jclass){
    return auth==1||refreshing||(wanted&&connection!=3)||(client&&client->GetStatus()!=discordpp::Client::Status::Disconnected);
}
extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_authorize(JNIEnv*,jclass,jlong id){
    configure(static_cast<uint64_t>(id));
    if(auth==1||wanted)return;
    access.clear();refresh.clear();auth=1;message="Waiting for Discord authorization";auto ag=++authGeneration;
    auto verifier=client->CreateAuthorizationCodeVerifier();
    discordpp::AuthorizationArgs args{};
    args.SetClientId(appId);args.SetScopes(discordpp::Client::GetDefaultPresenceScopes());args.SetCodeChallenge(verifier.Challenge());
    client->Authorize(args,[ag,verifier](discordpp::ClientResult r,std::string code,std::string redirect){
        if(ag!=authGeneration)return;
        if(!r.Successful()){auth=3;message="Discord authorization canceled or failed";return;}
        client->GetToken(appId,code,verifier.Verifier(),redirect,[ag](discordpp::ClientResult r,std::string a,std::string b,discordpp::AuthorizationTokenType type,int32_t expiry,std::string scope){
            if(ag!=authGeneration)return;
            if(!r.Successful()||type!=discordpp::AuthorizationTokenType::Bearer){auth=3;message="OAuth token exchange failed";return;}
            access=std::move(a);refresh=std::move(b);auth=2;message="Discord account linked for this process";
        });
    });
    client->SetTokenExpirationCallback([](){if(wanted)refreshToken(false);});
}
extern "C" JNIEXPORT jint JNICALL Java_com_vyperia_rpc_SocialNative_authState(JNIEnv*,jclass){return auth;}
extern "C" JNIEXPORT jint JNICALL Java_com_vyperia_rpc_SocialNative_connectionState(JNIEnv*,jclass){return connection;}
extern "C" JNIEXPORT jstring JNICALL Java_com_vyperia_rpc_SocialNative_status(JNIEnv* e,jclass){return e->NewStringUTF(message.c_str());}
extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_connect(JNIEnv*,jclass,jlong id){
    if(!client||appId!=static_cast<uint64_t>(id)||auth!=2||access.empty()){connection=3;message="Link Discord first";return;}
    wanted=true;connection=1;result=0;message="Connecting to Discord";++generation;
    if(!refresh.empty())refreshToken(true);else applyToken(generation,true);
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_vyperia_rpc_SocialNative_publish(JNIEnv* e,jclass,jstring name,jstring details,jstring state,jlong start,jstring image){
    if(!client||!wanted||connection!=2)return JNI_FALSE;
    result=0;
    if(!name){client->ClearRichPresence();message="Standalone clear submitted (no acknowledgement API)";return JNI_TRUE;}
    discordpp::Activity activity;
    activity.SetType(discordpp::ActivityTypes::Playing);
    activity.SetDetails(str(e,details));activity.SetState(str(e,state));
    activity.SetStatusDisplayType(discordpp::StatusDisplayTypes::Details);
    discordpp::ActivityTimestamps times;times.SetStart(static_cast<uint64_t>(start)*1000);activity.SetTimestamps(times);
    auto url=str(e,image);
    if(!url.empty()){discordpp::ActivityAssets assets;assets.SetLargeImage(url);assets.SetLargeText(str(e,name));activity.SetAssets(assets);}
    auto gen=generation;
    client->UpdateRichPresence(activity,[gen](discordpp::ClientResult r){if(gen==generation&&wanted){result=r.Successful()?1:-1;message=r.Successful()?"Standalone presence acknowledged":"Standalone presence rejected";}});
    return JNI_TRUE;
}
extern "C" JNIEXPORT jint JNICALL Java_com_vyperia_rpc_SocialNative_takeResult(JNIEnv*,jclass){int r=result;result=0;return r;}
extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_onlineStatus(JNIEnv*,jclass,jint value){
    if(!client||!wanted||connection!=2)return;
    auto s=discordpp::StatusType::Online;
    if(value==1)s=discordpp::StatusType::Idle;else if(value==2)s=discordpp::StatusType::Dnd;else if(value==3)s=discordpp::StatusType::Invisible;
    client->SetOnlineStatus(s,[](discordpp::ClientResult r){if(!r.Successful())message="Discord status change rejected";});
}
extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_disconnect(JNIEnv*,jclass){
    ++generation;wanted=false;connection=0;result=0;
    if(client)client->Disconnect();
    message=auth==2?"Standalone disconnected; account linked":"Not linked";
}
extern "C" JNIEXPORT void JNICALL Java_com_vyperia_rpc_SocialNative_forget(JNIEnv*,jclass){
    ++generation;++authGeneration;wanted=false;connection=0;auth=0;result=0;refreshing=false;
    if(client){client->AbortAuthorize();client->Disconnect();}
    client.reset();access.clear();refresh.clear();appId=0;message="Not linked";
}
