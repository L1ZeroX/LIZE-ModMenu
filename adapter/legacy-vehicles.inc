#include "channel.hpp"
namespace vehicles {
const char* lizeDispatch(const lize::Command& q) {
    if(q.action=="spawn"){
        if(g_spawnJob || jobs::busy()) return "busy";
        for (const auto& m:models::list(models::VEHICLES)) {
            if(m.name!=q.arg) continue;
            if(!m.key || m.state<0) return "invalid_model";
            spawn(m.key,m.name);
            return g_spawnJob?"queued":"busy";
        }
        return "invalid_model";
    }
    if(q.action=="repair" || q.action=="wash"){
        auto v=game::vehicle();
        if(!v.valid()) return "no_vehicle";
        if(q.action=="repair") repair(v);
        else VEHICLE::SET_VEHICLE_DIRT_LEVEL(v,0.f);
        return "ok";
    }
    return "unsupported";
}
}
