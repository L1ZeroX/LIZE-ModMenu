#pragma once
#include "channel.hpp"
// Compile inside the local LIZE fork. No offsets or external key injection.
namespace vehicles { const char* lizeDispatch(const lize::Command&); }
namespace player { void lizeHeal(); }
namespace bookmarks { bool lizeWaypoint(); }

namespace lize {
inline void legacyTick() {
    static Channel ch;
    ch.tick("LIZE", KEROSENE_VERSION_STRING,"spawn,repair,wash,heal,clear,waypoint,open,close",
        [](){ return game::me().valid(); },
        [](const Command& q)->const char* {
            if(q.action=="open") { if(!ui::isOpen()) ui::open(); return "ok"; }
            if(q.action=="close") { if(ui::isOpen()) ui::close(); return "ok"; }
            if(q.action=="heal") { player::lizeHeal(); return "ok"; }
            if(q.action=="clear") { PLAYER::CLEAR_PLAYER_WANTED_LEVEL(game::me()); return "ok"; }
            if(q.action=="waypoint") {
                if(jobs::busy()) return "busy";
                return bookmarks::lizeWaypoint()?"queued":"no_waypoint";
            }
            return vehicles::lizeDispatch(q);
        });
}
}
