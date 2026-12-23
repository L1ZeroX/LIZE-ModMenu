#pragma once
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#include <string>
#include <sstream>
#include <fstream>
#include <filesystem>
#include <cstdint>
#include <cctype>
#include <ctime>

namespace lize {
namespace fs = std::filesystem;
struct Command {
    std::string session, id, action, arg;
    long long deadline = 0;
};
inline bool token(const std::string& s, size_t n) {
    if(s.empty() || s.size()>n) return false;
    for (unsigned char c:s)
        if (!(c>='a'&&c<='z') && !(c>='A'&&c<='Z') && !(c>='0'&&c<='9') && c!='_' && c!='-') return false;
    return true;
}
inline long long millis(){
    FILETIME ft;
    GetSystemTimeAsFileTime(&ft);
    ULARGE_INTEGER t;
    t.LowPart=ft.dwLowDateTime;t.HighPart=ft.dwHighDateTime;
    return (long long)(t.QuadPart/10000)-11644473600000LL;
}
inline bool parse(const std::string& s,const std::string& session, long long now,Command& q){
    std::istringstream in(s);
    std::string extra;
    if(!(in>>q.session>>q.deadline>>q.id>>q.action>>q.arg) || (in>>extra)) return false;
    return q.session==session && q.deadline>=now && q.deadline-now<=5000 &&
        q.id.size()==24 && token(q.id,24) && token(q.action,24) && token(q.arg,64);
}
class Channel {
    fs::path root;
    std::string session, last;
    ULONGLONG poll=0, beat=0;
    void publish(const wchar_t* name,const std::string& data){
        const auto target=root/name;
        const auto tmp=root/(std::wstring(name)+L".new");
        std::ofstream stream(tmp,std::ios::binary|std::ios::trunc);
        stream<<data<<'\n';
        stream.close();
        if(stream) MoveFileExW(tmp.c_str(),target.c_str(),MOVEFILE_REPLACE_EXISTING);
    }
public:
    void reset(){ session.clear(); last.clear();poll=beat=0; }
    template<class Ready, class Dispatch>
    void tick(const char* mode, const char* version, const char* caps, Ready ready, Dispatch dispatch) noexcept {
        const auto now=GetTickCount64();
        if(now<poll) return;
        poll=now+900;
        try {
            if(session.empty()){
                wchar_t base[32768];
                DWORD len=GetEnvironmentVariableW(L"LOCALAPPDATA",base,32768);
                if(!len||len>=32768) return;
                root=fs::path(base)/L"LIZE"/L"bridge-v1";
                session=std::to_string(GetCurrentProcessId())+"-"+std::to_string(now);
            }
            WIN32_FILE_ATTRIBUTE_DATA data;
            if(!GetFileAttributesExW((root/L"online").c_str(),GetFileExInfoStandard,&data)) return;
            ULARGE_INTEGER changed;
            changed.LowPart=data.ftLastWriteTime.dwLowDateTime;changed.HighPart=data.ftLastWriteTime.dwHighDateTime;
            auto age=millis()-((long long)(changed.QuadPart/10000)-11644473600000LL);
            if(age>5000||age< -2000) return;
            poll=now+100;
            if(now>=beat){
                beat=now+750;
                std::string v=version?version:"";
                if(v.empty()||v.size()>40||v.find_first_not_of("0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ.+_-")!=std::string::npos) v="unknown";
                publish(L"status","1 "+session+" "+mode+" "+v+" "+(ready()?"1 ":"0 ")+caps);
            }
            const auto request=root/L"request";
            if(GetFileAttributesW(request.c_str())==INVALID_FILE_ATTRIBUTES) return;
            const auto taken=root/L"taken";
            if(!MoveFileExW(request.c_str(),taken.c_str(),MOVEFILE_REPLACE_EXISTING)) return;
            char buf[256]={};
            std::ifstream input(taken,std::ios::binary);
            input.read(buf,sizeof(buf));
            auto size=input.gcount();
            input.close();
            DeleteFileW(taken.c_str());
            Command cmd;
            if(!size || size==sizeof(buf) || !parse(std::string(buf,(size_t)size),session,millis(),cmd) || cmd.id==last) return;
            last=cmd.id;
            std::string result=ready()?dispatch(cmd):"not_ready";
            publish(L"ack",cmd.id+" "+result);
        } catch (...) {
            // Files may be locked briefly. Never unwind across a game callback or repeat a request.
        }
    }
};
} // namespace lize
