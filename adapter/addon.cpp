#include "channel.hpp"
#include <kerosene_addon.h>
#include <cmath>
#include <cstdio>

namespace {
const KeroseneApiV1* api=nullptr;
lize::Channel channel;
bool enabled=true, busy=false;
uint64_t pendingKey=0;
long long expires=0;
void KEROSENE_CALL onSpawn(void*) {
    const auto a=api;
    if(!a) return;
    void* ctx=a->context;
    float pos[4]={};
    uint64_t entity[2]={};
    if(enabled && lize::millis()<=expires && a->get_player_position(ctx,pos)==KEROSENE_OK){
        const float x=pos[0]-std::sin(pos[3])*8.f;
        const float y=pos[1]+std::cos(pos[3])*8.f;
        const auto rc=a->spawn_vehicle(ctx,pendingKey,x,y,pos[2],pos[3],entity);
        if(api==a) a->notify(ctx,rc==KEROSENE_OK?"LIZE / Vehicle ready":"LIZE / Spawn failed");
    }
    busy=false;
}
bool ready(){
    float where[4]={};
    return enabled && api && api->get_player_position(api->context,where)==KEROSENE_OK;
}
const char* dispatch(const lize::Command& q) {
    if(q.action!="spawn") return "unsupported";
    if(busy) return "busy";
    void* ctx=api->context;
    const auto key=api->model_key(ctx,q.arg.c_str());
    if(!key || api->model_kind(ctx,key)!=KEROSENE_ENTITY_VEHICLE) return "invalid_model";
    busy=true;
    pendingKey=key;
    expires=q.deadline;
    if(api->post_job(ctx,"LIZE / Spawn vehicle",onSpawn,nullptr)!=KEROSENE_OK){
        busy=false;
        return "busy";
    }
    return "queued";
}
void KEROSENE_CALL tick(void*,double){
    if(api) channel.tick("Kerosene",api->kerosene_version,"spawn",ready,dispatch);
}
void KEROSENE_CALL control(void*){
    enabled=!enabled;
    api->notify(api->context,enabled?"LIZE / Remote on":"LIZE / Remote paused");
}
}
KEROSENE_ADDON_MANIFEST("io.github.l1zerox.lize", "LIZE MOD MENU", "1.0.0", 2);
extern "C" {
KEROSENE_EXPORT int32_t KEROSENE_CALL kerosene_addon_info(KeroseneAddonInfoV1* out) {
    if(!out || out->size<sizeof(*out)) return KEROSENE_BAD_ARG;
    out->abi_major=1;
    out->abi_minor=2;
    out->flags=0;
    snprintf(out->id,sizeof out->id,"io.github.l1zerox.lize");
    snprintf(out->name,sizeof out->name,"LIZE MOD MENU");
    snprintf(out->version,sizeof out->version,"1.0.0");
    return KEROSENE_OK;
}
KEROSENE_EXPORT int32_t KEROSENE_CALL kerosene_addon_init(const KeroseneApiV1* table){
    if(!table || !KEROSENE_API_HAS(table,get_player_position) || table->abi_major!=1 || table->abi_minor<2 ||
       !table->register_tick || !table->model_key || !table->model_kind || !table->get_player_position ||
       !table->spawn_vehicle || !table->post_job || !table->notify) return KEROSENE_UNSUPPORTED_ABI;
    api=table;
    channel.reset(); busy=false; enabled=true;
    void* ctx=api->context;
    if(api->register_tick(ctx,tick,nullptr)!=KEROSENE_OK){ api=nullptr;return KEROSENE_ERROR; }
    if(api->menu_create && api->add_action){
        auto page=api->menu_create(ctx,"LIZE MOD MENU");
        if(page) api->add_action(ctx,page,"スマホ操作の一時停止 / 再開","LIZE Remote",control,nullptr);
    }
    return KEROSENE_OK;
}
KEROSENE_EXPORT void KEROSENE_CALL kerosene_addon_shutdown(void){api=nullptr;channel.reset();busy=false;}
}
